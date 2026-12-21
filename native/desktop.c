#define _GNU_SOURCE
#define MS_LOCAL
#define MS_ADMIN
#define MS_GRAPHICS
#define MS_DESKTOP
#include "desktop_assets.h"
#include <fcntl.h>
#include <unistd.h>
static void bundle(const char *file,const unsigned char *data,size_t size){
    int fd=open(file,O_WRONLY|O_CREAT|O_EXCL|O_CLOEXEC,0600);
    if(fd<0||write(fd,data,size)!=(ssize_t)size||close(fd))_exit(125);
}
#include <arpa/inet.h>
#include <net/if.h>
#include <sys/ioctl.h>
static int online;
#include "guest.c"
