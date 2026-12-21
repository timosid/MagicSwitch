#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <linux/capability.h>
#include <poll.h>
#include <sched.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mount.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>
#include <pty.h>
#include <sys/file.h>
#include "profile.h"

#define CHECK(x) do { if ((x)<0) { dprintf(2,"MS_ERROR %s errno=%d\n",#x,errno); _exit(125); } } while(0)
#define REQUIRE(x) do { if(!(x)) { dprintf(2,"MS_DENIED %s\n",#x); _exit(125); } } while(0)
#ifdef MS_LOCAL
#define APP "/data/user/0/org.magicswitch.local"
#else
#define APP "/data/user/0/org.magicswitch"
#endif
static int directory(int parent,const char *name,uid_t uid) {
    int fd=openat(parent,name,O_DIRECTORY|O_RDONLY|O_NOFOLLOW|O_CLOEXEC);
    CHECK(fd);
    struct stat s;
    CHECK(fstat(fd,&s));
    REQUIRE(s.st_uid==uid);
    return fd;
}
static void limit(int type,rlim_t n) {
    struct rlimit max={n,n};
    CHECK(setrlimit(type,&max));
}
static void close_extra(void) {
    // All inherited descriptors, including paths and control channels, must go.
    if(syscall(__NR_close_range,3,~0U,0)==0)return;
    struct rlimit r;
    CHECK(getrlimit(RLIMIT_NOFILE,&r));
    REQUIRE(r.rlim_max<=1048576);
    for(int i=3;i<(int)r.rlim_max;i++)close(i);
}
#ifdef MS_GRAPHICS
#define TREE "gui-05"
#define ENDPOINT "org.magicswitch.gui.v5"
#else
#define TREE "linux-0"
#define ENDPOINT "org.magicswitch.avd.v4"
#endif
#ifdef MS_ADMIN
#include "admin.h"
#else
static void guest(uid_t uid,pid_t parent) {

    CHECK(unshare(CLONE_NEWNS|CLONE_NEWNET|CLONE_NEWUTS));
    CHECK(mount(NULL,"/",NULL,MS_REC|MS_PRIVATE,NULL));
    CHECK(sethostname("debian",6));
    int base=directory(AT_FDCWD,APP,uid);
    int files=directory(base,"files",uid);
    int root=directory(files,TREE,uid);
    CHECK(fchdir(root));
    CHECK(mount(".",".",NULL,MS_BIND,NULL));
    // Reopen the top mount, never use the descriptor underneath the bind for chroot.
    int top=directory(files,TREE,uid);
    CHECK(fchdir(top));
    CHECK(mount(NULL,".",NULL,MS_BIND|MS_REMOUNT|MS_RDONLY|MS_NOSUID|MS_NODEV,NULL));
    struct statvfs v;
    CHECK(statvfs(".",&v));
    REQUIRE((v.f_flag&(ST_RDONLY|ST_NOSUID|ST_NODEV))==(ST_RDONLY|ST_NOSUID|ST_NODEV));
    struct stat actual;
#ifndef MS_GRAPHICS
    // Source and destination are pinned by descriptors, never guest-provided paths.
    int source=directory(files,"home-0",uid);
    struct stat mode;
    CHECK(fstat(source,&mode));
    REQUIRE((mode.st_mode&0777)==0700);
    int target=directory(top,"home",uid);
    char path[64];
    snprintf(path,sizeof(path),"/proc/self/fd/%d",source);
    CHECK(fchdir(target));
    CHECK(mount(path,".",NULL,MS_BIND,NULL));
    int home=directory(top,"home",uid);
    CHECK(fchdir(home));
    CHECK(fstat(home,&actual));
    REQUIRE(actual.st_dev==mode.st_dev && actual.st_ino==mode.st_ino);
    CHECK(mount(NULL,".",NULL,MS_BIND|MS_REMOUNT|MS_NOEXEC|MS_NOSUID|MS_NODEV,NULL));
    CHECK(statvfs(".",&v));
    REQUIRE((v.f_flag&(ST_RDONLY|ST_NOSUID|ST_NODEV|ST_NOEXEC))==(ST_NOSUID|ST_NODEV|ST_NOEXEC));
#endif
    int temp=directory(top,"tmp",uid);
    CHECK(fchdir(temp));
    CHECK(mount("tmpfs",".","tmpfs",MS_NODEV|MS_NOSUID|MS_NOEXEC,"size=32m,mode=1777"));
    CHECK(fchdir(top));
    CHECK(chroot("."));
    CHECK(chdir("/"));
    close_extra();
    limit(RLIMIT_CORE,0);
    limit(RLIMIT_NOFILE,128);
    limit(RLIMIT_NPROC,48);
    limit(RLIMIT_FSIZE,32UL<<20);
    limit(RLIMIT_AS,1024UL<<20);
    limit(RLIMIT_CPU,600);
    CHECK(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0));
    CHECK(setgroups(0,NULL));
    CHECK(setresgid(uid,uid,uid));
    CHECK(setresuid(uid,uid,uid));
    CHECK(prctl(PR_SET_PDEATHSIG,SIGKILL));
    REQUIRE(getppid()==parent && getuid()==uid && geteuid()==uid && getgroups(0,NULL)==0);
    struct __user_cap_header_struct h={_LINUX_CAPABILITY_VERSION_3,0};
    struct __user_cap_data_struct caps[2]={{0}};
    CHECK(syscall(__NR_capset,&h,caps));
    CHECK(syscall(__NR_capget,&h,caps));
    REQUIRE(!(caps[0].effective|caps[1].effective|caps[0].permitted|caps[1].permitted));
