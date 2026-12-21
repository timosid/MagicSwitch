// Standalone AOSP userdebug AVD test. Never linked into an APK.
// Only fixed, synthetic descendants. No input PIDs, commands, mounts or root.
#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <pty.h>
#include <sched.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/system_properties.h>
#include <sys/wait.h>
#include <unistd.h>
#include "../native/profile.h"

#define REQUIRE(x) do { if(!(x)){dprintf(2,"FAIL line=%d errno=%d\n",__LINE__,errno);_exit(1);} } while(0)
enum scenario { STOP, CRASH, LEADER_EXIT, GUARD_CRASH, LEADER_STOPPED };
static void pair(int p[2]){REQUIRE(pipe2(p,O_CLOEXEC)==0);}
static pid_t spawn(void){pid_t p=fork();REQUIRE(p>=0);return p;}
static int pin(pid_t child){
    REQUIRE(child>1);
    int fd=(int)syscall(__NR_pidfd_open,child,0);
    REQUIRE(fd>=0);
    return fd;
}
static void send_byte(int fd){REQUIRE(write(fd,"!",1)==1);}
static void receive_byte(int fd){char c;REQUIRE(read(fd,&c,1)==1&&c=='!');}
static void wait_eof(int fd){char c;REQUIRE(read(fd,&c,1)==0);}
static int status_of(pid_t child){
    int s;
    REQUIRE(waitpid(child,&s,0)==child);
    return s;
}
static void expect_ok(pid_t child){
    int s=status_of(child);
    REQUIRE(WIFEXITED(s)&&WEXITSTATUS(s)==0);
}
static void expect_killed(pid_t child){
    int s=status_of(child);
    REQUIRE(WIFSIGNALED(s)&&WTERMSIG(s)==SIGKILL);
}
static size_t fd_count(void){
    DIR *d=opendir("/proc/self/fd");
    REQUIRE(d!=NULL);
    size_t count=0;
    errno=0;
    while(readdir(d))count++;
    REQUIRE(!errno&&closedir(d)==0);
    return count;
}
static void readable(int fd){
    struct pollfd p={.fd=fd,.events=POLLIN};
    REQUIRE(poll(&p,1,7000)==1&&(p.revents&POLLIN));
}
static void expect_alive(int fd){
    struct pollfd p={.fd=fd,.events=POLLIN};
    REQUIRE(poll(&p,1,0)==0);
    REQUIRE(syscall(__NR_pidfd_send_signal,fd,0,NULL,0)==0);
}
static void no_children(void){
    int s;
    REQUIRE(waitpid(-1,&s,WNOHANG)==-1&&errno==ECHILD);
}
static void workload(int ready,int stop,int leader_stop){
    REQUIRE(setsid()==getpid());
    REQUIRE(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)==0);
    REQUIRE(restrict_calls()==0);
    // Exactly three processes across three generations. No signal to the host.
    int depth=0;
    if(spawn()==0){
        depth=1;
        if(spawn()==0)depth=2;
    }
    // The filter must prevent any descendant from forming a new group or session.
    REQUIRE(setsid()==-1&&errno==ENOSYS);
    REQUIRE(setpgid(0,0)==-1&&errno==ENOSYS);
    send_byte(ready);
    close(ready);
    // Every waiter is released even on a failed assertion in the supervisor.
    wait_eof(depth==0?leader_stop:stop);
    _exit(depth==0?23:24);
}
enum leader_state { ACTIVE, EXITED_NORMALLY, PARENT_DIED };
static void cleanup_group(pid_t leader,int anchor,enum leader_state state){
    // waitid checks our parent-child relationship. Leave the leader unreaped
    // until the only group signal. There is no PID scan and no external PID.
    siginfo_t info={0};
    REQUIRE(leader>1&&getpgrp()!=leader);
    REQUIRE(waitid(P_PID,leader,&info,WEXITED|WNOHANG|WNOWAIT)==0);
    REQUIRE(state==ACTIVE?info.si_pid==0:info.si_pid==leader);
    if(state==ACTIVE){
        expect_alive(anchor);
        REQUIRE(getsid(leader)==leader&&getpgid(leader)==leader);
    }
    REQUIRE(kill(-leader,SIGKILL)==0);
    readable(anchor);
    int s=status_of(leader);
    if(state==EXITED_NORMALLY)REQUIRE(WIFEXITED(s)&&WEXITSTATUS(s)==23);
    else REQUIRE(WIFSIGNALED(s)&&WTERMSIG(s)==SIGKILL);
    close(anchor);
    for(int i=0;i<2;i++){
        REQUIRE(waitpid(-1,&s,0)>1);
        REQUIRE(WIFSIGNALED(s)&&WTERMSIG(s)==SIGKILL);
    }
}
static void supervise(enum scenario mode,int life,int notify,int hold){
    alarm(20);
    REQUIRE(prctl(PR_SET_CHILD_SUBREAPER,1,0,0,0)==0);
    int ready[2],stop[2],leader_stop[2];
    pair(ready);pair(stop);pair(leader_stop);
    pid_t owner=getpid();
    pid_t leader=spawn();
    if(!leader){
        close(ready[0]);close(stop[1]);close(leader_stop[1]);close(life);close(notify);
        // A stopped process cannot react to EOF if an assertion fails.
        if(mode==LEADER_STOPPED)
            REQUIRE(prctl(PR_SET_PDEATHSIG,SIGKILL,0,0,0)==0&&getppid()==owner);
        if(mode==GUARD_CRASH)workload(ready[1],hold,hold);
        else workload(ready[1],stop[0],leader_stop[0]);
        _exit(2);
    }
    close(ready[1]);close(stop[0]);close(leader_stop[0]);
    int anchor=pin(leader);
    for(int i=0;i<3;i++)receive_byte(ready[0]);
    close(ready[0]);
    expect_alive(anchor);
    REQUIRE(getsid(leader)==leader&&getpgid(leader)==leader&&getpgrp()!=leader);
    if(mode==LEADER_EXIT){
        close(leader_stop[1]);
        readable(anchor);
    }else if(mode==LEADER_STOPPED){
        // A stopped process cannot participate in cooperative shutdown.
        // Signal only our direct, pinned child. Never send SIGSTOP to a group.
        REQUIRE(syscall(__NR_pidfd_send_signal,anchor,SIGSTOP,NULL,0)==0);
        siginfo_t info={0};
        REQUIRE(waitid(P_PID,leader,&info,WSTOPPED)==0);
        REQUIRE(info.si_pid==leader&&info.si_code==CLD_STOPPED&&info.si_status==SIGSTOP);
    }
    REQUIRE(write(notify,&leader,sizeof(leader))==(ssize_t)sizeof(leader));
    close(notify);
    wait_eof(life);
    if(mode==GUARD_CRASH){raise(SIGKILL);_exit(2);}
    cleanup_group(leader,anchor,mode==LEADER_EXIT?EXITED_NORMALLY:ACTIVE);
    no_children();
    _exit(0);
}
static void run(enum scenario mode){
    int keep[2],life[2],start[2],notify[2];
    pair(keep);
    pid_t sentinel=spawn();
    if(!sentinel){alarm(25);close(keep[1]);wait_eof(keep[0]);_exit(0);}
    close(keep[0]);
    int check=pin(sentinel);
    pair(life);pair(start);
    pid_t controller=spawn();
    if(!controller){
        alarm(20);
        close(keep[1]);close(life[0]);close(start[1]);
        receive_byte(start[0]);
        if(mode==CRASH){raise(SIGKILL);_exit(2);}
        close(life[1]);_exit(0);
    }
    close(life[1]);close(start[0]);
    // Only the outer harness owns hold[1]. The GUARD_CRASH tree cannot
    // pass by exiting cooperatively when the primary guard disappears.
    int hold[2];pair(hold);pair(notify);
    pid_t guard=spawn();
    if(!guard){
        close(start[1]);close(keep[1]);close(notify[0]);
        close(hold[1]);
        supervise(mode,life[0],notify[1],hold[0]);
        _exit(2);
    }
    close(hold[0]);close(life[0]);close(notify[1]);
    pid_t leader=0;
    REQUIRE(read(notify[0],&leader,sizeof(leader))==(ssize_t)sizeof(leader));
    close(notify[0]);
    int backup=mode==GUARD_CRASH?pin(leader):-1;
    send_byte(start[1]);close(start[1]);
    int s=status_of(controller);
    if(mode==CRASH)REQUIRE(WIFSIGNALED(s)&&WTERMSIG(s)==SIGKILL);
    else REQUIRE(WIFEXITED(s)&&WEXITSTATUS(s)==0);
    if(mode==GUARD_CRASH){
        s=status_of(guard);
        REQUIRE(WIFSIGNALED(s)&&WTERMSIG(s)==SIGKILL);
        cleanup_group(leader,backup,ACTIVE);
    }else expect_ok(guard);
    close(hold[1]);
    expect_alive(check);
    close(check);close(keep[1]);expect_ok(sentinel);
    no_children();
    const char *names[]={"stop","controller_crash","leader_exit","guard_crash","leader_stopped"};
    printf("TREE_PASS %s reaped=3 sentinel=alive\n",names[mode]);
}
// No setsid handshake yet: cancelling a group could hit the supervisor itself.
// The only signal is sent to the pidfd of our own still-waitable child.
static void before_ready(int timeout){
    int lifetime[2],ack[2],block[2];
    pair(lifetime);pair(ack);pair(block);
    pid_t child=spawn();
    if(!child){
        alarm(10);
        close(lifetime[0]);close(lifetime[1]);close(ack[0]);close(block[1]);
        send_byte(ack[1]);wait_eof(block[0]);_exit(3);
    }
    close(ack[1]);close(block[0]);
    int anchor=pin(child);
    receive_byte(ack[0]);close(ack[0]);
    REQUIRE(getpgid(child)==getpgrp());
    if(!timeout)close(lifetime[1]);
    struct pollfd pf[]={{lifetime[0],POLLIN,0},{anchor,POLLIN,0}};
    int n=poll(pf,2,timeout?200:3000);
    REQUIRE(timeout?n==0:n==1&&(pf[0].revents&POLLHUP));
    if(timeout)close(lifetime[1]);
    close(lifetime[0]);
    expect_alive(anchor);
    REQUIRE(syscall(__NR_pidfd_send_signal,anchor,SIGKILL,NULL,0)==0);
    readable(anchor);expect_killed(child);
    close(anchor);close(block[1]);no_children();
    printf("START_CANCEL %s isolated_child=1 group_signal=0\n",timeout?"timeout":"eof");
}
// Model a control pipe accidentally held open in an unrelated code path.
// Observe the controller's death independently and verify the EOF comes later.
static void leaked_writer(void){
    int lifetime[2],gate[2];pair(lifetime);pair(gate);
    pid_t controller=spawn();
    if(!controller){
        alarm(10);close(lifetime[0]);close(gate[1]);
        receive_byte(gate[0]);_exit(0);
    }
    close(gate[0]);
    int observer=pin(controller);
    int leak=fcntl(lifetime[1],F_DUPFD_CLOEXEC,16);
    REQUIRE(leak>=16);
    close(lifetime[1]);
    send_byte(gate[1]);close(gate[1]);
    readable(observer);
    struct pollfd pf[]={{lifetime[0],POLLIN,0},{observer,POLLIN,0}};
    REQUIRE(poll(pf,2,0)==1&&pf[0].revents==0&&(pf[1].revents&POLLIN));
    close(leak);wait_eof(lifetime[0]);close(lifetime[0]);
    expect_ok(controller);close(observer);no_children();
    puts("WRITER_LEAK pidfd_exit=1 eof_before_close=0 eof_after_close=1");
}

