#ifndef STUB_AUXV_H
#define STUB_AUXV_H
/* the old NDK has no <sys/auxv.h>; jxl.cpp provides a getauxval that reports no extra CPU features */
#define AT_HWCAP 16
#define AT_HWCAP2 26
#ifdef __cplusplus
extern "C" {
#endif
unsigned long getauxval(unsigned long type);
#ifdef __cplusplus
}
#endif
#endif
