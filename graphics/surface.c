#define _GNU_SOURCE
#include <time.h>
#include <stdio.h>
#include <unistd.h>
#include <libweston/libweston.h>
#include "libweston-internal.h"
#include "backend.h"

#ifdef MS_XFCE
static int W=800;
#define H 480
#else
#define W 480
#define H 320
#endif
static struct weston_seat seat;
static struct weston_output *output;
static struct wl_listener frame;
static unsigned char packet[8];
static size_t used;
#ifdef MS_XFCE
static uint32_t pixels[1080*H];
#else
static uint32_t pixels[W*H];
#endif
static unsigned sequence;
static bool pending;

static void send_all(const void *src,size_t left){
    const char *p=src;
    while(left){
        ssize_t n=write(1,p,left);
        if(n<=0)_exit(51);
        p+=n;
        left-=n;
    }
}
static void capture(struct wl_listener *listener,void *data){
    (void)listener;(void)data;
    if(!pending)return;
    struct weston_compositor *c=output->compositor;
    if(c->renderer->read_pixels(output,c->read_format,pixels,0,0,W,H)<0)_exit(52);
    char header[64];
    int n=snprintf(header,sizeof(header),"\nMS05F %u\n",sequence);
    send_all(header,n);
    send_all(pixels,W*H*sizeof(*pixels));
    pending=false;
}
static void input(void){
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC,&now);
    int kind=packet[0], detail=packet[1];
    unsigned x=packet[2]*256+packet[3], y=packet[4]*256+packet[5];
    if(kind==1 && x<W && y<H && detail<=2){
        struct weston_coord_global pos={.c={.x=x,.y=y}};
        notify_motion_absolute(&seat,&now,pos);
        if(detail)notify_button(&seat,&now,272,detail==1);
        notify_pointer_frame(&seat);
        sequence++;
    }else if(kind==2 && detail>0 && detail<=111 && x<=1){
        notify_key(&seat,&now,detail,x,STATE_UPDATE_AUTOMATIC);
        sequence++;
    }else if(kind==3){
        pending=true;
        weston_output_schedule_repaint(output);
    }
}
static int receive(int fd,uint32_t mask,void *ctx){
    (void)ctx;
    if(mask&(WL_EVENT_HANGUP|WL_EVENT_ERROR))_exit(0);
    ssize_t n=read(fd,packet+used,sizeof(packet)-used);
    if(n<=0)_exit(0);
    used+=n;
    if(used==sizeof(packet)){input();used=0;}
    return 0;
}
WL_EXPORT int wet_module_init(struct weston_compositor *c,int *argc,char **argv){
    (void)argc;(void)argv;
    if(wl_list_empty(&c->output_list))return -1;
    output=wl_container_of(c->output_list.next,output,link);
#ifdef MS_XFCE
    if(output->width<800 || output->width>1080 || output->width%4)return -1;
    W=output->width;
#endif
    if(output->width!=W || output->height!=H)return -1;
    weston_seat_init(&seat,c,"magicswitch");
    if(weston_seat_init_pointer(&seat)<0 || weston_seat_init_keyboard(&seat,NULL)<0)return -1;
    frame.notify=capture;
    wl_signal_add(&output->frame_signal,&frame);
    if(!wl_event_loop_add_fd(wl_display_get_event_loop(c->wl_display),0,WL_EVENT_READABLE,receive,NULL))return -1;
    pending=true;
    weston_output_schedule_repaint(output);
    return 0;
}
