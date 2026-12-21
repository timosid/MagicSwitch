/* A deliberately small Linux shell profile. Default-deny on both Android ABIs. */
#include <linux/audit.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <stddef.h>
#include <sys/syscall.h>

#define ALLOW(call) BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_##call,0,1), BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW)
#define TTY(cmd) BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,cmd,0,1), BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW)
#define DENY(e) BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ERRNO|(e))
#ifdef __aarch64__
#define ARCH AUDIT_ARCH_AARCH64
#else
#define ARCH AUDIT_ARCH_X86_64
#endif

static int restrict_calls(void) {
    struct sock_filter filter[] = {
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,arch)),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,ARCH,1,0),
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_KILL_PROCESS),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,nr)),
        // No changes of group, namespace, credentials, no tracer, host IPC or networking.
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_clone,0,4),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        BPF_JUMP(BPF_JMP|BPF_JSET|BPF_K,CLONE_PARENT|CLONE_NEWNS|CLONE_NEWUSER|
            CLONE_NEWNET|CLONE_NEWPID|CLONE_NEWUTS|CLONE_NEWIPC|CLONE_NEWCGROUP,0,1),
        DENY(EPERM), BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW),
        // This guest only has a slave PTY and regular files. No TIOCSTI or group changes.
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_ioctl,0,20),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[1])),
        TTY(TCGETS),TTY(TCSETS),TTY(TCSETSW),TTY(TCSETSF),
        TTY(TIOCGWINSZ),TTY(TIOCGPGRP),TTY(FIOCLEX),TTY(FIONBIO),TTY(FIONREAD),DENY(ENOTTY),
#if defined(MS_ADMIN) && !defined(MS_GRAPHICS)
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_socket,0,10),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,AF_INET,2,0),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,AF_INET6,1,0),
        DENY(EAFNOSUPPORT),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[1])),
        BPF_STMT(BPF_ALU|BPF_AND|BPF_K,15),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,SOCK_STREAM,1,0),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,SOCK_DGRAM,0,1),
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW),
        DENY(EPERM),
        ALLOW(socketpair),ALLOW(connect),ALLOW(sendto),ALLOW(recvfrom),ALLOW(shutdown),
        ALLOW(sendmsg),ALLOW(recvmsg),ALLOW(getsockopt),ALLOW(setsockopt),
        ALLOW(getsockname),ALLOW(getpeername),ALLOW(flock),ALLOW(fallocate),
        ALLOW(fchmod),ALLOW(fchmodat),ALLOW(fchown),ALLOW(fchownat),ALLOW(linkat),
        ALLOW(symlinkat),ALLOW(utimensat),ALLOW(renameat2),ALLOW(syncfs),
        ALLOW(getresuid),ALLOW(getresgid),ALLOW(getxattr),ALLOW(lgetxattr),ALLOW(fgetxattr),
        ALLOW(close_range),ALLOW(sendfile),ALLOW(copy_file_range),ALLOW(capget),
#endif
#ifdef MS_DESKTOP
        ALLOW(setuid),ALLOW(setgid),ALLOW(setresgid),ALLOW(linkat),ALLOW(symlinkat),ALLOW(utimensat),ALLOW(renameat2),ALLOW(getxattr),ALLOW(lgetxattr),ALLOW(fgetxattr),ALLOW(close_range),ALLOW(capget),ALLOW(sendfile),ALLOW(copy_file_range),ALLOW(getitimer),ALLOW(getpriority),ALLOW(getcpu),
#endif
#ifdef MS_GRAPHICS
#ifdef MS_DESKTOP
        // Only inside an isolated namespace with lo as the sole interface.
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_socket,0,9),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        TTY(AF_UNIX),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,(unsigned)(online?AF_INET:AF_UNIX),0,3),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[1])),
        BPF_STMT(BPF_ALU|BPF_AND|BPF_K,15),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,SOCK_STREAM,1,0),
        DENY(ENOSYS),
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW),
#else
        // Filesystem socket names live under chroot, abstract names in the private network namespace.
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_socket,0,4),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        TTY(AF_UNIX),DENY(ENOSYS),
#endif
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_socketpair,0,4),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        TTY(AF_UNIX),DENY(ENOSYS),
        ALLOW(bind),ALLOW(connect),ALLOW(listen),ALLOW(accept4),ALLOW(accept),
        ALLOW(sendmsg),ALLOW(recvmsg),ALLOW(sendto),ALLOW(recvfrom),ALLOW(shutdown),
        ALLOW(getsockopt),ALLOW(setsockopt),ALLOW(getsockname),ALLOW(getpeername),
        ALLOW(timerfd_create),ALLOW(timerfd_settime),ALLOW(timerfd_gettime),ALLOW(signalfd4),
        ALLOW(memfd_create),ALLOW(flock),ALLOW(fallocate),ALLOW(fchmod),ALLOW(fchmodat),
        ALLOW(inotify_init1),ALLOW(inotify_add_watch),ALLOW(inotify_rm_watch),
        ALLOW(setresuid),ALLOW(getresuid),ALLOW(getresgid),ALLOW(getcpu),ALLOW(sched_getscheduler),
