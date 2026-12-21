package org.magicswitch;

import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

/** Standalone test fixture. No emulator code or init program is included in the APK. */
public class Bench implements Rootfs.Sink {
    final OutputStream out;
    final Map<String,Integer> files=new HashMap<>();
    int seq=1,uid=0;
    Bench(OutputStream output){out=output;}
    void number(int n)throws IOException{
        for(int shift=28;shift>=0;shift-=4) out.write(Character.forDigit((n>>>shift)&15,16));
    }
    void pad(int n)throws IOException{while((n++&3)!=0)out.write(0);}
    void add(String path,int ino,int mode,int links,byte[] data)throws IOException{
        byte[] name=path.getBytes(US_ASCII);
        out.write("070701".getBytes(US_ASCII));
        for(int n:new int[]{ino,mode,uid,uid,links,0,data.length,0,0,0,0,name.length+1,0})number(n);
        out.write(name);out.write(0);pad(111+name.length);
        out.write(data);pad(data.length);
    }
    public void entry(String path,char type,int mode,String target,byte[] data)throws IOException{
        int ino=seq++;
        switch(type){
            case '5': add(path,ino,0040000|mode,1,data);break;
            case '2': add(path,ino,0120777,1,target.getBytes(US_ASCII));break;
            case '1': add(path,files.get(target),0100000|mode,2,data);break;
            default:
                files.put(path,ino);
                add(path,ino,0100000|mode,2,data);
        }
    }
    public static void main(String[] args)throws Exception{
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(args[1]))){
            Bench b=new Bench(out);
            int n=Rootfs.unpack(new File(args[0]),0,b,System.out::println);
            boolean posix=args.length==5;
            if(posix){
                String[] inputs={args[0],args[2],args[3],args[4]};
                String[] names={"debian.tgz","ubuntu.tgz","jre.tgz","tests.jar"};
                for(int i=0;i<4;i++) b.add(names[i],b.seq++,0100600,1,java.nio.file.Files.readAllBytes(new File(inputs[i]).toPath()));
            }
            String init="#!/bin/sh\nexport PATH=/usr/sbin:/usr/bin:/sbin:/bin HOME=/root TERM=dumb\n"+
                "mount -t devtmpfs devtmpfs /dev || exit 1\nmount -t proc proc /proc || exit 1\n"+
                (posix ? "set -e\nmkdir /jre\ntar xzf /jre.tgz -C /jre --strip-components=1\n"+
                    "/jre/bin/java -Xmx192m -XX:ActiveProcessorCount=1 -cp /tests.jar org.magicswitch.PosixTest /debian.tgz /ubuntu.tgz\n":"")+
                "cd /root\necho MAGIC_READY\n"+
                "setsid -c /bin/bash --noprofile --norc -i </dev/ttyAMA0 >/dev/ttyAMA0 2>&1\n"+
                "echo SHELL_EXIT\nexec /bin/sleep infinity\n";
            b.add("init",b.seq++,0100755,1,init.getBytes(US_ASCII));
            b.add("TRAILER!!!",0,0,1,new byte[0]);
            System.out.println("Debian ARM64 entries: "+n);
        }
    }
}
