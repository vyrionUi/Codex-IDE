#include <jni.h>
#include <chrono>
#include <cstdlib>
#include <string>
#include "lua.h"
#include "lualib.h"
#include "luacode.h"

static std::chrono::steady_clock::time_point deadline;

static void interrupt(lua_State* L, int gc)
{
    if (gc < 0 && std::chrono::steady_clock::now() > deadline)
        luaL_error(L, "tiempo agotado (¿bucle infinito?)");
}

static std::string bytes(JNIEnv* env, jbyteArray a)
{
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, s.size(), reinterpret_cast<jbyte*>(&s[0]));
    return s;
}

static bool execute(lua_State* L, const std::string& code, const char* name)
{
    size_t size = 0;
    char* bytecode = luau_compile(code.data(), code.size(), nullptr, &size);
    int status = luau_load(L, name, bytecode, size, 0);
    free(bytecode);
    return status == 0 && lua_pcall(L, 0, 0, 0) == 0;
}

// Ejecuta el script con un Roblox simulado (solo librerías estándar de Luau) y devuelve JSON.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_example_editor_LuauChecker_run(JNIEnv* env, jobject, jbyteArray prelude, jbyteArray script)
{
    lua_State* L = luaL_newstate();
    luaL_openlibs(L);
    std::string out = "{\"error\":\"No se pudo preparar la vista previa\"}";
    if (execute(L, bytes(env, prelude), "=mock"))
    {
        std::string error;
        deadline = std::chrono::steady_clock::now() + std::chrono::seconds(2);
        lua_callbacks(L)->interrupt = interrupt;
        if (!execute(L, bytes(env, script), "=script"))
            error = lua_tostring(L, -1) ? lua_tostring(L, -1) : "error desconocido";
        lua_callbacks(L)->interrupt = nullptr;
        lua_getglobal(L, "__dump");
        lua_pushlstring(L, error.data(), error.size());
        if (lua_pcall(L, 1, 1, 0) == 0)
        {
            size_t n = 0;
            const char* json = lua_tolstring(L, -1, &n);
            if (json)
                out.assign(json, n);
        }
    }
    lua_close(L);
    jbyteArray result = env->NewByteArray(out.size());
    env->SetByteArrayRegion(result, 0, out.size(), reinterpret_cast<const jbyte*>(out.data()));
    return result;
}
