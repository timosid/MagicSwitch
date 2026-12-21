// Standalone AOSP userdebug AVD test. Never linked into an APK.
// Only fixed, synthetic descendants. No input PIDs, commands, mounts or root.
#define _GNU_SOURCE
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
enum scenario { STOP, CRASH, LEADER_EXIT, GUARD_CRASH };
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
static void cleanup_group(pid_t leader,int anchor,int exited){
    // waitid checks our parent-child relationship. Leave the leader unreaped
    // until the only group signal. There is no PID scan and no external PID.
    siginfo_t info={0};
    REQUIRE(leader>1&&getpgrp()!=leader);
    REQUIRE(waitid(P_PID,leader,&info,WEXITED|WNOHANG|WNOWAIT)==0);
    REQUIRE(exited?info.si_pid==leader:info.si_pid==0);
    if(!exited){
        expect_alive(anchor);
        REQUIRE(getsid(leader)==leader&&getpgid(leader)==leader);
    }
    REQUIRE(kill(-leader,SIGKILL)==0);
    readable(anchor);
    int s=status_of(leader);
    if(exited)REQUIRE(WIFEXITED(s)&&WEXITSTATUS(s)==23);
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
    pid_t leader=spawn();
    if(!leader){
        close(ready[0]);close(stop[1]);close(leader_stop[1]);close(life);close(notify);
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
    }
    REQUIRE(write(notify,&leader,sizeof(leader))==(ssize_t)sizeof(leader));
    close(notify);
    wait_eof(life);
    if(mode==GUARD_CRASH){raise(SIGKILL);_exit(2);}
    cleanup_group(leader,anchor,mode==LEADER_EXIT);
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
        cleanup_group(leader,backup,0);
    }else expect_ok(guard);
    close(hold[1]);
    expect_alive(check);
    close(check);close(keep[1]);expect_ok(sentinel);
    no_children();
    printf("TREE_PASS %s reaped=3 sentinel=alive\n",
           mode==STOP?"stop":mode==CRASH?"controller_crash":
           mode==LEADER_EXIT?"leader_exit":"guard_crash");
}
static int prop(const char *key,const char *expected){
    char text[PROP_VALUE_MAX]={0};
    return __system_property_get(key,text)>0&&!strcmp(text,expected);
}
int main(int argc,char **argv){
    (void)argv;
    if(argc!=1||getuid()!=2000||geteuid()!=2000||!prop("ro.kernel.qemu","1")||
       !prop("ro.build.type","userdebug")||!prop("ro.build.version.sdk","35")||
       !prop("ro.product.cpu.abi","x86_64"))return 77;
    setvbuf(stdout,NULL,_IONBF,0);
    alarm(60);
    REQUIRE(signal(SIGCHLD,SIG_DFL)!=SIG_ERR);
    REQUIRE(prctl(PR_SET_CHILD_SUBREAPER,1,0,0,0)==0);
    run(STOP);run(CRASH);run(LEADER_EXIT);run(GUARD_CRASH);
    return 0;
}
