/* Compatibilidad con bionic (la libc de Android) para el port de GTA SA.
 * Se inyecta en cada unidad con -include (ver tools/sa-android/build.sh). */
#ifndef GLAUNCHER_ANDROID_COMPAT_H
#define GLAUNCHER_ANDROID_COMPAT_H

#if defined(__ANDROID__)
#include <android/api-level.h>

#if __ANDROID_API__ < 33
/* backtrace() solo existe desde Android 13 (API 33). Aquí devuelve 0 trazas: solo se usa para los
 * informes de depuración del "hang watchdog", no para jugar. */
static inline int backtrace(void **buffer, int size)
{
    (void)buffer;
    (void)size;
    return 0;
}
#endif

#endif /* __ANDROID__ */
#endif /* GLAUNCHER_ANDROID_COMPAT_H */
