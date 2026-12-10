#include <limits.h>
#include <stdio.h>
#include <sys/wait.h>
#include <unistd.h>

int main(int argc, char **argv) {
    (void) argv;
    char exe[PATH_MAX] = {0};
    readlink("/proc/self/exe", exe, sizeof(exe) - 1);
    printf("c7hello pid=%d argc=%d exe=%s\n", getpid(), argc, exe);
    fflush(stdout);
    pid_t pid = fork();
    if (pid == 0) {
        execl("/system/bin/toybox", "toybox", "echo", "child-ok", (char *) NULL);
        _exit(127);
    }
    int status = 0;
    waitpid(pid, &status, 0);
    printf("child exit=%d\n", WIFEXITED(status) ? WEXITSTATUS(status) : -1);
    return 0;
}
