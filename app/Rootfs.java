package org.magicswitch;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Restricted tar reader for the two pinned Linux distributions only. */
final class Rootfs {
    static final int MAX_FILE = 8 << 20;
    static final long RESERVE = 200L << 20;
    interface Sink {
        void entry(String path, char kind, int mode, String target, byte[] data) throws IOException;
    }
    static void require(boolean valid, String why) throws IOException {
        if (!valid) throw new IOException(why);
    }
    static String field(byte[] h, int start, int len) throws IOException {
        int end = start;
        while (end < start+len && h[end]!=0) {
            require(h[end]>=32 && h[end]<127, "Non-ASCII tar field");
            end++;
        }
        for (int i=end; i<start+len; i++) require(h[i]==0,"Embedded NUL");
        return new String(h,start,end-start,StandardCharsets.US_ASCII);
    }
    static long octal(byte[] h,int start,int len) throws IOException {
        long value=0;
        boolean any=false, done=false;
        for(int i=start;i<start+len;i++) {
            int b=h[i];
            if(b==0 || b==32) { if(any || b==0) done=true; continue; }
            require(!done && b>='0' && b<='7',"Invalid octal");
            any=true;
            value=value*8+b-'0';
        }
        require(any,"Missing octal");
        return value;
    }
    static String name(String raw) throws IOException {
        if(raw.startsWith("./")) raw=raw.substring(2);
        require(!raw.contains("\\") && !raw.startsWith("/") && !raw.matches("^[A-Za-z]:.*"),"Absolute path");
        String[] parts=raw.split("/",-1);
        require(parts.length<=32,"Path too deep");
        for(String p:parts) require(!p.isEmpty() && !p.equals(".") && !p.equals(".."),"Unsafe path");
        return raw;
    }
    static String parent(String path) {
        int last=path.lastIndexOf('/');
        return last<0 ? "" : path.substring(0,last);
    }
    // Only leading .. is permitted. Never traverse another link while going up.
    static String link(String path,String raw) throws IOException {
        String base=parent(path);
        int depth=base.isEmpty()?0:base.split("/").length;
        int up=0;
        if(raw.startsWith("/")) { up=depth; raw=raw.substring(1); }
        else while(raw.startsWith("../")) { up++; raw=raw.substring(3); }
        require(up<=depth,"Link leaves root");
        StringBuilder s=new StringBuilder();
        for(int i=0;i<up;i++) s.append("../");
        return s+name(raw);
    }
    static void pax(byte[] data) throws IOException {
        String s=new String(data,StandardCharsets.US_ASCII);
        int at=0;
        while(at<s.length()){
            int end=s.indexOf('\n',at);
            require(end>=at,"PAX truncation");
            String prefix=(end-at+1)+" ";
            String line=s.substring(at,end);
            require(line.startsWith(prefix) && line.substring(prefix.length()).matches("[acm]time=[0-9]+([.][0-9]+)?"),"Unsupported PAX");
            at=end+1;
        }
    }
    static int read(InputStream input,Sink sink,Images.Event progress) throws IOException {
        DataInputStream in=new DataInputStream(new BufferedInputStream(input,65536));
        Map<String,Character> seen=new HashMap<>();
        seen.put("",'5');
        byte[] h=new byte[512], zero=new byte[512];
        long total=0;
        boolean shell=false,pending=false;
        for(int count=0;count<10000;count++){
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            in.readFully(h);
            if(Arrays.equals(h,zero)){
                in.readFully(h);
                require(Arrays.equals(h,zero) && !pending,"Invalid tar end");
                int trailing=0;
                for(int b;(b=in.read())!=-1;) require(b==0 && ++trailing<=65536,"Trailing data");
                require(shell,"Missing ARM64 dash");
                return seen.size()-1;
            }
            int sum=0;
            for(int i=0;i<512;i++) sum+=(i>=148 && i<156)?32:(h[i]&255);
            require(sum==octal(h,148,8) && field(h,257,5).equals("ustar") && h[345]==0,"Tar header");
            char type=(char)h[156];
            require("0125x".indexOf(type)>=0,"Unsupported tar type");
            long size=octal(h,124,12);
            total+=size;
            require(size<=MAX_FILE && total<=(128L<<20),"Size limit");
            if(type=='x') require(size>0 && size<=1024 && !pending,"Invalid PAX");
            else if(type!='0') require(size==0,"Unexpected payload");
            byte[] data=new byte[(int)size];
            in.readFully(data);
            int pad=(int)((512-size%512)%512);
            for(int i=0;i<pad;i++) require(in.readUnsignedByte()==0,"Padding");
            if(type=='x'){ pax(data); pending=true; continue; }
            pending=false;
            String path=field(h,0,100);
            if(type=='5' && path.equals("./") && count==0) continue;
            if(type=='5' && path.endsWith("/")) path=path.substring(0,path.length()-1);
            path=name(path);
            require(Character.valueOf('5').equals(seen.get(parent(path))),"Non-directory parent");
            require(!seen.containsKey(path),"Duplicate path");
            String target=field(h,157,100);
            if(type=='2') target=link(path,target);
            else if(type=='1') {
                target=name(target);
                require(Character.valueOf('0').equals(seen.get(target)),"Invalid hardlink");
            } else require(target.isEmpty(),"Unexpected link");
            int mode=(int)octal(h,100,8)&0777;
            if(path.equals("usr/bin/dash")){
                require(type=='0' && data.length>=64 && data[0]==127 && data[1]==69 && data[2]==76 &&
                    data[3]==70 && data[4]==2 && data[5]==1 && (data[18]&255)==183 && data[19]==0,"ELF");
                shell=true;
            }
            sink.entry(path,type,mode,target,data);
            seen.put(path,type);
            if((seen.size()-1)%250==0) progress.show("Распаковка · "+(seen.size()-1));
        }
        throw new IOException("Entry limit");
    }
    static int unpack(File source,int id,Sink sink,Images.Event progress) throws Exception {
        require(id>=0 && id<Images.hashes.length && Files.isRegularFile(source.toPath(),NOFOLLOW_LINKS)
            && source.length()<=32000000,"Invalid archive");
        progress.show("Проверка SHA-256");
        try(FileInputStream f=new FileInputStream(source)){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[65536];
            for(int n;(n=f.read(buf))!=-1;) md.update(buf,0,n);
            require(String.format("%064x",new java.math.BigInteger(1,md.digest())).equals(Images.hashes[id]),"SHA-256");
            f.getChannel().position(0);
            try(GZIPInputStream gzip=new GZIPInputStream(f,65536)){
                return read(gzip,sink,progress);
            }
        }
    }
    static Path tree(File dir,int id,boolean stage) throws IOException {
        require(id>=0 && id<Images.names.length,"Invalid ID");
        return dir.toPath().resolve("linux-"+id+(stage?".part":""));
    }
    static void remove(File dir,int id,boolean stage) throws IOException {
        Path root=tree(dir,id,stage);
        removeTree(root);
    }
    static void clearHome(File dir)throws IOException{
        removeTree(dir.toPath().resolve("home-0"));
    }
    private static void removeTree(Path root)throws IOException{
        if(!Files.exists(root,NOFOLLOW_LINKS)) return;
        Files.walkFileTree(root,new SimpleFileVisitor<Path>() {
            public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{
                Files.delete(p);return FileVisitResult.CONTINUE;
            }
            public FileVisitResult postVisitDirectory(Path p,IOException e)throws IOException{
                if(e!=null) throw e;
                Files.delete(p);return FileVisitResult.CONTINUE;
            }
        });
    }
    static void uninstall(File dir,int id) throws IOException {
        remove(dir,id,true);
        Path dest=tree(dir,id,false);
        if(!Files.exists(dest,NOFOLLOW_LINKS)) return;
        Files.move(dest,tree(dir,id,true),StandardCopyOption.ATOMIC_MOVE);
        remove(dir,id,true);
    }
    // Some Android app domains disallow hard links, even between private files.
    // Only earlier plain-file entries are eligible, never symlinks or directories.
    static final class HardLinks {
        long remaining=16L<<20;
        void create(Path link,Path original) throws IOException {
            try {
                Files.createLink(link,original);
            } catch(AccessDeniedException | UnsupportedOperationException denied) {
                duplicate(link,original);
            }
        }
        void duplicate(Path link,Path original) throws IOException {
            require(Files.isRegularFile(original,NOFOLLOW_LINKS),"Not a plain file");
            long size=Files.size(original);
            require(size<=MAX_FILE && size<=remaining,"Link copy limit");
            remaining-=size;
            Files.write(link,Files.readAllBytes(original),StandardOpenOption.CREATE_NEW);
            if(original.toFile().canExecute())
                require(link.toFile().setExecutable(true,true),"Executable bit");
        }
    }
    static int install(File dir,int id,Images.Event progress) throws Exception {
        Path dest=tree(dir,id,false),stage=tree(dir,id,true);
        require(!Files.exists(dest,NOFOLLOW_LINKS),"Already installed");
        require(dir.getUsableSpace()>=RESERVE,"Need 200 MiB free");
        require(File.separatorChar=='/',"Requires POSIX");
        remove(dir,id,true);
        Files.createDirectory(stage);
        try {
            HardLinks links=new HardLinks();
            int n=unpack(new File(dir,id+".tgz"),id,(path,kind,mode,target,data)->{
                Path p=stage.resolve(path);
                switch(kind){
                    case '5': Files.createDirectory(p); break;
                    case '2': Files.createSymbolicLink(p,Paths.get(target)); break;
                    case '1': links.create(p,stage.resolve(target)); break;
                    default:
                        Files.write(p,data,StandardOpenOption.CREATE_NEW);
                        if((mode&0111)!=0) require(p.toFile().setExecutable(true,true),"Executable bit");
                }
            },progress);
            Files.move(stage,dest,StandardCopyOption.ATOMIC_MOVE);
            return n;
        } finally { remove(dir,id,true); }
    }
}
