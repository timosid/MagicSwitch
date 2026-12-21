// RAM-only system test appliance. Never run as an Android root helper.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <linux/capability.h>
#include <poll.h>
#include <pty.h>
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
#include <sys/wait.h>
#include <unistd.h>
#include "profile.h"

#define ROOT "/data/user/0/org.magicswitch/files/linux-0"
#define CG "/cg/session"
#define UID 41001
#define MUST(x) do{if(!(x)){dprintf(2,"FAIL line=%d errno=%d\n",__LINE__,errno);if(getpid()==1){puts("SESSION_BENCH_FAIL");for(;;)pause();}_exit(125);}}while(0)
static void put(const char *file,const char *v){
    int f=open(file,O_WRONLY|O_NOFOLLOW|O_CLOEXEC);
    if(f<0)dprintf(2,"Unavailable %s\n",file);
    MUST(f>=0&&write(f,v,strlen(v))==(ssize_t)strlen(v)&&close(f)==0);
}
static int matches(const char *file,const char *v,int exact){
    char buf[2048];
    int f=open(file,O_RDONLY|O_NOFOLLOW|O_CLOEXEC);
    MUST(f>=0);
    ssize_t n=read(f,buf,sizeof(buf)-1);
    MUST(n>0&&close(f)==0);
    buf[n]=0;
    return exact ? !strcmp(buf,v) : strstr(buf,v)!=NULL;
}
static int contains(const char *file,const char *v){
    return matches(file,v,0);
}
static void limit(const char *file,const char *v){
    put(file,v);
    MUST(matches(file,v,1));
}
static int reap(pid_t p){
    int s;
    for(int i=0;i<200;i++){
        pid_t rc=waitpid(p,&s,WNOHANG);
        if(rc==p)return s;
        if(rc<0&&errno!=EINTR)return -1;
        usleep(10000);
    }
    kill(p,SIGKILL);
    return -1;
}
static void empty(void){
    // PID 1 remains outside the session. cgroup.kill includes all descendants.
    put(CG "/cgroup.kill","1");
    for(int i=0;i<500;i++){
        int s;
        pid_t p;
        do{p=waitpid(-1,&s,WNOHANG);}while(p>0);
        if(p<0&&errno==ECHILD&&contains(CG "/cgroup.events","populated 0\n")){
            MUST(rmdir(CG)==0);
            return;
        }
        usleep(10000);
    }
    MUST(0);
}
static void sandbox(int ready,int input,char *const args[]){
    put(CG "/cgroup.procs","0");
    MUST(contains("/proc/self/cgroup","0::/session\n"));
    MUST(unshare(CLONE_NEWNS|CLONE_NEWNET|CLONE_NEWUTS)==0);
    MUST(mount(NULL,"/",NULL,MS_REC|MS_PRIVATE,NULL)==0);
    MUST(chdir(ROOT)==0&&mount(".",".",NULL,MS_BIND,NULL)==0&&chdir(ROOT)==0);
    MUST(mount(NULL,".",NULL,MS_BIND|MS_REMOUNT|MS_RDONLY|MS_NOSUID|MS_NODEV,NULL)==0);
    MUST(mount("tmpfs","tmp","tmpfs",MS_NODEV|MS_NOSUID|MS_NOEXEC,
        "size=4m,nr_inodes=256,mode=0700,uid=41001,gid=41001")==0);
    MUST(chroot(".")==0&&chdir("/tmp")==0);
    MUST(dup2(input,0)==0&&dup2(ready,1)==1&&dup2(ready,2)==2);
    MUST(syscall(__NR_close_range,3,~0U,0)==0);
    struct rlimit zero={0,0},files={64,64};
    MUST(!setrlimit(RLIMIT_CORE,&zero)&&!setrlimit(RLIMIT_NOFILE,&files));
    MUST(!prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)&&!setgroups(0,NULL));
    MUST(!setresgid(UID,UID,UID)&&!setresuid(UID,UID,UID));
    struct __user_cap_header_struct h={_LINUX_CAPABILITY_VERSION_3,0};
    struct __user_cap_data_struct caps[2]={{0}};
    MUST(!syscall(__NR_capget,&h,caps));
    for(int i=0;i<2;i++)MUST(!(caps[i].effective|caps[i].permitted|caps[i].inheritable));
    MUST(getgroups(0,NULL)==0&&getuid()==UID&&getgid()==UID);
    struct stat root,proc;
    MUST(!stat("/",&root)&&!stat("/proc",&proc)&&root.st_dev==proc.st_dev);
    MUST(!restrict_calls());
    char *env[]={"PATH=/usr/bin:/bin","HOME=/tmp","LANG=C",NULL};
    execve(args[0],args,env);
    if(errno==ENOENT)write(2,"ENOENT\n",7);
    _exit(126);
}
enum operation { STOP, CRASH, LOST_CONTROL, BAD_EXEC };
static void session(enum operation op,char *const args[]){
    MUST(mkdir(CG,0700)==0);
    limit(CG "/pids.max","8\n");
    limit(CG "/memory.max","100663296\n");
    limit(CG "/memory.swap.max","0\n");
    limit(CG "/cpu.max","50000 100000\n");
    limit(CG "/memory.oom.group","1\n");
    put(CG "/cgroup.kill","1"); // require support before fork
    int ready[2],input[2],command[2];
    MUST(!pipe2(command,O_CLOEXEC));
    MUST(!pipe2(ready,O_CLOEXEC)&&!pipe2(input,O_CLOEXEC));
    pid_t guard=fork();
    MUST(guard>=0);
    if(!guard){
        pid_t leader=fork();
        MUST(leader>=0);
        if(!leader)sandbox(ready[1],input[0],args);
        close(ready[1]);close(ready[0]);close(input[1]);close(command[1]);
        int watch=syscall(__NR_pidfd_open,leader,0);
        MUST(watch>=0);
        struct pollfd events[]={{command[0],POLLIN,0},{watch,POLLIN,0}};
        int n=poll(events,2,30000);
        if(n<=0||events[1].revents)_exit(3);
        char cmd;
        if(read(command[0],&cmd,1)!=1)_exit(2);
        _exit(cmd=='S'?0:1);
    }
    close(input[0]);close(command[0]);close(ready[1]);
    struct pollfd fd={.fd=ready[0],.events=POLLIN};
    char buf[128]={0};
    int ok=poll(&fd,1,15000)==1&&read(ready[0],buf,sizeof(buf)-1)>0&&!strcmp(buf,"DEBIAN_READY\n");
    if(op==BAD_EXEC){
        int st=reap(guard);
        close(input[1]);close(command[1]);close(ready[0]);
        empty();
        MUST(!ok&&!strcmp(buf,"ENOENT\n")&&WIFEXITED(st)&&WEXITSTATUS(st)==3);
        puts("SESSION_PASS bad_exec populated=0");
        return;
    }
    if(!ok)printf("startup failure %.96s\\n",buf);
    if(ok){
        usleep(300000);
        ok=matches(CG "/pids.current","3\n",1)&&contains(CG "/cgroup.events","populated 1\n");
    }
    if(ok){
        // Tighten the live limit to current membership and request a fourth task.
        limit(CG "/pids.max","3\n");
        ok=write(input[1],"go\n",3)==3;
        for(int i=0;ok&&i<200&&contains(CG "/pids.events","max 0\n");i++)usleep(10000);
        ok=ok&&!contains(CG "/pids.events","max 0\n")&&contains(CG "/cgroup.events","populated 1\n");
    }
    close(input[1]);
    if(ok&&op==STOP)ok=write(command[1],"S",1)==1;
    if(ok&&op==CRASH)ok=kill(guard,SIGKILL)==0;
    close(command[1]);close(ready[0]);
    if(!ok)kill(guard,SIGKILL);
    int status=reap(guard);
    empty();
    MUST(ok&&status>=0);
    MUST(op==CRASH?(WIFSIGNALED(status)&&WTERMSIG(status)==SIGKILL):(WIFEXITED(status)&&WEXITSTATUS(status)==(op==LOST_CONTROL?2:0)));
    printf("SESSION_PASS %s debian uid=41001 initial_members=3 pids=8->3 fork_denied=1 memory=96MiB swap=0 cpu=50%% tmp=4MiB populated=0\n",op==CRASH?"controller_crash":op==LOST_CONTROL?"lost_control":"stop");
}
int main(void){
    if(getpid()!=1||getuid()!=0||access("/ms-ram-bench",F_OK))return 77;
    signal(SIGPIPE,SIG_IGN);
    setvbuf(stdout,NULL,_IONBF,0);
    MUST(!mkdir("/proc",0755)&&!mount("proc","/proc","proc",0,NULL));
    MUST(!mkdir("/cg",0755)&&!mount("none","/cg","cgroup2",0,NULL));
    MUST(contains("/cg/cgroup.controllers","memory")&&contains("/cg/cgroup.controllers","pids")&&contains("/cg/cgroup.controllers","cpu"));
    put("/cg/cgroup.subtree_control","+cpu +memory +pids");
    static char *bench_args[]={"/bin/dash","-ec",
      "test $(id -u) = 41001 && test $(id -g) = 41001 || exit 2\n"
      "test ! -e /data && test ! -e /proc/self && test ! -e /proc/1 && test ! -e /dev/block || exit 3\n"
      "test ! -e /tmp/old || exit 4\n"
      "echo 42 >/tmp/old\n"
      "if (echo x >/etc/ms) 2>/tmp/errors; then exit 5; fi\n"
      ". /etc/os-release; test \"$ID\" = debian; test $(cat /tmp/old) = 42\n"
      "/bin/dash -ec 'read go; sleep 120; exit 9' | /bin/dash -ec 'echo DEBIAN_READY; exec sleep 120'",NULL};
    char *bad_args[]={"/missing-session-program",NULL};
    session(STOP,bench_args);
    session(CRASH,bench_args);
    session(LOST_CONTROL,bench_args);
    session(BAD_EXEC,bad_args);
    session(STOP,bench_args);
    puts("SESSION_BENCH_PASS");
    for(;;)pause();
}
