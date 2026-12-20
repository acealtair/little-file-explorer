#include <stdlib.h>
#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include "bzip2/bzlib.h"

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
