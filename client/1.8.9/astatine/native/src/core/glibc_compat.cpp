
// with the headers of glibc 2.38 and later, strtol and its siblings are routed to C23 versions that older ones do not
// have
// defining them here keeps the library working on glibc 2.35 (Ubuntu 22.04, Debian 12)
// the C23 versions only differ in reading "0b" prefixes, which nothing here relies on
// "used" and default visibility keep link-time optimization from dropping them before the static C++ runtime is linked
// Java loads the library privately, so exporting them changes nothing for other libraries
#if defined(__linux__)
#include <features.h>  // defines __GLIBC__
#endif
#if defined(__linux__) && defined(__GLIBC__)

extern "C" {
long sapphire_plain_strtol(const char *text, char **end, int base) __asm__("strtol");
unsigned long sapphire_plain_strtoul(const char *text, char **end, int base) __asm__("strtoul");
long long sapphire_plain_strtoll(const char *text, char **end, int base) __asm__("strtoll");
unsigned long long sapphire_plain_strtoull(const char *text, char **end, int base) __asm__("strtoull");

__attribute__((used, visibility("default"))) long __isoc23_strtol(const char *text, char **end, int base) {
    return sapphire_plain_strtol(text, end, base);
}

__attribute__((used, visibility("default"))) unsigned long __isoc23_strtoul(const char *text, char **end, int base) {
    return sapphire_plain_strtoul(text, end, base);
}

__attribute__((used, visibility("default"))) long long __isoc23_strtoll(const char *text, char **end, int base) {
    return sapphire_plain_strtoll(text, end, base);
}

__attribute__((used, visibility("default"))) unsigned long long __isoc23_strtoull(const char *text, char **end, int base) {
    return sapphire_plain_strtoull(text, end, base);
}
}

#endif
