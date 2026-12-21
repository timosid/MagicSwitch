// One-shot ARM64 Debian smoke test. Never accepts arbitrary shell input.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <linux/capability.h>
#include <pty.h>
#include <sched.h>
#include <signal.h>
#include <stdio.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>
#include "profile.h"
#define CHECK(c) do{if(!(c)){dprintf(2,"FAIL line=%d errno=%d\n",__LINE__,errno);_exit(125);}}while(0)
static void limit(int k,rlim_t v){
    struct rlimit a={v,v};
    CHECK(!setrlimit(k,&a));
}
int main(void){
    struct stat s;
    CHECK(!getuid()&&!stat(".",&s)&&!s.st_uid&&(s.st_mode&0777)==0700);
    int in[2],out[2];
    CHECK(!pipe2(in,O_CLOEXEC)&&!pipe2(out,O_CLOEXEC));
    pid_t pid=fork();
    CHECK(pid>=0);
    if(!pid){
        CHECK(!unshare(CLONE_NEWNS|CLONE_NEWNET|CLONE_NEWUTS));
        CHECK(!chroot("root")&&!chdir("/"));
        CHECK(dup2(in[0],0)==0&&dup2(out[1],1)==1&&dup2(out[1],2)==2);
        CHECK(!syscall(__NR_close_range,3,~0U,0));
        limit(RLIMIT_CPU,2);limit(RLIMIT_AS,64<<20);limit(RLIMIT_CORE,0);
        limit(RLIMIT_FSIZE,0);limit(RLIMIT_NOFILE,16);
        alarm(5);
        CHECK(!prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)&&!setgroups(0,NULL));
        CHECK(!setresgid(65534,65534,65534)&&!setresuid(65534,65534,65534));
        struct __user_cap_header_struct h={_LINUX_CAPABILITY_VERSION_3,0};
        struct __user_cap_data_struct caps[2]={{0}};
        CHECK(!syscall(__NR_capget,&h,caps)&&getgroups(0,NULL)==0&&getuid()==65534);
        for(int i=0;i<2;i++)CHECK(!(caps[i].effective|caps[i].permitted|caps[i].inheritable));
        struct sock_filter nofork[]={
            BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,nr)),
            BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_clone,0,1),DENY(EPERM),
            BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_clone3,0,1),DENY(EPERM),
            BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW)};
        struct sock_fprog prog={sizeof(nofork)/sizeof(nofork[0]),nofork};
        CHECK(!prctl(PR_SET_SECCOMP,SECCOMP_MODE_FILTER,&prog,0,0)&&!restrict_calls());
        char *args[]={"/bin/dash","-es",NULL},*env[]={"PATH=/bin","LANG=C",NULL};
        execve(args[0],args,env);
        _exit(126);
    }
    close(in[0]);close(out[1]);
    const char script[]=". /etc/os-release\n[ \"$ID\" = debian ]\n[ ! -e /data ]\n[ ! -e /proc/self ]\n[ ! -e /dev/block ]\n[ ! -w / ]\necho \"$PRETTY_NAME\"\npwd\necho CLI_PASS_$((6*7))\n";
    CHECK(write(in[1],script,sizeof(script)-1)==sizeof(script)-1);
    close(in[1]);
    char b[512];
    ssize_t n;
    while((n=read(out[0],b,sizeof(b)))>0)CHECK(write(1,b,n)==n);
    int st;
    CHECK(waitpid(pid,&st,0)==pid);
    printf("wait_status=%d\n",st);
    return st?1:0;
}
