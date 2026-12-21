// No modeset, no master acquisition request, no framebuffer changes.
#include <drm/drm.h>
#include <sys/ioctl.h>
#include <fcntl.h>
#include <stdio.h>
#include <errno.h>
#include <unistd.h>
int main(void){
    int fd=open("/dev/dri/card0",O_RDONLY|O_CLOEXEC|O_NOFOLLOW);
    if(fd<0){perror("card0");return 1;}
    struct drm_mode_card_res res={0};
    if(ioctl(fd,DRM_IOCTL_MODE_GETRESOURCES,&res)<0){perror("resources");return 2;}
    printf("crtc=%u connectors=%u\n",res.count_crtcs,res.count_connectors);
    struct drm_mode_get_lease lease={0};
    int leased=ioctl(fd,DRM_IOCTL_MODE_GET_LEASE,&lease);
    printf("lease_query=%d errno=%d objects=%u\n",leased,leased<0?errno:0,lease.count_objects);
    struct drm_set_client_cap cap={DRM_CLIENT_CAP_ATOMIC,1};
    if(ioctl(fd,DRM_IOCTL_SET_CLIENT_CAP,&cap)<0){perror("atomic cap");return 3;}
    struct drm_mode_atomic test={.flags=DRM_MODE_ATOMIC_TEST_ONLY};
    int ret=ioctl(fd,DRM_IOCTL_MODE_ATOMIC,&test);
    printf("atomic test-only rc=%d errno=%d\n",ret,ret<0?errno:0);
    close(fd);
    return ret<0?4:0;
}
