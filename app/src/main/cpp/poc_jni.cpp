#include <jni.h>

#include "poc/duel.hpp"

extern "C" JNIEXPORT jstring JNICALL
Java_com_reaprojects_poc_MainActivity_nativeVersion(JNIEnv *env, jobject /* this */) {
    const char *version = poc::duel::engine_version();
    return env->NewStringUTF(version);
}
