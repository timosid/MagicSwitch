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
#include "profile.h"

#define CHECK(x) do { if ((x)<0) { dprintf(2,"MS_ERROR %s errno=%d\n",#x,errno); _exit(125); } } while(0)
#define REQUIRE(x) do { if(!(x)) { dprintf(2,"MS_DENIED %s\n",#x); _exit(125); } } while(0)
#define APP "/data/user/0/org.magicswitch"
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
static void guest(uid_t uid,pid_t parent) {
    CHECK(setpgid(0,0));
    CHECK(unshare(CLONE_NEWNS|CLONE_NEWNET|CLONE_NEWUTS));
    CHECK(mount(NULL,"/",NULL,MS_REC|MS_PRIVATE,NULL));
    CHECK(sethostname("debian",6));
    int base=directory(AT_FDCWD,APP,uid);
    int files=directory(base,"files",uid);
    int root=directory(files,"linux-0",uid);
    CHECK(fchdir(root));
    CHECK(mount(".",".",NULL,MS_BIND,NULL));
    // Reopen the top mount, never use the descriptor underneath the bind for chroot.
    int top=directory(files,"linux-0",uid);
    CHECK(fchdir(top));
    CHECK(mount(NULL,".",NULL,MS_BIND|MS_REMOUNT|MS_RDONLY|MS_NOSUID|MS_NODEV,NULL));
    struct statvfs v;
    CHECK(statvfs(".",&v));
    REQUIRE((v.f_flag&(ST_RDONLY|ST_NOSUID|ST_NODEV))==(ST_RDONLY|ST_NOSUID|ST_NODEV));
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
    CHECK(chdir("/tmp"));
    CHECK(restrict_calls());
    REQUIRE(socket(AF_INET,SOCK_STREAM,0)==-1 && errno==ENOSYS);
    REQUIRE(access("/data",F_OK)!=0 && access("/proc/self",F_OK)!=0 && access("/dev/block",F_OK)!=0);
    const char ready[]="MS_ISOLATED chroot mnt net uts ro nodev nosuid tmpfs uid-drop caps=0 nnp seccomp\n";
    CHECK(write(1,ready,sizeof(ready)-1));
    char *env[]={"PATH=/usr/bin:/bin","HOME=/tmp","TMPDIR=/tmp","LANG=C.UTF-8","TERM=dumb","PS1=debian$ ",NULL};
#ifdef __x86_64__
    char *args[]={"/ms-translate","/bin/dash","-i",NULL};
#else
    char *args[]={"/bin/dash","-i",NULL};
#endif
    CHECK(execve(args[0],args,env));
}
#ifdef __x86_64__
// One-shot userdebug AVD transport. No listener or command interpreter runs as root.
static void connect_test(uid_t uid) {
    struct sockaddr_un a={.sun_family=AF_UNIX};
    const char name[]="org.magicswitch.avd.v3";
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
static int transfer(int src,int dst){
    char buf[4096];
    ssize_t n=read(src,buf,sizeof(buf));
    if(n<=0)return -1;
    return write(dst,buf,n)==n?0:-1;
}
int main(void) {
    REQUIRE(getuid()==0);
    struct stat s;
    CHECK(lstat(APP,&s));
    REQUIRE(S_ISDIR(s.st_mode)&&s.st_uid>=10000&&s.st_uid<20000);
#ifdef __x86_64__
    connect_test(s.st_uid);
#endif
    int in[2],out[2];
    CHECK(pipe2(in,O_CLOEXEC));
    CHECK(pipe2(out,O_CLOEXEC));
    pid_t parent=getpid();
    pid_t child=fork();
    CHECK(child);
    if(!child){
        CHECK(dup2(in[0],0)); CHECK(dup2(out[1],1)); CHECK(dup2(out[1],2));
        guest(s.st_uid,parent);
        _exit(125);
    }
    close(in[0]); close(out[1]);
    signal(SIGPIPE,SIG_IGN);
    // Keep the leader unreaped until its whole process group is gone.
    struct pollfd fds[]={{0,POLLIN,0},{out[0],POLLIN,0}};
    while(poll(fds,2,900000)>0){
        if(fds[1].revents && transfer(out[0],1)<0)break;
        if(fds[0].revents && transfer(0,in[1])<0)break;
    }
    kill(-child,SIGKILL);
    kill(child,SIGKILL);
    int status=0;
    CHECK(waitpid(child,&status,0));
    return WIFEXITED(status)?WEXITSTATUS(status):128+WTERMSIG(status);
}
