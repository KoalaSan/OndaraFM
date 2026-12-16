#include <jni.h>
#include <stdint.h>
#include "rtl-sdr.h"

int rtlsdr_open_fd(rtlsdr_dev_t **out, int fd);

JNIEXPORT jlong JNICALL Java_com_buddyapps_ondarafm_radio_RtlDriver_open(
        JNIEnv *env, jobject self, jint fd) {
    rtlsdr_dev_t *device = NULL;
    if (rtlsdr_open_fd(&device, fd) < 0 || !device) return 0;
    if (rtlsdr_get_tuner_type(device) == RTLSDR_TUNER_UNKNOWN ||
        rtlsdr_set_sample_rate(device, 960000) < 0 ||
        rtlsdr_set_tuner_gain_mode(device, 0) < 0) {
        rtlsdr_close(device);
        return 0;
    }
    return (jlong)(intptr_t)device;
}

JNIEXPORT jint JNICALL Java_com_buddyapps_ondarafm_radio_RtlDriver_tune(
        JNIEnv *env, jobject self, jlong handle, jint hz) {
    rtlsdr_dev_t *device = (rtlsdr_dev_t *)(intptr_t)handle;
    int result = rtlsdr_set_center_freq(device, (uint32_t)hz);
    return result < 0 ? result : rtlsdr_reset_buffer(device);
}

JNIEXPORT jint JNICALL Java_com_buddyapps_ondarafm_radio_RtlDriver_read(
        JNIEnv *env, jobject self, jlong handle, jbyteArray output) {
    jbyte *buffer = (*env)->GetByteArrayElements(env, output, NULL);
    if (!buffer) return -1;
    int actual = 0;
    int result = rtlsdr_read_sync((rtlsdr_dev_t *)(intptr_t)handle, buffer,
                                 (*env)->GetArrayLength(env, output), &actual);
    (*env)->ReleaseByteArrayElements(env, output, buffer, actual > 0 ? 0 : JNI_ABORT);
    if (actual > 0) return actual;
    return result == -7 ? 0 : result;
}

JNIEXPORT void JNICALL Java_com_buddyapps_ondarafm_radio_RtlDriver_close(
        JNIEnv *env, jobject self, jlong handle) {
    if (handle) rtlsdr_close((rtlsdr_dev_t *)(intptr_t)handle);
}
