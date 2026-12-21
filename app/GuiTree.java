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
    static String arch(){return GuestSession.bench()?"amd64":"arm64";}
    static boolean external(Context ctx)throws IOException {
        return java.util.Arrays.asList(ctx.getAssets().list("")).contains(arch()+".raw.sha");
    }
    static String pin(Context ctx,boolean lab)throws IOException {
        try(BufferedReader in=new BufferedReader(new InputStreamReader(ctx.getAssets().open(arch()+(lab?".raw.sha":".sha"))))){
            String hash=in.readLine();
            if(hash==null||!hash.matches("[a-f0-9]{64}"))throw new IOException("Missing digest");
            return hash;
        }
    }
    static void importRaw(Context ctx,android.net.Uri uri)throws Exception {
        if(!"content".equals(uri.getScheme()) || !external(ctx))throw new IOException("Invalid source");
        Path base=ctx.getFilesDir().toPath();
        if(ctx.getFilesDir().getUsableSpace()<(640L<<20))throw new IOException("Нужно 640 МиБ");
        Path tmp=Files.createTempFile(base,"weston-",".part");
        try{
            try(InputStream in=ctx.getContentResolver().openInputStream(uri);
                OutputStream out=Files.newOutputStream(tmp)){
                if(in==null)throw new IOException("Нет файла");
                Payload.copy(in,out,pin(ctx,true));
            }
            Files.move(tmp,base.resolve("weston.msraw"),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
    static void prepare(Context ctx)throws Exception {
        File dir=ctx.getFilesDir();
        Path base=dir.toPath(), tree=base.resolve("gui-05"), stage=base.resolve("gui-05.part");
        boolean lab=external(ctx);
        String expected=pin(ctx,lab);
        Path payload=base.resolve("weston.msraw");
        if(lab&&!Files.isRegularFile(payload,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Импортируйте weston-"+arch()+".msraw");
        Path stamp=tree.resolve(".verified");
        if(Files.isDirectory(tree.resolve("tmp"),LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(stamp,LinkOption.NOFOLLOW_LINKS) && Files.size(stamp)==64 &&
                expected.equals(new String(Files.readAllBytes(stamp),"US-ASCII")))return;
        if(dir.getUsableSpace()<(512L<<20))throw new IOException("Нужно 512 МиБ");
        Rootfs.removeTree(stage);
        Files.createDirectory(stage);
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(DigestInputStream raw=new DigestInputStream(lab?Files.newInputStream(payload,LinkOption.NOFOLLOW_LINKS):ctx.getAssets().open(arch()+".ms"),md);
                DataInputStream in=new DataInputStream(new BufferedInputStream(lab?raw:new GZIPInputStream(raw,65536),65536))){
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
