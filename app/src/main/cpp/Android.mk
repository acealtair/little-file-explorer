LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := archives
LOCAL_CFLAGS := -O2 -D_7ZIP_PPMD_SUPPPORT -D_7ZIP_ST -Wno-error
LOCAL_C_INCLUDES := $(LOCAL_PATH)/lzma $(LOCAL_PATH)/bzip2
LOCAL_SRC_FILES := archives.c \
  bzip2/blocksort.c bzip2/bzlib.c bzip2/compress.c bzip2/crctable.c bzip2/decompress.c bzip2/huffman.c bzip2/randtable.c \
  lzma/7zAlloc.c lzma/7zArcIn.c lzma/7zBuf.c lzma/7zBuf2.c lzma/7zCrc.c lzma/7zCrcOpt.c lzma/7zDec.c lzma/CpuArch.c \
  lzma/Delta.c lzma/LzmaDec.c lzma/Lzma2Dec.c lzma/Bra.c lzma/Bra86.c lzma/BraIA64.c lzma/Bcj2.c \
  lzma/Ppmd7.c lzma/Ppmd7Dec.c lzma/7zFile.c lzma/7zStream.c lzma/7zMain.c lzma/Xz.c lzma/XzDec.c lzma/XzCrc64.c lzma/XzCrc64Opt.c lzma/Sha256.c lzma/Alloc.c
include $(BUILD_SHARED_LIBRARY)
