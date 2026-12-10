#include <jni.h>
#include <string>
#include "subtitle.h"

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_biaruuu_anikazu_nativecore_NativeCpp_shiftSubtitleNative(JNIEnv *env, jclass, jbyteArray data, jlong offsetMs, jboolean srt) {
    if(data == nullptr) return nullptr;
    jsize len = env->GetArrayLength(data);
    std::string in((size_t) len, '\0');
    env->GetByteArrayRegion(data, 0, len, reinterpret_cast<jbyte *>(&in[0]));
    std::string out = anikazu::shift_subtitle(in, offsetMs, srt == JNI_TRUE);
    jbyteArray result = env->NewByteArray((jsize) out.size());
    if(result == nullptr) return nullptr;
    env->SetByteArrayRegion(result, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}
