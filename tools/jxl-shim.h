/* gaps in the old (android-3) C library headers, force-included while building libjxl */
#include <stdint.h>
#include <inttypes.h>
#ifndef PRIu64
#define PRIu64 "llu"
#endif
#ifndef PRId64
#define PRId64 "lld"
#endif
#ifndef PRIx64
#define PRIx64 "llx"
#endif
#ifndef PRIu32
#define PRIu32 "u"
#endif
#ifndef SIZE_MAX
#define SIZE_MAX ((size_t)-1)
#endif
#if defined(__cplusplus) && !defined(__LP64__)
#include <cmath>
namespace std {
using ::cbrt;
inline double log2(double x) { return ::log(x) / 0.69314718055994530942; }
inline float log2(float x) { return (float)(::log((double)x) / 0.69314718055994530942); }
}
#endif
