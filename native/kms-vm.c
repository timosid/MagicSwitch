// PID 1 on disposable ARM64 QEMU only. Never packaged in the Android app.
#ifndef MS_ARM_BENCH
#error bench only
#endif
#define _GNU_SOURCE
#include <unistd.h>
#include <sys/mman.h>
#include <sys/ioctl.h>
#include <sys/sysmacros.h>
#include <drm/drm.h>
#include <drm/drm_fourcc.h>

static ssize_t mirror(int fd,const void *data,size_t len);
#define main guest_main
#define write mirror
#include "guest.c"
#undef write
#undef main

static int card;
static unsigned fb_id;
static struct drm_mode_create_dumb dumb;
static unsigned char *map;
static void init_display(void){
    REQUIRE(getpid()==1);
    for(int i=0;;i++){
        char name[32];snprintf(name,sizeof(name),"/mod%d",i);
        int fd=open(name,O_RDONLY);
        if(fd<0){REQUIRE(errno==ENOENT);break;}
        CHECK(syscall(__NR_finit_module,fd,"",0));close(fd);
    }
    CHECK(mknod("/dev/card0",S_IFCHR|0600,makedev(226,0)));
    for(int i=0;i<60;i++){
        card=open("/dev/card0",O_RDWR|O_CLOEXEC);
        if(card>=0)break;
        usleep(50000);
    }
    CHECK(card);
    char driver[32]={0};
    struct drm_version version={.name=driver,.name_len=31};
    CHECK(ioctl(card,DRM_IOCTL_VERSION,&version));
    REQUIRE(!strcmp(driver,"virtio_gpu"));
    uint32_t ports[16],crtcs[16];
    struct drm_mode_card_res r={.connector_id_ptr=(uintptr_t)ports,.count_connectors=16,
        .crtc_id_ptr=(uintptr_t)crtcs,.count_crtcs=16};
    CHECK(ioctl(card,DRM_IOCTL_MODE_GETRESOURCES,&r));
    REQUIRE(r.count_connectors==1&&r.count_crtcs==1);
    struct drm_mode_modeinfo modes[128];
    struct drm_mode_get_connector conn={.connector_id=ports[0]};
    CHECK(ioctl(card,DRM_IOCTL_MODE_GETCONNECTOR,&conn));
    REQUIRE(conn.count_modes&&conn.count_modes<=128);
    conn.count_props=0;conn.count_encoders=0;
    conn.modes_ptr=(uintptr_t)modes;
    CHECK(ioctl(card,DRM_IOCTL_MODE_GETCONNECTOR,&conn));
    REQUIRE(conn.count_modes&&conn.count_modes<=128);
    dumb.width=modes[0].hdisplay;dumb.height=modes[0].vdisplay;dumb.bpp=32;
    REQUIRE(dumb.width>=480&&dumb.height>=320);
    CHECK(ioctl(card,DRM_IOCTL_MODE_CREATE_DUMB,&dumb));
    struct drm_mode_fb_cmd2 fb={.width=dumb.width,.height=dumb.height,.pixel_format=DRM_FORMAT_XRGB8888,
        .handles={dumb.handle},.pitches={dumb.pitch}};
    CHECK(ioctl(card,DRM_IOCTL_MODE_ADDFB2,&fb));
    fb_id=fb.fb_id;
    struct drm_mode_map_dumb m={.handle=dumb.handle};
    CHECK(ioctl(card,DRM_IOCTL_MODE_MAP_DUMB,&m));
    map=mmap(NULL,dumb.size,PROT_READ|PROT_WRITE,MAP_SHARED,card,m.offset);
    REQUIRE(map!=MAP_FAILED);
    struct drm_mode_crtc crtc={.set_connectors_ptr=(uintptr_t)ports,.count_connectors=1,
        .crtc_id=crtcs[0],.fb_id=fb.fb_id,.mode_valid=1,.mode=modes[0]};
    CHECK(ioctl(card,DRM_IOCTL_MODE_SETCRTC,&crtc));
    dprintf(2,"KMS_READY %s %ux%u\n",driver,dumb.width,dumb.height);
}

static void display_frame(const unsigned char *frame){
    unsigned x=(dumb.width-480)/2,y=(dumb.height-320)/2;
    for(unsigned row=0;row<320;row++)
        memcpy(map+(row+y)*dumb.pitch+x*4,frame+row*480*4,480*4);
    struct drm_mode_fb_dirty_cmd dirty={.fb_id=fb_id};
    CHECK(ioctl(card,DRM_IOCTL_MODE_DIRTYFB,&dirty));
}
// Mirror only bytes accepted by the existing nonblocking serial test relay.
static ssize_t mirror(int fd,const void *data,size_t len){
    ssize_t n=write(fd,data,len);
    if(n<=0||fd!=1||getpid()!=1)return n;
    static unsigned char pixels[480*320*4];
    static size_t used,header;
    static int body;
    const unsigned char *p=data;
    for(ssize_t i=0;i<n;i++){
        if(body){
            pixels[used++]=p[i];
            if(used==sizeof(pixels)){display_frame(pixels);used=0;body=0;}
        }else if(header==6){
            if(p[i]=='\n'){body=1;header=0;}
        }else header=p[i]=="MS05F "[header]?header+1:0;
    }
    return n;
}
int main(void){init_display();return guest_main();}
