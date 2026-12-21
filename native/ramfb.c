// Bare-metal receiver for QEMU virt only. No Android or host device access.
#include <stdint.h>
#define REG(t,a) (*(volatile t *)(uintptr_t)(a))
#define DATA REG(uint8_t,0x9020000)
#define UART REG(uint32_t,0x9000000)
#define FB 0x42000000u
#define BE __builtin_bswap32
static uint32_t get32(void){
    uint32_t v=0;
    for(int i=0;i<4;i++)v=(v<<8)|DATA;
    return v;
}
static void send(char c){
    while(REG(uint32_t,0x9000018)&32){}
    UART=c;
}
static unsigned receive(void){
    while(REG(uint32_t,0x9000018)&16){}
    return UART&255;
}
static void configure(uint32_t selector,uint32_t addr){
    static volatile uint32_t cfg[7],dma[4] __attribute__((aligned(16)));
    cfg[0]=0;cfg[1]=BE(addr);cfg[2]=BE(0x34325258); // XRGB8888
    cfg[3]=0;cfg[4]=BE(480);cfg[5]=BE(320);cfg[6]=BE(1920);
    dma[0]=BE((selector<<16)|0x18);dma[1]=BE(28);
    dma[2]=0;dma[3]=BE((uint32_t)(uintptr_t)cfg);
    __asm__ volatile("dsb sy":::"memory");
    REG(uint64_t,0x9020010)=__builtin_bswap64((uintptr_t)dma);
    while(dma[0]&~BE(1u)){}
    if(dma[0]){send('E');for(;;){}}
}
__attribute__((used)) void display(void){
    REG(uint16_t,0x9020008)=0x1900;
    uint32_t count=get32(),sel=0;
    for(unsigned i=0;i<count&&i<256;i++){
        get32();
        uint32_t id=get32()>>16;
        int match=1;
        for(int j=0;j<56;j++){
            unsigned char c=DATA;
            if(j<10&&c!="etc/ramfb"[j])match=0;
        }
        if(match){sel=id;break;}
    }
    if(!sel){send('N');for(;;){}}
    send('R');
    for(unsigned frame=0;;frame++){
        uint32_t addr=FB+(frame&1)*0x100000;
        for(unsigned i=0;i<480*320;){
            unsigned count=receive();
            if(!count||count>480*320-i){send('E');for(;;){}}
            unsigned pixel=receive();
            pixel|=receive()<<8;
            pixel|=receive()<<16;
            while(count--){REG(uint32_t,addr+4*i)=pixel;i++;}
        }
        configure(sel,addr);
        send('F');
    }
}
__attribute__((naked)) void _start(void){
    __asm__("mov x0,#0x41000000\nmov sp,x0\nbl display\nb .");
}
