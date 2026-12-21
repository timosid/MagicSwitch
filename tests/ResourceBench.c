// Only run on a disposable Android 15 userdebug AVD. No root, guest, disk
// writes, process enumeration, stress load or changes to host-wide settings.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <linux/memfd.h>
#include <signal.h>
#include <stdio.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/wait.h>
#include <unistd.h>

#if defined(__aarch64__)
#define EXPECTED_ABI "arm64-v8a"
#elif defined(__x86_64__)
#define EXPECTED_ABI "x86_64"
#else
#error "A native 64-bit AVD is required"
#endif

#define REQUIRE(x) do{if(!(x))_exit(__LINE__);}while(0)
static int prop(const char *key,const char *expected){
    char text[PROP_VALUE_MAX]={0};
    return __system_property_get(key,text)>0&&!strcmp(text,expected);
}
static void check_exit(pid_t child){
    int status=0;
    REQUIRE(child>1&&waitpid(child,&status,0)==child);
    if(!WIFEXITED(status)||WEXITSTATUS(status)){
        fprintf(stderr,"RESOURCE_FAIL exit=%d signal=%d\n",
                WIFEXITED(status)?WEXITSTATUS(status):-1,
                WIFSIGNALED(status)?WTERMSIG(status):0);
        _exit(1);
    }
}
static void lower(int type,rlim_t maximum){
    struct rlimit limit={maximum,maximum},readback;
    REQUIRE(setrlimit(type,&limit)==0);
    REQUIRE(getrlimit(type,&readback)==0);
    REQUIRE(readback.rlim_cur==maximum&&readback.rlim_max==maximum);
}
static void file_limit(void){
    REQUIRE(signal(SIGXFSZ,SIG_IGN)!=SIG_ERR);
    lower(RLIMIT_FSIZE,8);
    // Two in-memory files can *each* reach 8 bytes. The cap cannot be used
    // as a quota over an entire persistent directory.
    for(int i=0;i<2;i++){
        int fd=(int)syscall(__NR_memfd_create,"ms-test",MFD_CLOEXEC);
        REQUIRE(fd>=0);
        REQUIRE(write(fd,"12345678",8)==8);
        REQUIRE(write(fd,"x",1)==-1&&errno==EFBIG);
        struct stat st;
        REQUIRE(fstat(fd,&st)==0&&st.st_size==8);
        REQUIRE(close(fd)==0);
    }
}
static void descriptor_limit(void){
    int channel[2];
    REQUIRE(pipe2(channel,O_CLOEXEC)==0);
    lower(RLIMIT_NOFILE,3);
    REQUIRE(dup(channel[1])==-1&&errno==EMFILE);
    // Pre-existing descriptors still work even when their number is over
    // the new limit. They must be closed before passing control to a worker.
    char b=0;
    REQUIRE(write(channel[1],"!",1)==1&&read(channel[0],&b,1)==1&&b=='!');
    REQUIRE(close(channel[0])==0&&close(channel[1])==0);
}
static void process_limit(void){
    lower(RLIMIT_NPROC,0);
    pid_t pid=fork();
    if(pid==0)_exit(0);
    if(pid>0)check_exit(pid);
    REQUIRE(pid==-1&&errno==EAGAIN);
}
static void mapping_limit(void){
    long page=sysconf(_SC_PAGESIZE);
    REQUIRE(page>0&&page<=65536);
    lower(RLIMIT_AS,(rlim_t)page);
    // Only try one inaccessible page. No bulk allocation and no writes.
    void *p=mmap(NULL,(size_t)page,PROT_NONE,MAP_PRIVATE|MAP_ANONYMOUS,-1,0);
    REQUIRE(p==MAP_FAILED&&errno==ENOMEM);
}
static void run(int type,void (*work)(void),const char *label){
    struct rlimit before,after;
    REQUIRE(getrlimit(type,&before)==0);
    pid_t child=fork();
    REQUIRE(child>=0);
    if(!child){
        alarm(5);
        REQUIRE(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0)==0);
        lower(RLIMIT_CORE,0);
        work();
        _exit(0);
    }
    check_exit(child);
    REQUIRE(getrlimit(type,&after)==0);
    REQUIRE(before.rlim_cur==after.rlim_cur&&before.rlim_max==after.rlim_max);
    puts(label);
}
int main(int argc,char **argv){
    (void)argv;
    if(argc!=1||getuid()!=2000||geteuid()!=2000||!prop("ro.kernel.qemu","1")||
       !prop("ro.build.type","userdebug")||!prop("ro.build.version.sdk","35")||
       !prop("ro.product.cpu.abi",EXPECTED_ABI))return 77;
    setvbuf(stdout,NULL,_IONBF,0);
    alarm(30);
    REQUIRE(signal(SIGCHLD,SIG_DFL)!=SIG_ERR);
    run(RLIMIT_FSIZE,file_limit,"FSIZE EFBIG per_file=8 files=2 directory_quota=NO");
    run(RLIMIT_NOFILE,descriptor_limit,"NOFILE EMFILE existing_pipe=usable");
    run(RLIMIT_NPROC,process_limit,"NPROC EAGAIN fork_denied=1");
    run(RLIMIT_AS,mapping_limit,"AS ENOMEM one_page_denied=1");
    // No parent limits should have changed. Verify with a new sibling.
    pid_t child=fork();
    if(child==0)_exit(0);
    check_exit(child);
    int s;
    REQUIRE(waitpid(-1,&s,WNOHANG)==-1&&errno==ECHILD);
    puts("RESOURCES_CLEAN parent_limits=unchanged sibling=ok children=0");
    return 0;
}
