#include <stdlib.h>
#include <string.h>
#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include "bzip2/bzlib.h"
#include "7zAlloc.h"
#include "7zCrc.h"
#include "Xz.h"
#include "src/webp/decode.h"
#include "src/webp/demux.h"
#include "avif/avif.h"
#include "XzCrc64.h"

int sevenzip_main(int numargs, char *args[]);

typedef struct { FILE *f; BZFILE *b; int done; } Bz;

JNIEXPORT jlong JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_bz2Open
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    Bz *z = (Bz *) calloc(1, sizeof(Bz));
    int err = 0;
    if (z) {
        z->f = fopen(p, "rb");
        if (z->f) z->b = BZ2_bzReadOpen(&err, z->f, 0, 0, NULL, 0);
        if (!z->f || !z->b || err != BZ_OK) {
            if (z->b) BZ2_bzReadClose(&err, z->b);
            if (z->f) fclose(z->f);
            free(z);
            z = NULL;
        }
    }
    (*env)->ReleaseStringUTFChars(env, path, p);
    return (jlong) (long) z;
}

/* bytes read, -1 at the end, -2 on a damaged file */
JNIEXPORT jint JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_bz2Read
(JNIEnv *env, jclass c, jlong h, jbyteArray arr, jint off, jint len) {
    Bz *z = (Bz *) (long) h;
    int err = 0, n;
    jbyte *buf;
    if (!z || z->done) return -1;
    buf = (*env)->GetByteArrayElements(env, arr, 0);
    n = BZ2_bzRead(&err, z->b, buf + off, len);
    (*env)->ReleaseByteArrayElements(env, arr, buf, 0);
    if (err == BZ_STREAM_END) {
        z->done = 1;
        return n > 0 ? n : -1;
    }
    if (err != BZ_OK) return -2;
    return n;
}

JNIEXPORT void JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_bz2Close
(JNIEnv *env, jclass c, jlong h) {
    Bz *z = (Bz *) (long) h;
    int err = 0;
    if (!z) return;
    BZ2_bzReadClose(&err, z->b);
    fclose(z->f);
    free(z);
}

/* extracts a 7z archive into dest, returns 0 when everything worked */
JNIEXPORT jint JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_sevenZipExtract
(JNIEnv *env, jclass c, jstring archive, jstring dest) {
    const char *a = (*env)->GetStringUTFChars(env, archive, 0);
    const char *d = (*env)->GetStringUTFChars(env, dest, 0);
    char *args[3];
    int r;
    args[0] = "7zDec";
    args[1] = "x";
    args[2] = (char *) a;
    r = chdir(d) == 0 ? sevenzip_main(3, args) : 2;
    (*env)->ReleaseStringUTFChars(env, archive, a);
    (*env)->ReleaseStringUTFChars(env, dest, d);
    return r;
}

static void *xzMalloc(ISzAllocPtr p, size_t n) { return malloc(n); }
static void xzFree(ISzAllocPtr p, void *a) { free(a); }
static const ISzAlloc xzAlloc = { xzMalloc, xzFree };

typedef struct {
    FILE *f;
    CXzUnpacker u;
    Byte in[16384];
    size_t inPos, inLen;
    int done, eof;
} Xzs;

JNIEXPORT jlong JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_xzOpen
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    Xzs *z = (Xzs *) calloc(1, sizeof(Xzs));
    if (z) {
        z->f = fopen(p, "rb");
        if (!z->f) {
            free(z);
            z = NULL;
        } else {
            CrcGenerateTable();
            Crc64GenerateTable();
            XzUnpacker_Construct(&z->u, &xzAlloc);
            XzUnpacker_Init(&z->u);
        }
    }
    (*env)->ReleaseStringUTFChars(env, path, p);
    return (jlong) (long) z;
}

JNIEXPORT jint JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_xzRead
(JNIEnv *env, jclass c, jlong h, jbyteArray arr, jint off, jint len) {
    Xzs *z = (Xzs *) (long) h;
    jbyte *buf;
    size_t got = 0;
    int bad = 0;
    if (!z || z->done) return -1;
    buf = (*env)->GetByteArrayElements(env, arr, 0);
    while (got == 0 && !z->done && !bad) {
        SizeT dl = (SizeT) len, sl;
        ECoderStatus st;
        SRes r;
        if (z->inPos == z->inLen && !z->eof) {
            z->inLen = fread(z->in, 1, sizeof(z->in), z->f);
            z->inPos = 0;
            if (z->inLen == 0) z->eof = 1;
        }
        sl = (SizeT) (z->inLen - z->inPos);
        r = XzUnpacker_Code(&z->u, (Byte *) buf + off, &dl, z->in + z->inPos, &sl, z->eof,
                            CODER_FINISH_ANY, &st);
        z->inPos += sl;
        got = dl;
        if (r != SZ_OK) bad = 1;
        else if (st == CODER_STATUS_FINISHED_WITH_MARK || XzUnpacker_IsStreamWasFinished(&z->u)) z->done = 1;
        else if (z->eof && dl == 0 && sl == 0) bad = 1;
    }
    (*env)->ReleaseByteArrayElements(env, arr, buf, 0);
    if (bad && got == 0) return -2;
    if (got == 0) return -1;
    return (jint) got;
}

