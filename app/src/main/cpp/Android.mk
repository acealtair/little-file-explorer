LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := aom
LOCAL_SRC_FILES := aomlibs/$(TARGET_ARCH_ABI)/libaom.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := jxl_dec
LOCAL_SRC_FILES := jxllibs/$(TARGET_ARCH_ABI)/libjxl_dec.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := hwy
LOCAL_SRC_FILES := jxllibs/$(TARGET_ARCH_ABI)/libhwy.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := brotlidec
LOCAL_SRC_FILES := jxllibs/$(TARGET_ARCH_ABI)/libbrotlidec.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := brotlicommon
LOCAL_SRC_FILES := jxllibs/$(TARGET_ARCH_ABI)/libbrotlicommon.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := jxlbridge
LOCAL_SRC_FILES := jxl.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/jxlheaders
LOCAL_CPPFLAGS := -std=gnu++11 -O2 -fno-exceptions -fno-rtti
LOCAL_STATIC_LIBRARIES := jxl_dec hwy brotlidec brotlicommon
LOCAL_LDLIBS := -lm
LOCAL_LDFLAGS := -Wl,--no-undefined
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := archives
LOCAL_CFLAGS := "-DSIZE_MAX=((size_t)-1)" -DAVIF_CODEC_AOM=1 -DAVIF_CODEC_AOM_DECODE=1 -DAVIF_CODEC_AOM_ENCODE=1 "-DAOM_IMG_FMT_YV1216=(AOM_IMG_FMT_YV12|AOM_IMG_FMT_HIGHBITDEPTH)" -std=gnu99 -O2 -D_7ZIP_PPMD_SUPPPORT -D_7ZIP_ST -Wno-error
LOCAL_STATIC_LIBRARIES := aom
LOCAL_LDLIBS := -lm
LOCAL_C_INCLUDES := $(LOCAL_PATH)/avif $(LOCAL_PATH)/aomheaders $(LOCAL_PATH)/lzma $(LOCAL_PATH)/bzip2 $(LOCAL_PATH)/webp
LOCAL_SRC_FILES := archives.c \
  bzip2/blocksort.c bzip2/bzlib.c bzip2/compress.c bzip2/crctable.c bzip2/decompress.c bzip2/huffman.c bzip2/randtable.c \
  lzma/7zAlloc.c lzma/7zArcIn.c lzma/7zBuf.c lzma/7zBuf2.c lzma/7zCrc.c lzma/7zCrcOpt.c lzma/7zDec.c lzma/CpuArch.c \
  lzma/Delta.c lzma/LzmaDec.c lzma/Lzma2Dec.c lzma/Bra.c lzma/Bra86.c lzma/BraIA64.c lzma/Bcj2.c \
  avif/alpha.c avif/avif.c avif/codec_aom.c avif/colr.c avif/diag.c avif/io.c avif/mem.c avif/obu.c avif/rawdata.c avif/read.c avif/reformat.c avif/reformat_libyuv.c avif/scale.c avif/stream.c avif/utils.c avif/write.c \
  lzma/Ppmd7.c lzma/Ppmd7Dec.c lzma/7zFile.c lzma/7zStream.c lzma/7zMain.c lzma/Xz.c lzma/XzDec.c lzma/XzCrc64.c lzma/XzCrc64Opt.c lzma/Sha256.c lzma/Alloc.c
# WebP decoder and encoder; the NEON versions are only for 64-bit ARM
WEBP_ALL := $(subst $(LOCAL_PATH)/,,$(wildcard $(LOCAL_PATH)/webp/src/*/*.c))
LOCAL_SRC_FILES += $(filter-out %_neon.c,$(WEBP_ALL))
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
LOCAL_SRC_FILES += $(filter %_neon.c,$(WEBP_ALL))
endif
include $(BUILD_SHARED_LIBRARY)
