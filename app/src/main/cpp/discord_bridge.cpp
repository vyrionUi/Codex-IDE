// Puente JNI mínimo entre CodeX IDE (Kotlin) y el Discord Social SDK (C++).
//
// Solo usa funciones documentadas por Discord para Rich Presence sin autenticación en Android
// (Social SDK 1.10+): Client::SetApplicationId, Client::UpdateRichPresence, discordpp::RunCallbacks,
// Activity / ActivityTimestamps y ClientResult. No hay Client Secret ni tokens en este código.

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
std::mutex g_mutex;                // protege g_events
std::deque<std::string> g_events;  // "ok" | "err:<mensaje>"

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
    try {
        g_client.reset();
        g_client = std::make_shared<discordpp::Client>();
        // Rich Presence por RPC: no hace falta Connect() ni autenticación.
        g_client->SetApplicationId(static_cast<uint64_t>(applicationId));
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
    try {
        if (g_client) {
            TryClearRichPresence(*g_client);
            // Soltar el cliente cierra la conexión RPC con la app de Discord.
            g_client.reset();
        }
    } catch (...) {
        LOGW("Error al liberar el cliente de Discord");
        g_client.reset();
    }
    std::lock_guard<std::mutex> lock(g_mutex);
    g_events.clear();
}

}  // extern "C"
