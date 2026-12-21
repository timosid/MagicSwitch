package org.magicswitch;
import java.io.*;
import java.nio.file.*;

public class NativeBench {
    public static void main(String[] args)throws Exception{
        boolean admin=args.length==1&&args[0].equals("admin");
        boolean session=args.length==1&&args[0].equals("session");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(session?"out/session/ram":"out/native-initrd"))){
            Bench b=new Bench(out);
            b.add("init",b.seq++,0100755,1,Files.readAllBytes(Paths.get(session?"out/session/init":"out/native-test")));
            if(session)b.add("ms-ram-bench",b.seq++,0100400,1,new byte[0]);
            String root="";
            for(String part:"data/user/0/org.magicswitch/files/linux-0".split("/")){
                if(part.equals("org.magicswitch"))b.uid=10148;
                if(admin&&part.equals("linux-0"))b.uid=0;
                b.add(root+part,b.seq++,0040755,1,new byte[0]);
                root+=part+"/";
            }
            b.add("data/user/0/org.magicswitch/files/home-0",b.seq++,0040700,1,new byte[0]);
            final String prefix=root;
            Rootfs.unpack(new File(".local/fixtures/debian.tar.gz"),0,(p,t,m,l,d)->
                b.entry(prefix+p,t,m,t=='1'?prefix+l:l,d),s->{});
            b.add("TRAILER!!!",0,0,1,new byte[0]);
        }
    }
}