JNIEXPORT void JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_xzClose
(JNIEnv *env, jclass c, jlong h) {
    Xzs *z = (Xzs *) (long) h;
    if (!z) return;
    XzUnpacker_Free(&z->u);
    fclose(z->f);
    free(z);
}

static unsigned char *readAll(const char *path, size_t *size) {
    FILE *f = fopen(path, "rb");
    unsigned char *data;
    long n;
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    n = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (n <= 0 || !(data = (unsigned char *) malloc((size_t) n))) {
        fclose(f);
        return NULL;
    }
    if (fread(data, 1, (size_t) n, f) != (size_t) n) {
        free(data);
        fclose(f);
        return NULL;
    }
    fclose(f);
    *size = (size_t) n;
    return data;
}

/* {width, height, 1 when animated} of a WebP picture, or null when it is not one */
JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_webpSize
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    jintArray out = NULL;
    WebPBitstreamFeatures features;
    unsigned char *data = readAll(p, &n);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data) return NULL;
    if (WebPGetFeatures(data, n, &features) == VP8_STATUS_OK) {
        jint v[3];
        v[0] = features.width;
        v[1] = features.height;
        v[2] = features.has_animation ? 1 : 0;
        out = (*env)->NewIntArray(env, 3);
        if (out) (*env)->SetIntArrayRegion(env, out, 0, 3, v);
    }
    free(data);
    return out;
}

/* decodes the part (cl, ct, cw, ch) of a WebP picture scaled to ow x oh, as ARGB pixels */
JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_webpDecode
(JNIEnv *env, jclass c, jstring path, jint cl, jint ct, jint cw, jint ch, jint ow, jint oh) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    unsigned char *data = readAll(p, &n);
    unsigned char *pixels = NULL;
    jintArray out = NULL;
    WebPDecoderConfig config;
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data || ow <= 0 || oh <= 0) {
        free(data);
        return NULL;
    }
    pixels = (unsigned char *) malloc((size_t) ow * (size_t) oh * 4);
    if (pixels && WebPInitDecoderConfig(&config)) {
        config.options.use_cropping = 1;
        config.options.crop_left = cl;
        config.options.crop_top = ct;
        config.options.crop_width = cw;
        config.options.crop_height = ch;
        if (ow != cw || oh != ch) {
            config.options.use_scaling = 1;
            config.options.scaled_width = ow;
            config.options.scaled_height = oh;
        }
        config.output.colorspace = MODE_BGRA;
        config.output.is_external_memory = 1;
        config.output.u.RGBA.rgba = pixels;
        config.output.u.RGBA.stride = ow * 4;
        config.output.u.RGBA.size = (size_t) ow * (size_t) oh * 4;
        if (WebPDecode(data, n, &config) == VP8_STATUS_OK) {
            out = (*env)->NewIntArray(env, ow * oh);
            if (out) (*env)->SetIntArrayRegion(env, out, 0, ow * oh, (jint *) pixels);
        }
        WebPFreeDecBuffer(&config.output);
    }
    free(pixels);
    free(data);
    return out;
}

typedef struct {
    unsigned char *data;
    WebPAnimDecoder *dec;
    int w, h, frames, loops;
} Anim;

/* animated WebP: opens it and returns a handle (0 when it cannot be read) */
JNIEXPORT jlong JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_animOpen
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    Anim *a = NULL;
    unsigned char *data = readAll(p, &n);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data) return 0;
    a = (Anim *) calloc(1, sizeof(Anim));
    if (a) {
        WebPAnimDecoderOptions options;
        WebPAnimInfo info;
        WebPData wd;
        wd.bytes = data;
        wd.size = n;
        a->data = data;
        if (WebPAnimDecoderOptionsInit(&options)) {
            options.color_mode = MODE_BGRA;
            options.use_threads = 0;
            a->dec = WebPAnimDecoderNew(&wd, &options);
        }
        if (a->dec && WebPAnimDecoderGetInfo(a->dec, &info)) {
            a->w = (int) info.canvas_width;
            a->h = (int) info.canvas_height;
            a->frames = (int) info.frame_count;
            a->loops = (int) info.loop_count;
        } else {
            if (a->dec) WebPAnimDecoderDelete(a->dec);
            free(a);
            free(data);
            return 0;
        }
    } else {
        free(data);
    }
    return (jlong) (long) a;
}

JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_animInfo
(JNIEnv *env, jclass c, jlong h) {
    Anim *a = (Anim *) (long) h;
    jint v[4];
    jintArray out = (*env)->NewIntArray(env, 4);
    if (!a || !out) return NULL;
    v[0] = a->w;
    v[1] = a->h;
    v[2] = a->frames;
    v[3] = a->loops;
    (*env)->SetIntArrayRegion(env, out, 0, 4, v);
    return out;
}

/* the next frame as ARGB pixels of the whole canvas; returns the time stamp in ms, or -1 at the end */
JNIEXPORT jint JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_animNext
(JNIEnv *env, jclass c, jlong h, jintArray out) {
    Anim *a = (Anim *) (long) h;
    uint8_t *buf = NULL;
    int ts = 0;
    if (!a || !WebPAnimDecoderGetNext(a->dec, &buf, &ts)) return -1;
    (*env)->SetIntArrayRegion(env, out, 0, a->w * a->h, (jint *) buf);
    return ts;
}

JNIEXPORT void JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_animReset
(JNIEnv *env, jclass c, jlong h) {
    Anim *a = (Anim *) (long) h;
    if (a) WebPAnimDecoderReset(a->dec);
}

JNIEXPORT void JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_animClose
(JNIEnv *env, jclass c, jlong h) {
    Anim *a = (Anim *) (long) h;
    if (!a) return;
    WebPAnimDecoderDelete(a->dec);
    free(a->data);
    free(a);
}

/* ---------------------------------------------------------------- AVIF */

typedef struct {
    unsigned char *pixels; /* BGRA, the whole picture */
    int w, h;
} Avif;

/* {width, height} read from the header only, or null when it is not a readable AVIF */
JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_avifSize
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    jintArray out = NULL;
    unsigned char *data = readAll(p, &n);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data) return NULL;
    {
        avifDecoder *dec = avifDecoderCreate();
        if (dec) {
            if (avifDecoderSetIOMemory(dec, data, n) == AVIF_RESULT_OK && avifDecoderParse(dec) == AVIF_RESULT_OK
                && dec->image && dec->image->width > 0 && dec->image->height > 0) {
                jint v[2];
                v[0] = (jint) dec->image->width;
                v[1] = (jint) dec->image->height;
                out = (*env)->NewIntArray(env, 2);
                if (out) (*env)->SetIntArrayRegion(env, out, 0, 2, v);
            }
            avifDecoderDestroy(dec);
        }
    }
    free(data);
    return out;
}

/* decodes the whole picture and keeps it as pixels; returns a handle or 0 */
JNIEXPORT jlong JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_avifOpen
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    Avif *a = NULL;
    unsigned char *data = readAll(p, &n);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data) return 0;
    {
        avifDecoder *dec = avifDecoderCreate();
        if (dec) {
            if (avifDecoderSetIOMemory(dec, data, n) == AVIF_RESULT_OK && avifDecoderParse(dec) == AVIF_RESULT_OK
                && avifDecoderNextImage(dec) == AVIF_RESULT_OK && dec->image) {
                avifRGBImage rgb;
                const int w = (int) dec->image->width, h = (int) dec->image->height;
                unsigned char *pixels = (unsigned char *) malloc((size_t) w * (size_t) h * 4);
                if (pixels) {
                    memset(&rgb, 0, sizeof(rgb));
                    avifRGBImageSetDefaults(&rgb, dec->image);
                    rgb.format = AVIF_RGB_FORMAT_BGRA;
                    rgb.depth = 8;
                    rgb.pixels = pixels;
                    rgb.rowBytes = (uint32_t) w * 4;
                    if (avifImageYUVToRGB(dec->image, &rgb) == AVIF_RESULT_OK) {
                        a = (Avif *) calloc(1, sizeof(Avif));
                        if (a) {
                            a->pixels = pixels;
                            a->w = w;
                            a->h = h;
                            pixels = NULL;
                        }
                    }
                    free(pixels);
                }
            }
            avifDecoderDestroy(dec);
        }
    }
    free(data);
    return (jlong) (long) a;
}

