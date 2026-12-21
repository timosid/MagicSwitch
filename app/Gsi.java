package org.magicswitch;

import java.io.*;
import java.math.BigInteger;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;
import java.util.function.LongSupplier;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Offline staging only. No mounts, device nodes, shell, or OS launch. */
final class Gsi {
    static final long LIMIT=8L<<30, RESERVE=512L<<20;
    static final String PART="system.img.part";
    static File image(File dir){return new File(dir,"system.img");}
    static void recover(File dir)throws IOException{
        Files.deleteIfExists(new File(dir,PART).toPath());
    }
    static String inspect(byte[] header,long size)throws IOException{
        if(header.length<2048 || size<4096 || size>LIMIT)throw new IOException("Размер system.img");
        ByteBuffer b=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        if(b.getInt(0)==0xed26ff3a)throw new IOException("Android sparse не поддерживается");
        int start=1024,shift;
        long blocks;
        String type;
        if(b.getInt(start)==0xe0f5e1e2){
            type="EROFS";
            shift=Byte.toUnsignedInt(b.get(start+12));
            blocks=Integer.toUnsignedLong(b.getInt(start+36));
            if((b.getInt(start+80)&0x80)!=0)throw new IOException("EROFS 48-bit");
        }else if(Short.toUnsignedInt(b.getShort(start+56))==0xef53){
            type="ext";
            shift=b.getInt(start+24)+10;
            blocks=Integer.toUnsignedLong(b.getInt(start+4));
            if((b.getInt(start+96)&0x80)!=0 && b.getInt(start+336)!=0)
                throw new IOException("ext block count");
        }else throw new IOException("Нужен raw system.img с ext или EROFS");
        if(shift<10 || shift>16 || blocks<2 || blocks>(size>>shift) || size%512!=0)
            throw new IOException("Повреждён заголовок или обрезан образ");
        return type;
    }
    static String store(File dir,InputStream in,String expected,LongSupplier free,Images.Event progress)throws Exception{
        if(!expected.matches("[0-9a-fA-F]{64}"))throw new IOException("SHA-256");
        Path dest=image(dir).toPath();
        if(Files.exists(dest,NOFOLLOW_LINKS))throw new IOException("system.img уже сохранён");
        if(free.getAsLong()<RESERVE+(1<<20))throw new IOException("Мало места");
        Path tmp=Files.createFile(new File(dir,PART).toPath());
        try{
            byte[] buf=new byte[1<<17],header=new byte[2048];
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            long total=0;
            try(OutputStream out=Files.newOutputStream(tmp,StandardOpenOption.WRITE,NOFOLLOW_LINKS)){
                for(int n;(n=in.read(buf))!=-1;){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    if(total+n>LIMIT)throw new IOException("Лимит 8 ГиБ");
                    if((total>>22)!=((total+n)>>22) && free.getAsLong()<RESERVE+(4<<20))
                        throw new IOException("Мало места");
                    if(total<header.length){
                        System.arraycopy(buf,0,header,(int)total,Math.min(n,header.length-(int)total));
                        if(total+n>=header.length)inspect(header,LIMIT);
                    }
                    out.write(buf,0,n);
                    md.update(buf,0,n);
                    if((total>>24)!=((total+n)>>24))progress.show("system.img · "+((total+n)>>20)+" МиБ");
                    total+=n;
                }
            }
            String type=inspect(header,total);
            String hash=String.format(Locale.ROOT,"%064x",new BigInteger(1,md.digest()));
            if(!hash.equalsIgnoreCase(expected))throw new IOException("SHA-256 не совпадает");
            Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE);
            return "system.img · "+type+" · SHA-256 совпадает · запуск недоступен";
        }finally{Files.deleteIfExists(tmp);}
    }
}
