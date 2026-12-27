#include <jni.h>
#include <string>
#include "Luau/Parser.h"

// Recibe el código en UTF-8 y devuelve "línea:columna:mensaje" por cada error de sintaxis.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_example_editor_LuauChecker_parse(JNIEnv* env, jobject, jbyteArray source)
{
    std::string code(env->GetArrayLength(source), '\0');
    env->GetByteArrayRegion(source, 0, code.size(), reinterpret_cast<jbyte*>(&code[0]));

    std::string out;
    try
    {
        Luau::Allocator allocator;
        Luau::AstNameTable names(allocator);
        Luau::ParseResult result = Luau::Parser::parse(code.data(), code.size(), names, allocator, Luau::ParseOptions());
        for (const Luau::ParseError& error : result.errors)
        {
            out += std::to_string(error.getLocation().begin.line + 1) + ":";
            out += std::to_string(error.getLocation().begin.column + 1) + ":";
            out += error.getMessage() + "\n";
        }
    }
    catch (const std::exception& e)
    {
        out = std::string("1:1:") + e.what() + "\n";
    }

    jbyteArray bytes = env->NewByteArray(out.size());
    env->SetByteArrayRegion(bytes, 0, out.size(), reinterpret_cast<const jbyte*>(out.data()));
    return bytes;
}