/* the part (cl, ct, cw, ch) of the decoded picture scaled to ow x oh (averaging), as ARGB pixels */
JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_avifRead
(JNIEnv *env, jclass c, jlong h, jint cl, jint ct, jint cw, jint ch, jint ow, jint oh) {
    Avif *a = (Avif *) (long) h;
    jint *buf;
    jintArray out;
    int ox, oy;
    if (!a || ow <= 0 || oh <= 0 || cw <= 0 || ch <= 0 || cl < 0 || ct < 0 || cl + cw > a->w || ct + ch > a->h)
        return NULL;
    buf = (jint *) malloc((size_t) ow * (size_t) oh * sizeof(jint));
    if (!buf) return NULL;
    for (oy = 0; oy < oh; oy++) {
        int y0 = ct + (int) ((long long) oy * ch / oh);
        int y1 = ct + (int) ((long long) (oy + 1) * ch / oh);
        if (y1 <= y0) y1 = y0 + 1;
        for (ox = 0; ox < ow; ox++) {
            int x0 = cl + (int) ((long long) ox * cw / ow);
            int x1 = cl + (int) ((long long) (ox + 1) * cw / ow);
            unsigned long sb = 0, sg = 0, sr = 0, sa = 0, count = 0;
            int x, y;
            if (x1 <= x0) x1 = x0 + 1;
            for (y = y0; y < y1; y++) {
                const unsigned char *row = a->pixels + ((size_t) y * a->w + x0) * 4;
                for (x = x0; x < x1; x++, row += 4) {
                    sb += row[0];
                    sg += row[1];
                    sr += row[2];
                    sa += row[3];
                    count++;
                }
            }
            buf[(size_t) oy * ow + ox] = (jint) (((sa / count) << 24) | ((sr / count) << 16)
                                                  | ((sg / count) << 8) | (sb / count));
        }
    }
    out = (*env)->NewIntArray(env, ow * oh);
    if (out) (*env)->SetIntArrayRegion(env, out, 0, ow * oh, buf);
    free(buf);
    return out;
}

JNIEXPORT void JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_avifClose
(JNIEnv *env, jclass c, jlong h) {
    Avif *a = (Avif *) (long) h;
    if (!a) return;
    free(a->pixels);
    free(a);
}

/* encodes ARGB pixels (as ints, BGRA in memory on little-endian) to a WebP file image */
#include "src/webp/encode.h"
JNIEXPORT jbyteArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_webpEncode
(JNIEnv *env, jclass c, jintArray px, jint w, jint h, jfloat quality, jboolean lossless) {
    jint *pixels = (*env)->GetIntArrayElements(env, px, 0);
    uint8_t *out = 0;
    size_t n = 0;
    jbyteArray result = 0;
    if (!pixels) return 0;
    if (lossless) n = WebPEncodeLosslessBGRA((const uint8_t *) pixels, w, h, w * 4, &out);
    else n = WebPEncodeBGRA((const uint8_t *) pixels, w, h, w * 4, quality, &out);
    (*env)->ReleaseIntArrayElements(env, px, pixels, JNI_ABORT);
    if (n > 0 && out) {
        result = (*env)->NewByteArray(env, (jsize) n);
        if (result) (*env)->SetByteArrayRegion(env, result, 0, (jsize) n, (const jbyte *) out);
    }
    if (out) WebPFree(out);
    return result;
}

/* encodes ARGB pixels (ints, BGRA in memory) to an AVIF file; quality 0..100, speed 0 (slow) .. 8 (fast) */
JNIEXPORT jbyteArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_avifEncode
(JNIEnv *env, jclass c, jintArray px, jint w, jint h, jint quality, jint speed, jboolean alpha) {
    jint *pixels = (*env)->GetIntArrayElements(env, px, 0);
    jbyteArray result = 0;
    if (!pixels) return 0;
    avifImage *image = avifImageCreate(w, h, 8, AVIF_PIXEL_FORMAT_YUV420);
    avifEncoder *enc = avifEncoderCreate();
    if (image && enc) {
        avifRGBImage rgb;
        avifRWData out = AVIF_DATA_EMPTY;
        int q = (100 - quality) * 63 / 100;
        avifRGBImageSetDefaults(&rgb, image);
        rgb.format = AVIF_RGB_FORMAT_BGRA;
        rgb.depth = 8;
        rgb.pixels = (uint8_t *) pixels;
        rgb.rowBytes = (uint32_t) w * 4;
        rgb.ignoreAlpha = alpha ? AVIF_FALSE : AVIF_TRUE;
        if (avifImageRGBToYUV(image, &rgb) == AVIF_RESULT_OK) {
            enc->codecChoice = AVIF_CODEC_CHOICE_AOM;
            enc->maxThreads = 1;
            enc->minQuantizer = q;
            enc->maxQuantizer = q;
            enc->minQuantizerAlpha = q;
            enc->maxQuantizerAlpha = q;
            enc->speed = speed;
            if (avifEncoderWrite(enc, image, &out) == AVIF_RESULT_OK && out.size > 0) {
                result = (*env)->NewByteArray(env, (jsize) out.size);
                if (result) (*env)->SetByteArrayRegion(env, result, 0, (jsize) out.size, (const jbyte *) out.data);
            }
        }
        avifRWDataFree(&out);
    }
    if (enc) avifEncoderDestroy(enc);
    if (image) avifImageDestroy(image);
    (*env)->ReleaseIntArrayElements(env, px, pixels, JNI_ABORT);
    return result;
}
