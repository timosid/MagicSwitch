package org.magicswitch;
import java.io.*;
import java.util.*;
import java.security.*;
import java.util.zip.GZIPInputStream;
class Images {
 enum State {NOT_INSTALLED,DOWNLOADING,VERIFYING,INSTALLING,READY,PREPARING,STARTING,RUNNING,STOPPING,RECOVERING,ERROR,UNSUPPORTED}
 static final String[] names={"Debian 13 slim","Ubuntu Base 24.04.5"};
 static final String[] urls={"https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/c6456e3451089a15330de6fa33c75d47fa1ef247/trixie/slim/oci/blobs/rootfs.tar.gz","https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"};
 static final String[] hashes={"9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed","a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"};
 interface Event {void show(String s);}
 static void store(File dir,InputStream in,Event event)throws Exception{
  File tmp=new File(dir,"incoming.part");
  if(dir.getUsableSpace()<150000000)throw new IOException("Space");
  if(!tmp.createNewFile())throw new IOException("Staging file exists");
  try{
   MessageDigest sha=MessageDigest.getInstance("SHA-256");
   try(FileOutputStream out=new FileOutputStream(tmp)){
    byte[] buf=new byte[65536];int total=0,last=0;
    for(int n;(n=in.read(buf))!=-1;){
     if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
     if((total+=n)>32000000)throw new IOException("Size");
     if(total-last>=1048576){event.show(State.DOWNLOADING+" · "+total/1048576+" MiB");last=total;}
     sha.update(buf,0,n);out.write(buf,0,n);
    }
    out.getFD().sync();
   }
   event.show(State.VERIFYING.name());
   String hash=String.format("%064x",new java.math.BigInteger(1,sha.digest()));
   int id=Arrays.asList(hashes).indexOf(hash);
   if(id<0)throw new IOException("SHA-256");
   check(tmp);
   event.show(State.INSTALLING.name());
   if(!tmp.renameTo(new File(dir,id+".tgz")))throw new IOException("Commit");
   event.show(names[id]+" · SHA-256 ✓ · ARM64 ✓");
  }finally{if(tmp.exists()&&!tmp.delete())event.show("Cleanup failed");}
 }
 static void check(File f)throws Exception{
  try(DataInputStream d=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))))){
   byte[] h=new byte[512];
   while(true){
    d.readFully(h);
    String path=new String(h,0,100,"US-ASCII").trim();
    if(path.isEmpty())throw new IOException("No shell");
    long size=Long.parseLong(new String(h,124,12,"US-ASCII").trim(),8);
    if(path.matches("(\\./)?usr/bin/dash")){
     d.readFully(h);
     if(h[0]!=127||h[1]!=69||h[2]!=76||h[3]!=70||h[4]!=2||h[5]!=1||(h[18]&255)!=183||h[19]!=0)throw new IOException("ELF");
     return;
    }
    for(long left=(size+511)/512*512;left>0;){
     long n=d.skip(left);if(n==0)throw new EOFException();left-=n;
    }
   }
  }
 }
}
