package org.magicswitch;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.math.BigInteger;

public class GsiTest {
    interface Operation {void run()throws Exception;}
    static void reject(Operation op)throws Exception{
        try{op.run();throw new AssertionError("Unexpected success");}catch(IOException expected){}
    }
    static String hash(byte[] data)throws Exception{
        return String.format("%064x",new BigInteger(1,MessageDigest.getInstance("SHA-256").digest(data)));
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("ms-gsi-").toFile();
        File image=Gsi.image(dir);
        Path part=new File(dir,Gsi.PART).toPath();
        byte[] raw=new byte[16384];
        ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        reject(()->Gsi.inspect(raw,raw.length));
        b.putInt(1024,0xe0f5e1e2).put(1036,(byte)12).putInt(1060,4);
        if(!"EROFS".equals(Gsi.inspect(raw,raw.length)))throw new AssertionError();
        reject(()->Gsi.inspect(raw,8192));
        b.putInt(1024,0).putShort(1080,(short)0xef53).putInt(1048,2).putInt(1028,4);
        if(!"ext".equals(Gsi.inspect(raw,raw.length)))throw new AssertionError();
        b.putInt(0,0xed26ff3a);
        reject(()->Gsi.inspect(raw,raw.length));
        b.putInt(0,0);
        String expected=hash(raw);
        reject(()->Gsi.store(dir,new ByteArrayInputStream(raw),expected,()->0,s->{}));
        reject(()->Gsi.store(dir,new ByteArrayInputStream(raw),"f".repeat(64),()->1L<<30,s->{}));
        reject(()->Gsi.store(dir,new InputStream(){public int read()throws IOException{throw new InterruptedIOException();}},
            expected,()->1L<<30,s->{}));
        if(image.exists() || Files.exists(part))throw new AssertionError("partial");
        Files.createFile(part);
        Gsi.recover(dir);
        Gsi.store(dir,new ByteArrayInputStream(raw),expected,()->1L<<30,s->{});
        reject(()->Gsi.store(dir,new ByteArrayInputStream(raw),expected,()->1L<<30,s->{}));
        if(!hash(Files.readAllBytes(image.toPath())).equals(expected))throw new AssertionError("digest");
        Files.delete(image.toPath());
        if(args.length==3){
            try(InputStream in=new FileInputStream(args[2])){
                String actual=hash(Files.readAllBytes(Paths.get(args[2])));
                if(!Gsi.store(dir,in,actual,()->1L<<30,s->{}).contains("ext"))
                    throw new AssertionError("Raw ext4");
                if(!hash(Files.readAllBytes(image.toPath())).equals(actual))
                    throw new AssertionError("Raw ext4 digest");
                Files.delete(image.toPath());
                System.out.println("EXT4_IMAGE_PASS");
            }
        }
        Files.delete(dir.toPath());
        System.out.println("GSI_IMPORT_PASS");
    }
}
