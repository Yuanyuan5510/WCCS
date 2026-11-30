/*
 * WCCS Android JNI bridge.
 * SPDX-License-Identifier: Apache-2.0
 *
 * THIN BRIDGE ONLY. This file contains no sampling logic and no RNG:
 * every call goes straight to the C core, which owns the PCG64 state.
 * Java/Kotlin passes seed + stream_id and nothing else (work1.md §5.1).
 *
 * The opaque wccs_ctx* is carried across the JNI boundary as a jlong. The
 * handle is created and freed by the core; Java's close() is explicit and
 * never relies on a finalizer.
 *
 * Exported symbols follow the standard JNI naming for
 * io.github.yuanyuan5510.wccs.Wccs, so no RegisterNatives table is needed.
 */
#include <jni.h>
#include "wccs.h"

#include <stdint.h>
#include <stdlib.h>

#define WCCS_EXCEPTION_CLASS "io/github/yuanyuan5510/wccs/WccsException"

static wccs_ctx *from_handle(jlong h)
{
    return (wccs_ctx *)(uintptr_t)(uint64_t)h;
}

static jlong to_handle(wccs_ctx *c)
{
    return (jlong)(uint64_t)(uintptr_t)c;
}

/* Map a stable C error code onto the Java exception. The message comes from
 * wccs_error_string so appended codes never need a JNI change. */
static void throw_wccs(JNIEnv *env, int32_t code)
{
    jclass cls;
    jmethodID ctor;
    jstring msg;
    jobject ex = NULL;
    const char *text;

    if ((*env)->ExceptionCheck(env)) return;

    text = wccs_error_string(code);
    cls = (*env)->FindClass(env, WCCS_EXCEPTION_CLASS);
    if (cls == NULL) return;
    ctor = (*env)->GetMethodID(env, cls, "<init>", "(ILjava/lang/String;)V");
    if (ctor == NULL) { (*env)->DeleteLocalRef(env, cls); return; }

    msg = (*env)->NewStringUTF(env, text ? text : "unknown error");
    if (msg == NULL) { (*env)->DeleteLocalRef(env, cls); return; }

    ex = (*env)->NewObject(env, cls, ctor, (jint)code, msg);
    if (ex != NULL) (*env)->Throw(env, (jthrowable)ex);

    (*env)->DeleteLocalRef(env, msg);
    (*env)->DeleteLocalRef(env, cls);
}

JNIEXPORT jlong JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeCreate(
    JNIEnv *env, jclass cls, jlongArray weights, jint L, jlong betaQ,
    jlong alphaQ, jint R, jlong seed, jlong streamId)
{
    jsize n, i;
    jlong *src;
    uint64_t *w;
    int32_t err = 0;
    wccs_ctx *c;

    (void)cls;
    if (weights == NULL) { throw_wccs(env, WCCS_E_INVAL); return 0; }
    n = (*env)->GetArrayLength(env, weights);
    if (n <= 0) { throw_wccs(env, WCCS_E_INVAL); return 0; }

    src = (*env)->GetLongArrayElements(env, weights, NULL);
    if (src == NULL) return 0;              /* OutOfMemoryError already pending */

    w = (uint64_t *)malloc((size_t)n * sizeof(uint64_t));
    if (w == NULL) {
        (*env)->ReleaseLongArrayElements(env, weights, src, JNI_ABORT);
        throw_wccs(env, WCCS_E_NOMEM);
        return 0;
    }
    for (i = 0; i < n; ++i) w[i] = (uint64_t)src[i];
    (*env)->ReleaseLongArrayElements(env, weights, src, JNI_ABORT);

    c = wccs_new_default((int32_t)n, w, (int32_t)L,
                         (uint64_t)betaQ, (uint64_t)alphaQ,
                         (int32_t)R, (uint64_t)seed, (uint64_t)streamId, &err);
    free(w);

    if (c == NULL || err != WCCS_OK) {
        if (c != NULL) wccs_free(c);
        throw_wccs(env, err != WCCS_OK ? err : WCCS_E_NOMEM);
        return 0;
    }
    return to_handle(c);
}

JNIEXPORT jint JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeSample(JNIEnv *env, jclass cls,
                                                    jlong handle)
{
    wccs_ctx *c = from_handle(handle);
    int32_t err = 0;
    int32_t r;
    (void)cls;

    r = wccs_sample(c, &err);
    if (err != WCCS_OK) { throw_wccs(env, err); return -1; }
    return (jint)r;
}

JNIEXPORT jint JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeSampleBatch(
    JNIEnv *env, jclass cls, jlong handle, jintArray out,
    jint offset, jint count)
{
    wccs_ctx *c = from_handle(handle);
    int32_t *raw;
    jint *tmp;
    int32_t err = 0;
    int32_t done;
    int32_t i;
    (void)cls;

    if (out == NULL || count < 0 || offset < 0) {
        throw_wccs(env, WCCS_E_INVAL);
        return -1;
    }
    if (count == 0) return 0;

    raw = (int32_t *)malloc((size_t)count * sizeof(int32_t));
    tmp = (jint *)malloc((size_t)count * sizeof(jint));
    if (raw == NULL || tmp == NULL) {
        free(raw); free(tmp);
        throw_wccs(env, WCCS_E_NOMEM);
        return -1;
    }

    done = wccs_sample_batch(c, raw, (int32_t)count, &err);
    for (i = 0; i < done; ++i) tmp[i] = (jint)raw[i];
    if (done > 0) {
        (*env)->SetIntArrayRegion(env, out, (jsize)offset, (jsize)done, tmp);
    }
    free(raw);
    free(tmp);

    if (err != WCCS_OK) throw_wccs(env, err);
    return (jint)done;
}

JNIEXPORT void JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeFree(JNIEnv *env, jclass cls,
                                                  jlong handle)
{
    (void)env; (void)cls;
    wccs_free(from_handle(handle));
}

JNIEXPORT jlong JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeStep(JNIEnv *env, jclass cls,
                                                  jlong handle)
{
    (void)env; (void)cls;
    return (jlong)wccs_step(from_handle(handle));
}

JNIEXPORT jlong JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeTotal(JNIEnv *env, jclass cls,
                                                   jlong handle)
{
    (void)env; (void)cls;
    return (jlong)wccs_total(from_handle(handle));
}

JNIEXPORT jint JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeAbiVersion(JNIEnv *env, jclass cls)
{
    (void)env; (void)cls;
    return (jint)wccs_abi_version();
}

JNIEXPORT jstring JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeErrorString(JNIEnv *env, jclass cls,
                                                         jint code)
{
    (void)cls;
    return (*env)->NewStringUTF(env, wccs_error_string((int32_t)code));
}

JNIEXPORT jint JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeSetStreamCheck(JNIEnv *env,
                                                            jclass cls,
                                                            jint mode)
{
    (void)env; (void)cls;
    return (jint)wccs_stream_check((int32_t)mode);
}

JNIEXPORT jint JNICALL
Java_io_github_yuanyuan5510_wccs_Wccs_nativeStreamCheckMode(JNIEnv *env,
                                                             jclass cls)
{
    (void)env; (void)cls;
    return (jint)wccs_stream_check_mode();
}