#ifdef __x86_64__
        ALLOW(chmod),ALLOW(epoll_create),ALLOW(signalfd),
#endif
#endif
        ALLOW(read),ALLOW(write),ALLOW(readv),ALLOW(writev),ALLOW(close),ALLOW(pread64),
        ALLOW(pwrite64),ALLOW(lseek),ALLOW(openat),ALLOW(newfstatat),ALLOW(fstat),
        ALLOW(readlinkat),ALLOW(faccessat),ALLOW(fcntl),ALLOW(fsync),ALLOW(fdatasync),
        ALLOW(getdents64),ALLOW(statfs),ALLOW(fstatfs),ALLOW(chdir),ALLOW(fchdir),
        ALLOW(getcwd),ALLOW(dup),ALLOW(dup3),ALLOW(pipe2),ALLOW(ppoll),ALLOW(pselect6),
        ALLOW(unlinkat),ALLOW(mkdirat),ALLOW(renameat),ALLOW(ftruncate),ALLOW(umask),
        ALLOW(getpid),ALLOW(getppid),ALLOW(gettid),ALLOW(getuid),ALLOW(geteuid),
        ALLOW(getgid),ALLOW(getegid),ALLOW(getgroups),ALLOW(getpgid),ALLOW(getsid),
        ALLOW(mmap),ALLOW(mprotect),ALLOW(mremap),ALLOW(munmap),ALLOW(madvise),ALLOW(brk),
        ALLOW(sched_getaffinity),ALLOW(sched_yield),ALLOW(futex),ALLOW(set_tid_address),
        ALLOW(set_robust_list),ALLOW(getrandom),ALLOW(gettimeofday),ALLOW(clock_gettime),
        ALLOW(clock_getres),ALLOW(clock_nanosleep),ALLOW(nanosleep),ALLOW(times),
        ALLOW(getrusage),ALLOW(sysinfo),ALLOW(uname),ALLOW(getrlimit),ALLOW(getitimer),
        ALLOW(setitimer),ALLOW(rt_sigaction),ALLOW(rt_sigprocmask),ALLOW(rt_sigreturn),
        ALLOW(rt_sigsuspend),ALLOW(rt_sigpending),ALLOW(sigaltstack),ALLOW(rt_sigtimedwait),
        ALLOW(exit),ALLOW(exit_group),ALLOW(wait4),ALLOW(waitid),ALLOW(execve),
        ALLOW(eventfd2),ALLOW(epoll_create1),ALLOW(epoll_ctl),ALLOW(epoll_pwait),
        ALLOW(restart_syscall),ALLOW(membarrier),
#ifdef __NR_rseq
        ALLOW(rseq),
#endif
#ifdef __NR_statx
        ALLOW(statx),
#endif
#ifdef __NR_faccessat2
        ALLOW(faccessat2),
#endif
#ifdef __x86_64__
        ALLOW(arch_prctl),ALLOW(readlink),ALLOW(access),ALLOW(open),ALLOW(stat),ALLOW(lstat),
        ALLOW(poll),ALLOW(select),ALLOW(dup2),ALLOW(pipe),ALLOW(fork),ALLOW(vfork),ALLOW(getpgrp),
        ALLOW(time),ALLOW(unlink),ALLOW(mkdir),ALLOW(rmdir),ALLOW(rename),ALLOW(epoll_wait),
#endif
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_prlimit64,0,3),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,args[0])),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,0,0,1),
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW),
        DENY(ENOSYS)
    };
    struct sock_fprog prog = {(unsigned short)(sizeof(filter)/sizeof(filter[0])),filter};
    return prctl(PR_SET_SECCOMP,SECCOMP_MODE_FILTER,&prog,0,0);
}
