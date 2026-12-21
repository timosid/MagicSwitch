// RAM-only system test appliance. Never run as an Android root helper.
#define _GNU_SOURCE
#include <errno.h>
#include <time.h>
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
static int empty(void){
    int collected=0;
    // A trusted bootstrap may still be joining after its manager dies.
    for(int i=0;i<500;i++){
        put(CG "/cgroup.kill","1");
        int s;
        pid_t p;
        do{p=waitpid(-1,&s,WNOHANG);if(p>0)collected++;}while(p>0);
        if(p<0&&errno==ECHILD&&contains(CG "/cgroup.events","populated 0\n")){
            MUST(rmdir(CG)==0);
            return collected;
        }
        usleep(10000);
    }
    MUST(0);
}
static void sandbox(int ready,int input,char *const args[],int uid_limit){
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
    if(uid_limit){
        // Exclusive guest UID in this RAM-only VM. Never apply to an Android app UID.
        struct rlimit tasks={3,3};
        MUST(setrlimit(RLIMIT_NPROC,&tasks)==0);
        MUST(getrlimit(RLIMIT_NPROC,&tasks)==0&&tasks.rlim_cur==3&&tasks.rlim_max==3);
    }
    MUST(!restrict_calls());
    if(uid_limit){
        int barrier[2];
        MUST(pipe2(barrier,O_CLOEXEC)==0);
        for(int i=0;i<2;i++){
            pid_t child=fork();
            MUST(child>=0);
            if(!child){
                close(barrier[1]);
                char c;
                _exit(read(barrier[0],&c,1)==0?0:1);
            }
        }
        MUST(fork()==-1&&errno==EAGAIN);
        close(barrier[0]);close(barrier[1]);
        for(int i=0;i<2;i++){
            int status;
            MUST(waitpid(-1,&status,0)>0&&status==0);
        }
    }
    char *env[]={"PATH=/usr/bin:/bin","HOME=/tmp","LANG=C",NULL};
    execve(args[0],args,env);
    if(errno==ENOENT)write(2,"ENOENT\n",7);
    _exit(126);
}
static long long metric(const char *file,const char *key){
    FILE *f=fopen(file,"r");
    MUST(f);
    char name[64];
    long long value;
    while(fscanf(f,"%63s %lld",name,&value)==2){
        if(!strcmp(name,key)){
            fclose(f);
            return value;
        }
    }
    fclose(f);
    MUST(0);
    return -1;
}
static long long micros(void){
    struct timespec ts;
    MUST(clock_gettime(CLOCK_MONOTONIC,&ts)==0);
    return ts.tv_sec*1000000LL+ts.tv_nsec/1000;
}
enum operation { UID_LIMIT, CPU_LOAD, RAM_LOAD, ROOT_LOST, STOP, CRASH, LOST_CONTROL, MANAGER_CRASH, EARLY_CRASH, BAD_EXEC };
static void session(enum operation op,char *const args[]){
    MUST(mkdir(CG,0700)==0);
    int by_uid=op==UID_LIMIT||op==CPU_LOAD||op==RAM_LOAD||op==ROOT_LOST;
    if(by_uid)MUST(access(CG "/pids.max",F_OK)<0&&errno==ENOENT);
    else limit(CG "/pids.max","8\n");
    limit(CG "/memory.max","100663296\n");
    limit(CG "/memory.swap.max","0\n");
    limit(CG "/cpu.max","50000 100000\n");
    limit(CG "/memory.oom.group","1\n");
    put(CG "/cgroup.kill","1"); // require support before fork
    int ready[2],input[2],command[2];
    MUST(!pipe2(command,O_CLOEXEC));
    MUST(!pipe2(ready,O_CLOEXEC)&&!pipe2(input,O_CLOEXEC));
    // No guest code may run without a permit from a live manager.
    int gate[2];
    MUST(!pipe2(gate,O_CLOEXEC));
    pid_t guard=fork();
    MUST(guard>=0);
    if(!guard){
        close(gate[1]);
        pid_t leader=fork();
        MUST(leader>=0);
        if(!leader){
            char permit;
            if(write(ready[1],"B",1)!=1||read(gate[0],&permit,1)!=1||permit!='G')_exit(123);
            sandbox(ready[1],input[0],args,by_uid);
        }
        close(gate[0]);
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
    close(gate[0]);
    char stage;
    MUST(poll(&fd,1,5000)==1&&read(ready[0],&stage,1)==1&&stage=='B');
    if(op==EARLY_CRASH){
        MUST(matches(CG "/pids.current","0\n",1));
        raise(SIGKILL);
        _exit(124);
    }
    MUST(write(gate[1],"G",1)==1);
    close(gate[1]);
    char buf[128]={0};
    int ok=poll(&fd,1,15000)==1&&read(ready[0],buf,sizeof(buf)-1)>0&&!strcmp(buf,"DEBIAN_READY\n");
    if(ok&&op==UID_LIMIT){
        MUST(contains(CG "/cgroup.events","populated 1\n"));
        MUST(write(command[1],"S",1)==1);
        int st=reap(guard);
        close(input[1]);close(command[1]);close(ready[0]);
        int n=empty();
        MUST(st==0&&n>=1);
        puts("SESSION_PASS uid_limit cg_pids=absent nproc=3 fourth=EAGAIN populated=0");
        return;
    }
    if(ok&&op==CPU_LOAD){
        long long start=micros(),used=metric(CG "/cpu.stat","usage_usec");
        long long count=metric(CG "/cpu.stat","nr_throttled");
        usleep(3000000);
        used=metric(CG "/cpu.stat","usage_usec")-used;
        long long wall=micros()-start;
        count=metric(CG "/cpu.stat","nr_throttled")-count;
        MUST(write(command[1],"S",1)==1);
        int st=reap(guard);
        close(input[1]);close(command[1]);close(ready[0]);
        int n=empty();
        printf("CPU wall_us=%lld usage_us=%lld throttled_periods=%lld\n",wall,used,count);
        MUST(st==0&&n>=1&&count>0&&used*10>=wall*4&&used*10<=wall*6);
        puts("SESSION_PASS cpu_load populated=0");
        return;
    }
    if(ok&&op==RAM_LOAD){
        for(int i=0;i<1200&&!metric(CG "/memory.events","oom_kill");i++)usleep(10000);
        int st=reap(guard);
        long long kills=metric(CG "/memory.events","oom_kill");
        long long hits=metric(CG "/memory.events","max");
        long long group=metric(CG "/memory.events","oom_group_kill");
        close(input[1]);close(command[1]);close(ready[0]);
        int drained=contains(CG "/cgroup.events","populated 0\n");
        empty();
        printf("RAM max_events=%lld oom_kill=%lld oom_group_kill=%lld\n",hits,kills,group);
        MUST(WIFEXITED(st)&&WEXITSTATUS(st)==3&&kills>0&&hits>0&&group>0&&drained);
        puts("SESSION_PASS ram_load populated=0");
        return;
    }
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
        ok=(by_uid||matches(CG "/pids.current","3\n",1))&&contains(CG "/cgroup.events","populated 1\n");
    }
    if(ok&&op==ROOT_LOST){
        // Failure injection affects the manager alone, never the outer watchdog.
        MUST(setgroups(0,NULL)==0&&setresgid(41002,41002,41002)==0);
        MUST(setresuid(41002,41002,41002)==0&&geteuid()!=0);
        int fd=open(CG "/cgroup.kill",O_WRONLY|O_CLOEXEC);
        MUST(fd<0&&errno==EACCES);
        _exit(77);
    }
    if(ok&&op==MANAGER_CRASH){
        // Inject failure while the whole pipeline is alive, before stop or cleanup.
        raise(SIGKILL);
        _exit(124);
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
    MUST(empty()>0);
    MUST(ok&&status>=0);
    MUST(op==CRASH?(WIFSIGNALED(status)&&WTERMSIG(status)==SIGKILL):(WIFEXITED(status)&&WEXITSTATUS(status)==(op==LOST_CONTROL?2:0)));
    printf("SESSION_PASS %s debian uid=41001 initial_members=3 pids=8->3 fork_denied=1 memory=96MiB swap=0 cpu=50%% tmp=4MiB populated=0\n",op==CRASH?"controller_crash":op==LOST_CONTROL?"lost_control":"stop");
}
static void subreaper(void){
    int enabled=0;
    MUST(getpid()!=1);
    MUST(prctl(PR_SET_CHILD_SUBREAPER,1,0,0,0)==0);
    MUST(prctl(PR_GET_CHILD_SUBREAPER,&enabled,0,0,0)==0&&enabled==1);
}

// The outer watchdog owns no command-pipe endpoints. Its lifetime and
// cgroup access must be independent of the per-session manager.
static void supervise(enum operation op,char *const args[]){
    pid_t manager=fork();
    MUST(manager>=0);
    if(!manager){
        subreaper();
        session(op,args);
        _exit(0);
    }
    int status;
    struct pollfd death={.fd=syscall(__NR_pidfd_open,manager,0),.events=POLLIN};
    MUST(death.fd>=0);
    int completed=poll(&death,1,35000);
    if(completed!=1)MUST(kill(manager,SIGKILL)==0);
    close(death.fd);
    MUST(waitpid(manager,&status,0)==manager);
    int crashed=WIFSIGNALED(status)&&WTERMSIG(status)==SIGKILL;
    int recovered=0;
    if(access(CG,F_OK)==0){
        recovered=empty();
    }else{
        MUST(errno==ENOENT);
    }
    int unused;
    MUST(waitpid(-1,&unused,WNOHANG)==-1&&errno==ECHILD);
    MUST(completed==1);
    if(op==ROOT_LOST){
        MUST(WIFEXITED(status)&&WEXITSTATUS(status)==77&&recovered>=2);
        puts("SESSION_PASS manager_root_lost populated=0");
        return;
    }
    if(op==EARLY_CRASH){
        MUST(crashed&&recovered==2);
        puts("SESSION_PASS early_crash adopted=2 populated=0");
    }else if(op==MANAGER_CRASH){
        // Dash may reap either pipeline child before the group kill completes.
        // The watchdog always inherits at least the controller and leader.
        MUST(crashed&&recovered>=2&&recovered<=4);
        printf("SESSION_PASS manager_crash adopted=%d populated=0\n",recovered);
    }else{
        MUST(WIFEXITED(status)&&WEXITSTATUS(status)==0&&recovered==0);
    }
}
int main(void){
    if(getpid()!=1||getuid()!=0||access("/ms-ram-bench",F_OK))return 77;
    signal(SIGPIPE,SIG_IGN);
    setvbuf(stdout,NULL,_IONBF,0);
    MUST(!mkdir("/proc",0755)&&!mount("proc","/proc","proc",0,NULL));
    MUST(!mkdir("/cg",0755)&&!mount("none","/cg","cgroup2",0,NULL));
    MUST(contains("/cg/cgroup.controllers","memory")&&contains("/cg/cgroup.controllers","cpu"));
    int pids=contains("/cg/cgroup.controllers","pids");
    put("/cg/cgroup.subtree_control",pids?"+cpu +memory +pids":"+cpu +memory");
    puts(pids?"PROFILE pids=available":"PROFILE pids=absent");
    static char *bench_args[]={"/bin/dash","-ec",
      "test $(id -u) = 41001 && test $(id -g) = 41001 || exit 2\n"
      "test ! -e /data && test ! -e /proc/self && test ! -e /proc/1 && test ! -e /dev/block || exit 3\n"
      "test ! -e /tmp/old || exit 4\n"
      "echo 42 >/tmp/old\n"
      "if (echo x >/etc/ms) 2>/tmp/errors; then exit 5; fi\n"
      ". /etc/os-release; test \"$ID\" = debian; test $(cat /tmp/old) = 42\n"
      "/bin/dash -ec 'read go; sleep 120; exit 9' | /bin/dash -ec 'echo DEBIAN_READY; exec sleep 120'",NULL};
    char *bad_args[]={"/missing-session-program",NULL};
    pid_t watchdog=fork();
    MUST(watchdog>=0);
    if(!watchdog){
        subreaper();
        char *cpu[]={"/bin/dash","-ec","echo DEBIAN_READY; while :; do :; done",NULL};
        char *ram[]={"/bin/dash","-ec","echo DEBIAN_READY; x=0123456789; while :; do x=$x$x; done",NULL};
        if(pids){
            supervise(STOP,bench_args);
            supervise(CRASH,bench_args);
            supervise(LOST_CONTROL,bench_args);
            supervise(BAD_EXEC,bad_args);
            supervise(EARLY_CRASH,bench_args);
            supervise(MANAGER_CRASH,bench_args);
            supervise(STOP,bench_args);
            put("/cg/cgroup.subtree_control","-pids");
        }
        supervise(CPU_LOAD,cpu);
        supervise(RAM_LOAD,ram);
        supervise(ROOT_LOST,bench_args);
        supervise(UID_LIMIT,bench_args);
        _exit(0);
    }
    int status;
    MUST(waitpid(watchdog,&status,0)==watchdog);
    MUST(WIFEXITED(status)&&WEXITSTATUS(status)==0);
    MUST(waitpid(-1,&status,WNOHANG)==-1&&errno==ECHILD);
    puts("SESSION_BENCH_PASS");
    for(;;)pause();
}