#ifdef MS_GRAPHICS
    CHECK(chdir("/tmp"));
#else
    CHECK(chdir("/home"));
#endif
    umask(0077);
    CHECK(restrict_calls());
    REQUIRE(socket(AF_INET,SOCK_STREAM,0)==-1 && errno==ENOSYS);
    const char *hidden[]={"/data","/proc/self","/dev/block","/sys/class","/dev/binder"};
    for(size_t i=0;i<sizeof(hidden)/sizeof(*hidden);i++)
        REQUIRE(fstatat(AT_FDCWD,hidden[i],&actual,AT_SYMLINK_NOFOLLOW)==-1 && errno==ENOENT);
#ifdef MS_GRAPHICS
    char *env[]={"PATH=/usr/bin:/bin","LANG=C.UTF-8","LD_LIBRARY_PATH=/usr/lib/aarch64-linux-gnu:/usr/lib/x86_64-linux-gnu","USER=guest",NULL};
    char *args[]={"/bin/sh","/launch",NULL};
#else
    REQUIRE(isatty(0) && isatty(1) && isatty(2));
    const char ready[]="MS_ISOLATED chroot mnt net uts ro nodev nosuid tmpfs uid-drop caps=0 nnp seccomp pty home-noexec\n";
    CHECK(write(1,ready,sizeof(ready)-1));
    char *env[]={"PATH=/usr/bin:/bin","HOME=/home","TMPDIR=/tmp","LANG=C.UTF-8","TERM=dumb","PS1=debian$ ",NULL};
#ifdef __x86_64__
    char *args[]={"/ms-translate","/bin/dash","+m","-i",NULL};
#else
    char *args[]={"/bin/dash","+m","-i",NULL};
