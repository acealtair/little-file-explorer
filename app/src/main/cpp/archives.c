#include <stdlib.h>
#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include "bzip2/bzlib.h"
#include "7zAlloc.h"
#include "7zCrc.h"
#include "Xz.h"
#include "src/webp/decode.h"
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

/* {width, height} of a WebP picture, or null when it is not one */
JNIEXPORT jintArray JNICALL Java_com_martinmimigames_simplefileexplorer_NativeArchives_webpSize
(JNIEnv *env, jclass c, jstring path) {
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    size_t n = 0;
    int w = 0, h = 0;
    jintArray out = NULL;
    unsigned char *data = readAll(p, &n);
    (*env)->ReleaseStringUTFChars(env, path, p);
    if (!data) return NULL;
    if (WebPGetInfo(data, n, &w, &h)) {
        jint v[2];
        v[0] = w;
        v[1] = h;
        out = (*env)->NewIntArray(env, 2);
        if (out) (*env)->SetIntArrayRegion(env, out, 0, 2, v);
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