// A fixed set of trusted, single-threaded workers can opt into a tighter
// contract than an interactive shell. This additional filter is AVD-only.
static void freeze_workers(void){
    struct sock_filter no_spawn[]={
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,arch)),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,ARCH,1,0),
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_KILL_PROCESS),
        BPF_STMT(BPF_LD|BPF_W|BPF_ABS,offsetof(struct seccomp_data,nr)),
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_clone,0,1),DENY(EPERM),
#ifdef __NR_clone3
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_clone3,0,1),DENY(EPERM),
#endif
#ifdef __NR_fork
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_fork,0,1),DENY(EPERM),
#endif
#ifdef __NR_vfork
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_vfork,0,1),DENY(EPERM),
#endif
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_execve,0,1),DENY(EPERM),
#ifdef __NR_execveat
        BPF_JUMP(BPF_JMP|BPF_JEQ|BPF_K,__NR_execveat,0,1),DENY(EPERM),
#endif
        BPF_STMT(BPF_RET|BPF_K,SECCOMP_RET_ALLOW)
    };
    struct sock_fprog prog={(unsigned short)(sizeof(no_spawn)/sizeof(no_spawn[0])),no_spawn};
    REQUIRE(prctl(PR_SET_SECCOMP,SECCOMP_MODE_FILTER,&prog,0,0)==0);
    REQUIRE(restrict_calls()==0);
    pid_t p=fork();
    if(p==0)_exit(3);
    REQUIRE(p==-1&&errno==EPERM);
    REQUIRE(prctl(PR_SET_PDEATHSIG,0,0,0,0)==-1&&errno==ENOSYS);
}
// Two simulated supervisors die. The harness stays outside their subtree as
// a final safety net. Do not equate this cleanup with automatic containment.
static void double_loss(int fixed){
    int gate[2],hold[2],birth[2];
    pair(gate);pair(hold);pair(birth);
    pid_t backup=spawn();
    if(!backup){
        alarm(15);
        close(gate[1]);close(hold[1]);close(birth[0]);
        REQUIRE(prctl(PR_SET_CHILD_SUBREAPER,1,0,0,0)==0);
        pid_t guard=spawn();
        if(!guard){
            alarm(10);
            pid_t owner=getpid();
            if(!spawn()){
                close(gate[0]);
                REQUIRE(setsid()==getpid());
                REQUIRE(prctl(PR_SET_PDEATHSIG,SIGKILL,0,0,0)==0&&getppid()==owner);
                REQUIRE(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)==0);
                if(!fixed)REQUIRE(restrict_calls()==0);
                // Death signal belongs to the task that set it. fork children
                // do not inherit it. The fixed variant explicitly arms each.
                pid_t parent=getpid();
                for(int i=0;i<2;i++)if(spawn()==0){
                    if(fixed)REQUIRE(prctl(PR_SET_PDEATHSIG,SIGKILL,0,0,0)==0&&getppid()==parent);
                    break;
                }
                if(fixed)freeze_workers();
                pid_t self=getpid();
                REQUIRE(write(birth[1],&self,sizeof(self))==sizeof(self));
                close(birth[1]);wait_eof(hold[0]);_exit(3);
            }
            close(birth[1]);close(hold[0]);
            receive_byte(gate[0]);raise(SIGKILL);_exit(2);
        }
        close(birth[1]);close(hold[0]);close(gate[0]);
        expect_killed(guard);raise(SIGKILL);_exit(2);
    }
    close(gate[0]);close(hold[0]);close(birth[1]);
    pid_t ids[3],leader=0;
    int fds[3];
    for(int i=0;i<3;i++){
        REQUIRE(read(birth[0],&ids[i],sizeof(pid_t))==sizeof(pid_t));
        fds[i]=pin(ids[i]);
        if(getsid(ids[i])==ids[i]){REQUIRE(leader==0);leader=ids[i];}
    }
    wait_eof(birth[0]);close(birth[0]);
    REQUIRE(leader>1&&ids[0]!=ids[1]&&ids[1]!=ids[2]&&ids[0]!=ids[2]);
    int anchor=-1;
    for(int i=0;i<3;i++){
        REQUIRE(getsid(ids[i])==leader&&getpgid(ids[i])==leader);
        expect_alive(fds[i]);
        if(ids[i]==leader)anchor=fds[i];
    }
    REQUIRE(anchor>=0);
    send_byte(gate[1]);close(gate[1]);expect_killed(backup);
    readable(anchor);
    if(fixed){
        // All pidfds must be readable before we close the pipe. No group
        // signal or cooperative EOF is allowed to make this case pass.
        for(int i=0;i<3;i++){readable(fds[i]);close(fds[i]);}
        for(int i=0;i<3;i++)expect_killed(ids[i]);
        close(hold[1]);no_children();
        puts("FIXED_WORKERS double_loss survivors=0 fork_denied=3 harness_reaped=3");
        return;
    }
    for(int i=0;i<3;i++)if(ids[i]!=leader){
        expect_alive(fds[i]);
        REQUIRE(getpgid(ids[i])==leader);
        close(fds[i]);
    }
    cleanup_group(leader,anchor,PARENT_DIED);
    close(hold[1]);no_children();
    puts("LIMIT_CONFIRMED double_loss leader_exit=1 survivors=2 harness_reaped=3");
}
static int prop(const char *key,const char *expected){
    char text[PROP_VALUE_MAX]={0};
    return __system_property_get(key,text)>0&&!strcmp(text,expected);
}
#if defined(__aarch64__)
#define EXPECTED_ABI "arm64-v8a"
#elif defined(__x86_64__)
#define EXPECTED_ABI "x86_64"
#else
#error "Only native 64-bit AOSP ARM or x86 AVDs are supported"
#endif
int main(int argc,char **argv){
    (void)argv;
    if(argc!=1||getuid()!=2000||geteuid()!=2000||!prop("ro.kernel.qemu","1")||
       !prop("ro.build.type","userdebug")||!prop("ro.build.version.sdk","35")||
       !prop("ro.product.cpu.abi",EXPECTED_ABI))return 77;
    setvbuf(stdout,NULL,_IONBF,0);
    alarm(60);
    REQUIRE(signal(SIGCHLD,SIG_DFL)!=SIG_ERR);
    REQUIRE(prctl(PR_SET_CHILD_SUBREAPER,1,0,0,0)==0);
    size_t baseline=fd_count();
    run(STOP);run(CRASH);run(LEADER_EXIT);run(GUARD_CRASH);run(LEADER_STOPPED);
    before_ready(0);before_ready(1);leaked_writer();double_loss(0);double_loss(1);
    REQUIRE(fd_count()==baseline);
    puts("HARNESS_CLEAN children=0 fd_delta=0");
    return 0;
}
