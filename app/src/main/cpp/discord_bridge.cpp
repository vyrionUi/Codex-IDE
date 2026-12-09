// Puente JNI mínimo entre CodeX IDE (Kotlin) y el Discord Social SDK (C++).
//
// Rich Presence (sin autenticación): Client::SetApplicationId, Client::UpdateRichPresence,
// discordpp::RunCallbacks, Activity / ActivityTimestamps y ClientResult.
// Inicio de sesión (cliente público, PKCE): Client::CreateAuthorizationCodeVerifier, Authorize,
// GetToken, RefreshToken, UpdateToken, Connect y GetCurrentUserV2. No hay Client Secret en este código;
// el refresh token lo guarda Kotlin cifrado con el Android Keystore.

#include <jni.h>
#include <android/log.h>

#include <cstdint>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#define DISCORDPP_IMPLEMENTATION  // exactamente UN archivo del proyecto
#include "discordpp.h"

#define LOG_TAG "CodeXDiscord"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

std::shared_ptr<discordpp::Client> g_client;
// El SDK no es seguro entre hilos: Rich Presence y el inicio de sesión llaman desde hilos distintos,
// así que TODAS las funciones JNI toman este mutex (recursivo: los callbacks corren dentro de RunCallbacks).
std::recursive_mutex g_sdk_mutex;
std::mutex g_mutex;                // protege g_events y g_auth_events
std::deque<std::string> g_events;  // "ok" | "err:<mensaje>"  (resultados de Rich Presence)
std::deque<std::string> g_auth_events;  // eventos del inicio de sesión (cola aparte)
std::string g_code_verifier;
uint64_t g_app_id = 0;
bool g_signed_in = false;  // true cuando el cliente está autenticado y conectado

void PushAuth(std::string event) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_auth_events.size() > 64) g_auth_events.pop_front();
    g_auth_events.push_back(std::move(event));
}

void PublishCurrentUser() {
    if (!g_client) return;
    auto user = g_client->GetCurrentUserV2();
    if (!user.has_value()) return;
    const std::string avatar = user->AvatarUrl(discordpp::UserHandle::AvatarType::Png,
                                               discordpp::UserHandle::AvatarType::Png);
    // Separador 0x1F: los nombres pueden contener cualquier carácter imprimible.
    PushAuth("user:" + std::to_string(user->Id()) + "\x1f" + user->DisplayName() + "\x1f" +
             user->Username() + "\x1f" + avatar);
}

void InstallStatusCallback() {
    g_client->SetStatusChangedCallback(
        [](discordpp::Client::Status status, discordpp::Client::Error error, int32_t detail) {
            if (status == discordpp::Client::Status::Ready) {
                g_signed_in = true;
                PushAuth("state:ready");
                PublishCurrentUser();
            } else if (error != discordpp::Client::Error::None) {
                PushAuth("error:" + discordpp::Client::ErrorToString(error) + " (" +
                         std::to_string(detail) + ")");
            }
        });
}

void ConnectWithAccessToken(const std::string& accessToken) {
    if (!g_client) return;
    g_client->UpdateToken(discordpp::AuthorizationTokenType::Bearer, accessToken,
                          [](discordpp::ClientResult result) {
                              if (!result.Successful()) {
                                  PushAuth("error:" + result.Error());
                                  return;
                              }
                              if (g_client) g_client->Connect();
                          });
}

void PushEvent(std::string event) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_events.size() > 64) g_events.pop_front();
    g_events.push_back(std::move(event));
}

std::string BytesToString(JNIEnv* env, jbyteArray bytes) {
    if (bytes == nullptr) return {};
    const jsize len = env->GetArrayLength(bytes);
    std::string out(static_cast<size_t>(len), '\0');
    if (len > 0) {
        env->GetByteArrayRegion(bytes, 0, len, reinterpret_cast<jbyte*>(out.data()));
    }
    return out;
}

