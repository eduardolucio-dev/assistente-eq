#include <stdio.h>
#include <sys/utsname.h>

int main(void) {
    struct utsname u;
    uname(&u);
    printf("Olá! Rodando em %s %s (%s), dentro de uma aba.\n", u.sysname, u.release, u.machine);
    return 0;
}
