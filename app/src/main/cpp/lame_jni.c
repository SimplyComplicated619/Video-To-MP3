#include <jni.h>
#include <stdint.h>
#include "mp3enc.h"

#define FN(name) Java_com_simplycomplicated_videotomp3_Lame_##name

JNIEXPORT jlong JNICALL
FN(open)(JNIEnv *env, jobject thiz, jint sampleRate, jint channels, jint bitrate) {
    return (jlong) (intptr_t) mp3enc_open(sampleRate, channels, bitrate);
}

JNIEXPORT jint JNICALL
FN(encode)(JNIEnv *env, jobject thiz, jlong handle, jshortArray pcm, jint frames,
           jint channels, jbyteArray out) {
    jshort *in = (*env)->GetShortArrayElements(env, pcm, NULL);
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    jint outSize = (*env)->GetArrayLength(env, out);
    int n = mp3enc_encode((void *) (intptr_t) handle, in, frames, channels,
                          (unsigned char *) dst, outSize);
    (*env)->ReleaseShortArrayElements(env, pcm, in, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT jint JNICALL
FN(flush)(JNIEnv *env, jobject thiz, jlong handle, jbyteArray out) {
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    jint outSize = (*env)->GetArrayLength(env, out);
    int n = mp3enc_flush((void *) (intptr_t) handle, (unsigned char *) dst, outSize);
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT void JNICALL
FN(close)(JNIEnv *env, jobject thiz, jlong handle) {
    mp3enc_close((void *) (intptr_t) handle);
}
