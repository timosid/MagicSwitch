#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <linux/capability.h>
#include <pty.h>
#include <sched.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>
#include "profile.h"

// One disposable process. No commands, imported paths, mounts or guest executables.
#define APP "/data/user/0/org.magicswitch.probe"
static void result(const char *key,int err){
    if(err)printf("%s=ERR_%d\n",key,err);
    else printf("%s=PASS\n",key);
}
static int finish(const char *key,int err){
    result(key,err);
    puts("MS_PROBE_END");
    return 0;
}
#define STEP(k,call) do{if((call)<0)return finish(k,errno);}while(0)
static void field(const char *key,const char *path,int selinux){
    char s[128]={0};
    int fd=open(path,O_RDONLY|O_CLOEXEC);
    ssize_t n=fd<0?-1:read(fd,s,sizeof(s)-1);
    if(fd>=0)close(fd);
    s[strcspn(s,"\r\n")]=0;
    if(selinux)printf("%s=%s\n",key,!strcmp(s,"1")?"ENFORCING":!strcmp(s,"0")?"PERMISSIVE":"UNKNOWN");
    else printf("%s=%s\n",key,n>0 && n<127 && *s && strspn(s,"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_:-., ")==strlen(s)?s:"UNKNOWN");
}
static void ns(const char *key,const char *node,int flags){
    struct stat a,b;
    if(stat(node,&a)||unshare(flags)||stat(node,&b)){result(key,errno);return;}
    result(key,a.st_ino!=b.st_ino || a.st_dev!=b.st_dev?0:EIO);
}
static void pid_check(void){
    if(unshare(CLONE_NEWPID)){result("pid",errno);return;}
    // Only the probe child enters the new namespace. It executes no other code.
    pid_t p=fork();
    if(p==0)_exit(getpid()==1?0:1);
    int status;
    if(p<0||waitpid(p,&status,0)<0){result("pid",errno);return;}
    result("pid",WIFEXITED(status)&&WEXITSTATUS(status)==0?0:EIO);
}
static int empty_dir(int fd){
    DIR *d=fdopendir(fd);
    if(!d)return -1;
    errno=0;
    struct dirent *e;
    while((e=readdir(d))){
        if(strcmp(e->d_name,".")&&strcmp(e->d_name,"..")){
            closedir(d);errno=ENOTEMPTY;return -1;
        }
    }
    int err=errno;
    if(closedir(d))return -1;
    errno=err;
    return err?-1:0;
}
int main(int argc,char **argv){
    (void)argv;
    if(argc!=1||getuid()!=0||geteuid()!=0)return 77;
    alarm(12);
    setvbuf(stdout,NULL,_IONBF,0);
    puts("MS_PROBE_052");
    puts("uid=0");
    field("selinux","/sys/fs/selinux/enforce",1);
    field("context","/proc/self/attr/current",0);
    field("gpu","/sys/class/kgsl/kgsl-3d0/gpu_model",0);
    struct stat st;
    printf("kgsl=%s\n",stat("/dev/kgsl-3d0",&st)==0&&S_ISCHR(st.st_mode)?"VISIBLE":"UNKNOWN");
    struct __user_cap_header_struct h={_LINUX_CAPABILITY_VERSION_3,0};
    struct __user_cap_data_struct caps[2]={{0}};
    STEP("capget",syscall(__NR_capget,&h,caps));
    printf("effective=%08x%08x\n",caps[1].effective,caps[0].effective);
    ns("mnt","/proc/self/ns/mnt",CLONE_NEWNS);
    ns("net","/proc/self/ns/net",CLONE_NEWNET);
    ns("uts","/proc/self/ns/uts",CLONE_NEWUTS);
    ns("ipc","/proc/self/ns/ipc",CLONE_NEWIPC);
    pid_check();
    const int flags=O_DIRECTORY|O_RDONLY|O_CLOEXEC|O_NOFOLLOW;
    int base=open(APP,flags);
    STEP("directory",base);
    STEP("directory",fstat(base,&st));
    uid_t uid=st.st_uid;
    if(uid<10000||uid>=20000)return finish("owner",EPERM);
    int files=openat(base,"files",flags);
    STEP("directory",files);
    STEP("directory",fstat(files,&st));
    if(st.st_uid!=uid)return finish("owner",EPERM);
    int empty=openat(files,"probe-empty",flags);
    STEP("directory",empty);
    STEP("directory",fstat(empty,&st));
    if(st.st_uid!=uid||(st.st_mode&0077))return finish("owner",EPERM);
    close(files);close(base);
    STEP("directory",fchdir(empty));
    STEP("directory",empty_dir(empty));
    STEP("chroot",chroot("."));
    STEP("chroot",chdir("/"));
    STEP("chroot",stat("/..",&st));
    struct stat cwd;
    STEP("chroot",stat(".",&cwd));
    if(st.st_ino!=cwd.st_ino||st.st_dev!=cwd.st_dev)return finish("chroot",EIO);
    puts("chroot=PASS");
    STEP("nnp",prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0));
    if(prctl(PR_GET_NO_NEW_PRIVS,0,0,0,0)!=1)return finish("nnp",EPERM);
    puts("nnp=PASS");
    STEP("drop",setgroups(0,NULL));
    STEP("drop",setresgid(uid,uid,uid));
    STEP("drop",setresuid(uid,uid,uid));
    memset(caps,0,sizeof(caps));
    STEP("drop",syscall(__NR_capset,&h,caps));
    STEP("drop",syscall(__NR_capget,&h,caps));
    if(getuid()!=uid||geteuid()!=uid||getgid()!=uid||getegid()!=uid||getgroups(0,NULL)!=0||
       caps[0].effective||caps[1].effective||caps[0].permitted||caps[1].permitted||
       caps[0].inheritable||caps[1].inheritable)return finish("drop",EPERM);
    puts("drop=PASS");
    const char *hidden[]={"/data","/proc","/sys","/dev/block","/dev/binder","/metadata","/system","/vendor","/../../data"};
    for(size_t i=0;i<sizeof(hidden)/sizeof(*hidden);i++)
        if(fstatat(AT_FDCWD,hidden[i],&st,AT_SYMLINK_NOFOLLOW)!=-1||errno!=ENOENT)return finish("paths",EIO);
    puts("paths=PASS");
    STEP("seccomp",restrict_calls());
    if(socket(AF_INET,SOCK_STREAM,0)!=-1||errno!=ENOSYS)return finish("seccomp",EIO);
    return finish("seccomp",0);
}
