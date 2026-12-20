#include <jni.h>
#include <android/log.h>

#define LOG_TAG "DS4VibeNative"

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ds4vibe_MainActivity_nativeSendData(JNIEnv* env, jclass clazz, jobject proxy,
                                             jobject device, jstring report) {
    (void)clazz;
    if (proxy == nullptr || device == nullptr || report == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "null argument");
        return JNI_FALSE;
    }
    jclass cls = env->GetObjectClass(proxy);
    if (cls == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "GetObjectClass failed");
        return JNI_FALSE;
    }
    jmethodID mid = env->GetMethodID(cls, "sendData",
            "(Landroid/bluetooth/BluetoothDevice;Ljava/lang/String;)Z");
    if (mid == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "GetMethodID sendData failed");
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
        }
        env->DeleteLocalRef(cls);
        return JNI_FALSE;
    }
    jboolean res = env->CallBooleanMethod(proxy, mid, device, report);
    if (env->ExceptionCheck()) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "sendData threw");
        env->ExceptionDescribe();
        env->ExceptionClear();
        res = JNI_FALSE;
    }
    env->DeleteLocalRef(cls);
    return res;
}