// ClearRichPresence aparece en la referencia de Client, pero su firma exacta no está en las guías;
// el template permite compilar con o sin callback sin suponer nada.
template <typename C>
void TryClearRichPresence(C& client) {
    if constexpr (requires { client.ClearRichPresence(); }) {
        client.ClearRichPresence();
    } else if constexpr (requires { client.ClearRichPresence([](discordpp::ClientResult) {}); }) {
        client.ClearRichPresence([](discordpp::ClientResult) {});
    }
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeInit(JNIEnv*, jobject, jlong applicationId) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    try {
        g_app_id = static_cast<uint64_t>(applicationId);
        if (!g_client) {
            g_client = std::make_shared<discordpp::Client>();
            InstallStatusCallback();
        }
        // Rich Presence por RPC: no hace falta Connect() ni autenticación. Con sesión iniciada el
        // SDK ya fijó el Application ID al conectar, así que no se vuelve a tocar.
        if (!g_signed_in) g_client->SetApplicationId(g_app_id);
        return JNI_TRUE;
    } catch (...) {
        LOGW("No se pudo crear el cliente de Discord");
        g_client.reset();
        return JNI_FALSE;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeUpdate(
    JNIEnv* env, jobject, jbyteArray details, jbyteArray state, jlong startSec) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    if (!g_client) return JNI_FALSE;
    try {
        discordpp::Activity activity;
        activity.SetName("CodeX IDE");
        activity.SetType(discordpp::ActivityTypes::Playing);
        if (details != nullptr) activity.SetDetails(BytesToString(env, details));
        if (state != nullptr) activity.SetState(BytesToString(env, state));
        if (startSec > 0) {
            discordpp::ActivityTimestamps timestamps;
            timestamps.SetStart(static_cast<uint64_t>(startSec));  // segundos Unix
            activity.SetTimestamps(timestamps);
        }
        g_client->UpdateRichPresence(activity, [](discordpp::ClientResult result) {
            if (result.Successful()) {
                PushEvent("ok");
            } else {
                PushEvent("err:" + result.Error());
            }
        });
        return JNI_TRUE;
    } catch (...) {
        LOGW("UpdateRichPresence lanzó una excepción");
        return JNI_FALSE;
    }
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeRunCallbacks(JNIEnv*, jobject) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    try {
        discordpp::RunCallbacks();
    } catch (...) {
        LOGW("RunCallbacks lanzó una excepción");
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeDrainEvents(JNIEnv* env, jobject) {
    std::vector<std::string> events;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        events.assign(g_events.begin(), g_events.end());
        g_events.clear();
    }
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(events.size()), stringClass, nullptr);
    for (size_t i = 0; i < events.size(); ++i) {
        jstring s = env->NewStringUTF(events[i].c_str());
        env->SetObjectArrayElement(result, static_cast<jsize>(i), s);
        env->DeleteLocalRef(s);
    }
    env->DeleteLocalRef(stringClass);
    return result;
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeClearAndDispose(JNIEnv*, jobject) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    try {
        if (g_client) {
            TryClearRichPresence(*g_client);
            // Con sesión iniciada se conserva el cliente (si no, se perdería el login al pasar a
            // segundo plano). Sin sesión, soltarlo cierra la conexión RPC con la app de Discord.
            if (!g_signed_in) g_client.reset();
        }
    } catch (...) {
        LOGW("Error al liberar el cliente de Discord");
        g_client.reset();
    }
    std::lock_guard<std::mutex> lock(g_mutex);
    g_events.clear();
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeLogin(JNIEnv*, jobject) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    if (!g_client) {
        PushAuth("error:Cliente de Discord no inicializado");
        return;
    }
    try {
        auto verifier = g_client->CreateAuthorizationCodeVerifier();
        g_code_verifier = verifier.Verifier();

        discordpp::AuthorizationArgs args;
        args.SetClientId(g_app_id);
        args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
        args.SetCodeChallenge(verifier.Challenge());

        PushAuth("state:authorizing");
        g_client->Authorize(args, [](discordpp::ClientResult result, std::string code,
                                     std::string redirectUri) {
            if (!result.Successful()) {
                PushAuth("error:" + result.Error());
                return;
            }
            PushAuth("state:exchanging");
            g_client->GetToken(
                g_app_id, code, g_code_verifier, redirectUri,
                [](discordpp::ClientResult r, std::string accessToken, std::string refreshToken,
                   discordpp::AuthorizationTokenType, int32_t, std::string) {
                    if (!r.Successful()) {
                        PushAuth("error:" + r.Error());
                        return;
                    }
                    if (!refreshToken.empty()) PushAuth("refresh:" + refreshToken);
                    PushAuth("state:connecting");
                    ConnectWithAccessToken(accessToken);
                });
        });
    } catch (...) {
        LOGW("Authorize lanzó una excepción");
        PushAuth("error:Excepción al iniciar sesión");
    }
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeLoginWithRefresh(JNIEnv* env, jobject,
                                                                    jbyteArray refreshToken) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    if (!g_client) {
        PushAuth("error:Cliente de Discord no inicializado");
        return;
    }
    try {
        const std::string token = BytesToString(env, refreshToken);
        PushAuth("state:connecting");
        g_client->RefreshToken(
            g_app_id, token,
            [](discordpp::ClientResult r, std::string accessToken, std::string newRefreshToken,
               discordpp::AuthorizationTokenType, int32_t, std::string) {
                if (!r.Successful()) {
                    // 400/401: el token guardado ya no vale (revocado o caducado) y Kotlin lo descarta.
                    // Cualquier otro fallo (sin red, servidor caído…) es transitorio: se conserva.
                    const int status = static_cast<int>(r.Status());
                    const bool invalid = (status == 400 || status == 401);
                    PushAuth(std::string(invalid ? "error:refresh:invalid:" : "error:refresh:transient:") +
                             r.Error() + " [http " + std::to_string(status) + "]");
                    return;
                }
                if (!newRefreshToken.empty()) PushAuth("refresh:" + newRefreshToken);
                ConnectWithAccessToken(accessToken);
            });
    } catch (...) {
        LOGW("RefreshToken lanzó una excepción");
        PushAuth("error:Excepción al restaurar la sesión");
    }
}

JNIEXPORT void JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeLogout(JNIEnv*, jobject) {
    std::lock_guard<std::recursive_mutex> sdk(g_sdk_mutex);
    try {
        if (g_client && g_signed_in) {
            g_client->Disconnect();
        }
    } catch (...) {
        LOGW("Disconnect lanzó una excepción");
    }
    g_signed_in = false;
    g_code_verifier.clear();
    std::lock_guard<std::mutex> lock(g_mutex);
    g_auth_events.clear();
}

// Devuelve cada evento como bytes UTF-8 (los nombres de usuario pueden llevar emojis de 4 bytes,
// que NewStringUTF no admite).
JNIEXPORT jobjectArray JNICALL
Java_com_example_discord_DiscordNativeBridge_nativeDrainAuthEvents(JNIEnv* env, jobject) {
    std::vector<std::string> events;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        events.assign(g_auth_events.begin(), g_auth_events.end());
        g_auth_events.clear();
    }
    jclass byteArrayClass = env->FindClass("[B");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(events.size()), byteArrayClass, nullptr);
    for (size_t i = 0; i < events.size(); ++i) {
        const std::string& e = events[i];
        jbyteArray bytes = env->NewByteArray(static_cast<jsize>(e.size()));
        env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(e.size()),
                                reinterpret_cast<const jbyte*>(e.data()));
        env->SetObjectArrayElement(result, static_cast<jsize>(i), bytes);
        env->DeleteLocalRef(bytes);
    }
    env->DeleteLocalRef(byteArrayClass);
    return result;
}

}  // extern "C"
