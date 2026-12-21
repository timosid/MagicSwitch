package org.magicswitch;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.zip.GZIPInputStream;
import java.util.Locale;
import java.math.BigInteger;

/** The graphics tree is independent of the writable CLI home. Only signed APK assets are inputs. */
final class GuiTree {
    static void prepare(Context ctx)throws Exception {
        File dir=ctx.getFilesDir();
        Path base=dir.toPath(), tree=base.resolve("gui-05"), stage=base.resolve("gui-05.part");
        String arch=GuestSession.bench()?"amd64":"arm64";
        String expected;
        try(BufferedReader in=new BufferedReader(new InputStreamReader(ctx.getAssets().open(arch+".sha")))){
            expected=in.readLine();
        }
        Path stamp=tree.resolve(".verified");
        if(Files.isDirectory(tree.resolve("tmp"),LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(stamp,LinkOption.NOFOLLOW_LINKS) && Files.size(stamp)==64 &&
                expected.equals(new String(Files.readAllBytes(stamp),"US-ASCII")))return;
        if(dir.getUsableSpace()<(512L<<20))throw new IOException("Нужно 512 МиБ");
        Rootfs.removeTree(stage);
        Files.createDirectory(stage);
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(DigestInputStream raw=new DigestInputStream(ctx.getAssets().open(arch+".ms"),md);
                DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw,65536),65536))){
                if(in.readInt()!=0x4d533035)throw new IOException("MS05");
                int count=in.readInt();
                if(count<1||count>4096)throw new IOException("Files");
                long total=0;
                byte[] buf=new byte[65536];
                for(int i=0;i<count;i++){
                    if(Thread.interrupted())throw new InterruptedIOException();
                    String name=Rootfs.name(in.readUTF());
                    Path f=stage.resolve(name);
                    if(!f.startsWith(stage))throw new IOException("Path");
                    Files.createDirectories(f.getParent());
                    int size=in.readInt();
                    if(size<0 || (total+=size)>(160L<<20))throw new IOException("Size");
                    try(OutputStream out=Files.newOutputStream(f,StandardOpenOption.CREATE_NEW)){
                        while(size>0){
                            int n=Math.min(size,buf.length);
                            in.readFully(buf,0,n);out.write(buf,0,n);size-=n;
                        }
                    }
                    if(name.startsWith("bin/")||name.startsWith("usr/bin/")||name.startsWith("usr/libexec/")||
                            name.contains("ld-linux-")){
                        if(!f.toFile().setExecutable(true,true))throw new IOException("Mode");
                    }
                }
                if(in.read()!=-1)throw new IOException("Trailing data");
                while(raw.read(buf)!=-1){}
            }
            if(!expected.equals(String.format(Locale.ROOT,"%064x",new BigInteger(1,md.digest()))))
                throw new IOException("SHA-256");
            Files.createDirectory(stage.resolve("tmp"));
            Files.write(stage.resolve(".verified"),expected.getBytes("US-ASCII"),StandardOpenOption.CREATE_NEW);
            Rootfs.removeTree(tree);
            Files.move(stage,tree,StandardCopyOption.ATOMIC_MOVE);
        }finally{Rootfs.removeTree(stage);}
    }
}