#endif
#endif
    CHECK(execve(args[0],args,env));
}
#endif
#ifdef __x86_64__
// One-shot userdebug AVD transport. No listener or command interpreter runs as root.
static void connect_test(uid_t uid) {
    struct sockaddr_un a={.sun_family=AF_UNIX};
    const char name[]=ENDPOINT;
    memcpy(a.sun_path+1,name,sizeof(name)-1);
    for(int i=0;i<600;i++){
        int s=socket(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0);
        CHECK(s);
        if(connect(s,(struct sockaddr*)&a,offsetof(struct sockaddr_un,sun_path)+sizeof(name))==0){
            struct ucred peer;
            socklen_t len=sizeof(peer);
            CHECK(getsockopt(s,SOL_SOCKET,SO_PEERCRED,&peer,&len));
            REQUIRE(peer.uid==uid);
            for(int j=0;j<3;j++)CHECK(dup2(s,j));
            close(s);
            return;
        }
        close(s);
        usleep(500000);
    }
    _exit(124);
}
#endif
// Bounded nonblocking relay. Never write into a stalled PTY while the app is closing.
struct queue { unsigned char data[4096]; size_t pos,end; };
static int pump(struct queue *q,int src,int dst,short from,short to){
    if(q->end==0 && (from&(POLLIN|POLLHUP|POLLERR))){
        ssize_t n=read(src,q->data,sizeof(q->data));
        if(n<0 && (errno==EAGAIN||errno==EINTR))return 0;
        if(n<=0)return -1;
        q->end=n;
    }
    if(q->end && (to&POLLOUT)){
        ssize_t n=write(dst,q->data+q->pos,q->end-q->pos);
        if(n<0 && (errno==EAGAIN||errno==EINTR))return 0;
        if(n<=0)return -1;
        q->pos+=n;
        if(q->pos==q->end)q->pos=q->end=0;
    }
    return 0;
}
static void relay(int master,pid_t child,int storage){
    struct queue in={0},out={0};
    for(;;){
        struct pollfd fds[]={{0,in.end?0:POLLIN,0},{1,out.end?POLLOUT:0,0},
            {master,(out.end?0:POLLIN)|(in.end?POLLOUT:0),0}};
        int n=poll(fds,3,1000);
        if(n<0 && errno==EINTR)continue;
        if(n<0 || (fds[0].revents&(POLLHUP|POLLERR|POLLNVAL)) ||
                  (fds[1].revents&(POLLHUP|POLLERR|POLLNVAL)))break;
        if(pump(&out,master,1,fds[2].revents,fds[1].revents)<0)break;
        if(pump(&in,0,master,fds[0].revents,fds[2].revents)<0)break;
        siginfo_t info={0};
        if(waitid(P_PID,child,&info,WEXITED|WNOHANG|WNOWAIT)<0)break;
        if(info.si_pid && !out.end && !(fds[2].revents&POLLIN))break;
        struct statvfs space;
        if(fstatvfs(storage,&space)<0 || (space.f_blocks &&
           (uint64_t)space.f_bavail*space.f_frsize<(256ULL<<20)))break;
    }
}
int main(void) {
    REQUIRE(getuid()==0);
    struct stat s;
    CHECK(lstat(APP,&s));
    REQUIRE(S_ISDIR(s.st_mode)&&s.st_uid>=10000&&s.st_uid<20000);
#ifdef __x86_64__
    connect_test(s.st_uid);
#endif
#ifdef MS_ARM_BENCH
    // Only the disposable RAM machine needs a host devpts and proc.
    REQUIRE(getpid()==1);
    CHECK(mkdir("/proc",0755));
    CHECK(mount("proc","/proc","proc",0,NULL));
    CHECK(mkdir("/dev/pts",0755));
    CHECK(mount("devpts","/dev/pts","devpts",0,"ptmxmode=0666"));
    CHECK(symlink("pts/ptmx","/dev/ptmx"));
#endif
    int storage=directory(AT_FDCWD,APP,s.st_uid);
    CHECK(flock(storage,LOCK_EX|LOCK_NB));
#ifdef MS_ADMIN
    prepare_admin(storage,s.st_uid);
#endif
    int master,slave;
#ifdef MS_GRAPHICS
    int channel[2];
    CHECK(socketpair(AF_UNIX,SOCK_STREAM,0,channel));
    master=channel[0];slave=channel[1];
#ifdef MS_ARM_BENCH
    struct termios raw;
    CHECK(tcgetattr(0,&raw));
    cfmakeraw(&raw);
    CHECK(tcsetattr(0,TCSANOW,&raw));
#endif
#else
    CHECK(openpty(&master,&slave,NULL,NULL,NULL));
    struct winsize size={.ws_row=24,.ws_col=80};
    CHECK(ioctl(slave,TIOCSWINSZ,&size));
#endif
    for(int i=0;i<3;i++){
        int fd=i==2?master:i;
        CHECK(fcntl(fd,F_SETFL,fcntl(fd,F_GETFL)|O_NONBLOCK));
    }
    pid_t parent=getpid();
    pid_t child=fork();
    CHECK(child);
    if(!child){
        close(master);
        CHECK(setsid());
#ifndef MS_GRAPHICS
        CHECK(ioctl(slave,TIOCSCTTY,0));
#endif
        for(int i=0;i<3;i++)CHECK(dup2(slave,i));
        guest(s.st_uid,parent);
        _exit(125);
    }
    close(slave);
    signal(SIGPIPE,SIG_IGN);
    relay(master,child,storage);
    close(master);
    kill(-child,SIGKILL);
    kill(child,SIGKILL);
    int status=0;
    CHECK(waitpid(child,&status,0));
    return WIFEXITED(status)?WEXITSTATUS(status):128+WTERMSIG(status);
}
