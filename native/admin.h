// Fixed ARM64 Debian archive, in a root-owned directory separate from the app.
#include <linux/securebits.h>
#include <sys/sysmacros.h>
#ifdef MS_ARM_BENCH
#define ROOT APP "/files/linux-0"
#else
#define BASE "/data/local/magicswitch"
#define DEB BASE "/debian"
#define ROOT DEB "/rootfs"
#define SHA "9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed"
static void private_dir(const char *path){
    if(mkdir(path,0700)<0)REQUIRE(errno==EEXIST);
    struct stat s;
    CHECK(lstat(path,&s));
    REQUIRE(S_ISDIR(s.st_mode)&&s.st_uid==0&&(s.st_mode&0777)==0700);
}
#endif
static void prepare_admin(int storage,uid_t uid){
#ifdef MS_ARM_BENCH
    (void)storage;(void)uid;
#else
    private_dir(BASE);private_dir(DEB);
    struct statvfs space;
    CHECK(statvfs(DEB,&space));
    REQUIRE((uint64_t)space.f_bavail*space.f_frsize>(1024ULL<<20));
    struct stat st;
    if(lstat(ROOT,&st)==0)return;
    REQUIRE(errno==ENOENT);
    int files=directory(storage,"files",uid);
    int src=openat(files,"0.tgz",O_RDONLY|O_NOFOLLOW|O_NONBLOCK|O_CLOEXEC);
    CHECK(src);
    CHECK(fstat(src,&st));
    REQUIRE(S_ISREG(st.st_mode)&&st.st_uid==uid&&st.st_size==30284291);
    char path[]=DEB "/stage-XXXXXX";
    REQUIRE(mkdtemp(path)!=NULL);
    int stage=directory(AT_FDCWD,path,0);
    int dst=openat(stage,"image",O_WRONLY|O_EXCL|O_CREAT|O_CLOEXEC,0600);
    CHECK(dst);
    char buf[32768];
    for(off_t left=st.st_size;left>0;){
        ssize_t n=read(src,buf,left<32768?(size_t)left:sizeof(buf));
        REQUIRE(n>0&&write(dst,buf,n)==n);
        left-=n;
    }
    close(src);close(dst);close(files);
    pid_t p=fork();
    CHECK(p);
    if(!p){
        CHECK(fchdir(stage));close_extra();
        char *env[]={"PATH=/system/bin",NULL};
        char *args[]={"/system/bin/sh","-ec",
          "hash=$(sha256sum image); test \"$hash\" = '" SHA "  image' || exit 81\n"
          "umask 022; mkdir tree; cd tree; tar -xozf ../image\n"
          "test -x usr/bin/dash; test -x usr/bin/apt-get\n"
          "rm -f etc/resolv.conf; printf 'nameserver 1.1.1.1\\nnameserver 9.9.9.9\\noptions timeout:2 attempts:2\\n' >etc/resolv.conf\n"
          "printf 'APT::Sandbox::User \"root\";\\nDpkg::Use-Pty \"false\";\\nAcquire::ForceIPv4 \"true\";\\n' >etc/apt/apt.conf.d/99magicswitch\n"
          "mkdir -p tmp dev root; chmod 1777 tmp; chmod 700 root",NULL};
        execve(args[0],args,env);_exit(127);
    }
    int status;
    CHECK(waitpid(p,&status,0));
    if(status)dprintf(2,"archive status=%d\n",status);
    REQUIRE(!status);
    CHECK(unlinkat(stage,"image",0));
    CHECK(renameat(stage,"tree",AT_FDCWD,ROOT));
    close(stage);CHECK(rmdir(path));
#endif
}
#ifdef MS_DESKTOP
// Authenticate the application endpoint before creating the private network.
static void network(uid_t uid){
    const char *name=getenv("MS_PROXY");
    online=name!=NULL;
    int control=-1;
    if(online){
        struct sockaddr_un a={.sun_family=AF_UNIX};
        size_t n=strlen(name);
        REQUIRE(n>0 && n<sizeof(a.sun_path)-1);
        memcpy(a.sun_path+1,name,n);
        CHECK(control=socket(AF_UNIX,SOCK_STREAM|SOCK_CLOEXEC,0));
        CHECK(connect(control,(void*)&a,offsetof(struct sockaddr_un,sun_path)+1+n));
        struct ucred peer;
        socklen_t len=sizeof(peer);
        CHECK(getsockopt(control,SOL_SOCKET,SO_PEERCRED,&peer,&len));
        REQUIRE(peer.uid==uid);
    }
    CHECK(unshare(CLONE_NEWNS|CLONE_NEWUTS|CLONE_NEWNET));
    if(!online)return;
    int fd=socket(AF_INET,SOCK_STREAM|SOCK_CLOEXEC,0);
    CHECK(fd);
    struct ifreq link={.ifr_name="lo"};
    CHECK(ioctl(fd,SIOCGIFFLAGS,&link));
    link.ifr_flags|=IFF_UP;
    CHECK(ioctl(fd,SIOCSIFFLAGS,&link));
    close(fd);
    // A connected byte stream only. No listener or host directory enters Debian.
    CHECK(dup2(control,2));
    close(control);
}
#endif
static void guest(uid_t uid,pid_t parent){
    (void)uid;
#ifdef MS_DESKTOP
    network(uid);
#else
    CHECK(unshare(CLONE_NEWNS|CLONE_NEWUTS));
#endif
    CHECK(mount(NULL,"/",NULL,MS_REC|MS_PRIVATE,NULL));
    CHECK(sethostname("debian",6));
    CHECK(fchdir(directory(AT_FDCWD,ROOT,0)));
    CHECK(mount(".",".",NULL,MS_BIND,NULL));
    int top=directory(AT_FDCWD,ROOT,0);
    CHECK(fchdir(top));
    CHECK(mount(NULL,".",NULL,MS_BIND|MS_REMOUNT|MS_NOSUID|MS_NODEV,NULL));
    CHECK(fchdir(directory(top,"tmp",0)));
    CHECK(mount("tmpfs",".","tmpfs",MS_NODEV|MS_NOSUID|MS_NOEXEC,"size=32m,mode=1777"));
    CHECK(fchdir(directory(top,"dev",0)));
    CHECK(mount("tmpfs",".","tmpfs",MS_NOSUID|MS_NOEXEC,"size=1m,mode=0755"));
    CHECK(fchdir(directory(top,"dev",0)));
    umask(0);
    CHECK(mknod("null",S_IFCHR|0666,makedev(1,3)));
    CHECK(mknod("zero",S_IFCHR|0666,makedev(1,5)));
    CHECK(mknod("random",S_IFCHR|0666,makedev(1,8)));
    CHECK(mknod("urandom",S_IFCHR|0666,makedev(1,9)));
#ifdef MS_DESKTOP
    CHECK(mkdir("shm",01777));
    CHECK(mount("tmpfs","shm","tmpfs",MS_NODEV|MS_NOSUID|MS_NOEXEC,"size=64m,mode=1777"));
    CHECK(fchdir(directory(top,"run",0)));
    CHECK(mount("tmpfs",".","tmpfs",MS_NODEV|MS_NOSUID,"size=8m,mode=0755"));
    CHECK(fchdir(directory(top,"run",0)));
    bundle("surface.so",module_bytes,sizeof(module_bytes));
    bundle("bridge.py",bridge_bytes,sizeof(bridge_bytes));
    bundle("desktop.sh",script_bytes,sizeof(script_bytes));
#endif
    umask(0022);
    CHECK(fchdir(top));CHECK(chroot("."));CHECK(chdir("/"));
    close_extra();
    limit(RLIMIT_CORE,0);limit(RLIMIT_NOFILE,256);limit(RLIMIT_AS,512UL<<20);
    limit(RLIMIT_FSIZE,192UL<<20);limit(RLIMIT_CPU,180);
    CHECK(prctl(PR_SET_NO_NEW_PRIVS,1,0,0,0));
    CHECK(setgroups(0,NULL));CHECK(setresgid(0,0,0));CHECK(setresuid(0,0,0));
    CHECK(prctl(PR_SET_PDEATHSIG,SIGKILL));
    REQUIRE(getppid()==parent);
    CHECK(prctl(PR_SET_SECUREBITS,SECBIT_NOROOT|SECBIT_NOROOT_LOCKED));
    for(int i=0;i<64;i++){
        if(prctl(PR_CAPBSET_DROP,i,0,0,0)<0){REQUIRE(errno==EINVAL);break;}
    }
    struct __user_cap_header_struct h={_LINUX_CAPABILITY_VERSION_3,0};
    struct __user_cap_data_struct caps[2]={{0}};
    CHECK(syscall(__NR_capset,&h,caps));
    CHECK(syscall(__NR_capget,&h,caps));
    for(int i=0;i<2;i++)REQUIRE(!(caps[i].effective|caps[i].permitted|caps[i].inheritable));
    REQUIRE(!getuid()&&!geteuid()&&!getgid()&&!getgroups(0,NULL));
    CHECK(restrict_calls());
#ifdef MS_DESKTOP
    if(!online)REQUIRE(socket(AF_INET,SOCK_STREAM,0)<0&&errno==ENOSYS);
    REQUIRE(socket(AF_INET,SOCK_DGRAM,0)<0&&errno==ENOSYS);
    const char *requested=getenv("MS_WIDTH");
    long width=requested?strtol(requested,NULL,10):800;
    REQUIRE(width>=800 && width<=1080 && width%4==0);
    char mode[32];
    snprintf(mode,sizeof(mode),"MS_WIDTH=%ld",width);
    char *args[]={"/bin/dash","/run/desktop.sh",NULL};
    char *env[]={"PATH=/usr/sbin:/usr/bin:/sbin:/bin","HOME=/root","LANG=C.UTF-8","USER=root","LOGNAME=root",mode,online?"MS_NET=1":NULL,NULL};
#else
    REQUIRE(socket(AF_UNIX,SOCK_STREAM,0)<0&&errno==EAFNOSUPPORT);
    REQUIRE(kill(getpid(),0)<0&&errno==ENOSYS);
    CHECK(chdir("/root"));
    const char ready[]="MS_ADMIN uid=0 caps=0 seccomp shared-net\n";
    CHECK(write(1,ready,sizeof(ready)-1));
    char *args[]={"/bin/dash","+m","-i",NULL};
    char *env[]={"PATH=/usr/sbin:/usr/bin:/sbin:/bin","HOME=/root","LANG=C","TERM=dumb","PS1=debian# ",NULL};
#endif
    execve(args[0],args,env);_exit(126);
}
