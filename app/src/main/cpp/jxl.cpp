// JPEG XL for the viewer: decodes the first picture of a file into BGRA pixels (the same handle the AVIF
// reader uses, so reading regions and closing are shared). Kept in its own library so that a problem
// loading it can never take the archive code down with it.
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <jxl/decode.h>
#include <jxl/color_encoding.h>

typedef struct {
    unsigned char *pixels;
    int w, h;
} Avif; /* must match archives.c */

static unsigned char *readAll(const char *path, size_t *n) {
    FILE *f = fopen(path, "rb");
    long len;
    unsigned char *buf;
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    len = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (len <= 0 || len > 400L * 1024 * 1024) { fclose(f); return NULL; }
    buf = (unsigned char *) malloc((size_t) len);
    if (buf && fread(buf, 1, (size_t) len, f) != (size_t) len) { free(buf); buf = NULL; }
    fclose(f);
    *n = (size_t) len;
    return buf;
}

/* wantPixels == 0: only the size; returns 1 on success */
static int decode(const unsigned char *data, size_t n, int wantPixels, int *w, int *h, unsigned char **pixels) {
    JxlDecoder *dec = JxlDecoderCreate(NULL);
    int ok = 0;
    unsigned char *buf = NULL;
    if (!dec) return 0;
    if (JxlDecoderSubscribeEvents(dec, wantPixels ? (JXL_DEC_BASIC_INFO | JXL_DEC_FULL_IMAGE) : JXL_DEC_BASIC_INFO) == JXL_DEC_SUCCESS
        && JxlDecoderSetInput(dec, data, n) == JXL_DEC_SUCCESS) {
        JxlColorEncoding srgb;
        JxlDecoderCloseInput(dec);
        memset(&srgb, 0, sizeof(srgb));
        srgb.color_space = JXL_COLOR_SPACE_RGB;
        srgb.white_point = JXL_WHITE_POINT_D65;
        srgb.primaries = JXL_PRIMARIES_SRGB;
        srgb.transfer_function = JXL_TRANSFER_FUNCTION_SRGB;
        srgb.rendering_intent = JXL_RENDERING_INTENT_PERCEPTUAL;
        JxlDecoderSetPreferredColorProfile(dec, &srgb);
        for (;;) {
            JxlDecoderStatus st = JxlDecoderProcessInput(dec);
            if (st == JXL_DEC_BASIC_INFO) {
                JxlBasicInfo info;
                if (JxlDecoderGetBasicInfo(dec, &info) != JXL_DEC_SUCCESS) break;
                if (info.xsize == 0 || info.ysize == 0 || (unsigned long long) info.xsize * info.ysize > 60000000ULL) break;
                *w = (int) info.xsize;
                *h = (int) info.ysize;
                if (!wantPixels) { ok = 1; break; }
            } else if (st == JXL_DEC_NEED_IMAGE_OUT_BUFFER) {
                JxlPixelFormat fmt = {4, JXL_TYPE_UINT8, JXL_NATIVE_ENDIAN, 0};
                size_t size = 0;
                if (JxlDecoderImageOutBufferSize(dec, &fmt, &size) != JXL_DEC_SUCCESS) break;
                buf = (unsigned char *) malloc(size);
                if (!buf || JxlDecoderSetImageOutBuffer(dec, &fmt, buf, size) != JXL_DEC_SUCCESS) break;
            } else if (st == JXL_DEC_FULL_IMAGE) {
                ok = buf != NULL;
                break;
            } else if (st == JXL_DEC_SUCCESS || st == JXL_DEC_ERROR || st == JXL_DEC_NEED_MORE_INPUT) {
                break;
            }
        }
    }
    JxlDecoderDestroy(dec);
    if (ok && wantPixels) {
        size_t i, total = (size_t) *w * (size_t) *h;
        for (i = 0; i < total; i++) { /* RGBA to BGRA */
            unsigned char t = buf[i * 4];
            buf[i * 4] = buf[i * 4 + 2];
            buf[i * 4 + 2] = t;
        }
        *pixels = buf;
    } else {
        free(buf);
    }
    return ok;
}

extern "C" JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeJxl_size
(JNIEnv *env, jclass c, jstring path) {
    const char *p = env->GetStringUTFChars(path, 0);
    size_t n = 0;
    unsigned char *data = readAll(p, &n);
    int w = 0, h = 0;
    jintArray out = NULL;
    env->ReleaseStringUTFChars(path, p);
    if (!data) return NULL;
    if (decode(data, n, 0, &w, &h, NULL)) {
        jint v[2];
        v[0] = w;
        v[1] = h;
        out = env->NewIntArray(2);
        if (out) env->SetIntArrayRegion(out, 0, 2, v);
    }
    free(data);
    return out;
}

extern "C" JNIEXPORT jlong JNICALL Java_com_martinmimigames_simplefileexplorer_NativeJxl_open
(JNIEnv *env, jclass c, jstring path) {
    const char *p = env->GetStringUTFChars(path, 0);
    size_t n = 0;
    unsigned char *data = readAll(p, &n);
    int w = 0, h = 0;
    unsigned char *pixels = NULL;
    Avif *a = NULL;
    env->ReleaseStringUTFChars(path, p);
    if (!data) return 0;
    if (decode(data, n, 1, &w, &h, &pixels)) {
        a = (Avif *) calloc(1, sizeof(Avif));
        if (a) {
            a->pixels = pixels;
            a->w = w;
            a->h = h;
        } else {
            free(pixels);
        }
    }
    free(data);
    return (jlong) (long) a;
}

/* the CPU-feature probe of the vector library; plain code is used everywhere, so report nothing */
extern "C" unsigned long getauxval(unsigned long) { return 0; }

/* the library was compiled with sized deallocation, which this old C++ runtime does not provide */
void operator delete(void *p, size_t) noexcept { ::operator delete(p); }
void operator delete[](void *p, size_t) noexcept { ::operator delete[](p); }

/* used by bounds-checked at() calls in the library; the old runtime lacks it, and an out-of-range index is a bug anyway */
#ifndef __LP64__
namespace std {
void __throw_out_of_range_fmt(const char *, ...) { abort(); }
}
#endif
