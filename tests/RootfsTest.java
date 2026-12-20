package org.magicswitch;

import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

public class RootfsTest {
    static int passes;
    interface Check {void run()throws Exception;}
    static void denied(String expected,Check c)throws Exception {
        try{c.run();throw new AssertionError("Accepted: "+expected);}
        catch(IOException e){
            if(!expected.equals(e.getMessage())) throw new AssertionError(expected,e);
            passes++;
        }
    }
    static void put(byte[] h,int at,String s){
        byte[] v=s.getBytes(US_ASCII);
        System.arraycopy(v,0,h,at,v.length);
    }
    static byte[] header(String name,char type,String link,int size){
        byte[] h=new byte[512];
        put(h,0,name);put(h,100,"0000755");put(h,124,String.format("%011o",size));
        put(h,148,"        ");h[156]=(byte)type;put(h,157,link);put(h,257,"ustar");
        int sum=0;for(byte b:h)sum+=b&255;
        put(h,148,String.format("%06o",sum));h[154]=0;
        return h;
    }
    static void parse(byte[]... parts)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        for(byte[] b:parts)data.write(b);
        data.write(new byte[1024]);
        Rootfs.read(new ByteArrayInputStream(data.toByteArray()),(p,t,m,l,d)->{},s->{});
    }
    public static void main(String[] args)throws Exception{
        byte[] file=header("test",'0',"",0);
        denied("Unsafe path",()->parse(header("../escape",'0',"",0)));
        denied("Unsafe path",()->parse(header("a/../../escape",'0',"",0)));
        denied("Absolute path",()->parse(header("/outside",'0',"",0)));
        denied("Absolute path",()->parse(header("..\\outside",'0',"",0)));
        denied("Duplicate path",()->parse(file,file));
        denied("Unsupported tar type",()->parse(header("node",'3',"",0)));
        denied("Size limit",()->parse(header("large",'0',"",Rootfs.MAX_FILE+1)));
        denied("Link leaves root",()->parse(header("sym",'2',"../x",0)));
        denied("Link leaves root",()->parse(header("dir",'5',"",0),header("dir/sym",'2',"../../x",0)));
        denied("Non-directory parent",()->parse(header("sym",'2',"/usr",0),header("sym/child",'0',"",0)));
        denied("Invalid hardlink",()->parse(header("hard",'1',"missing",0)));
        denied("Invalid hardlink",()->parse(header("sym",'2',"x",0),header("hard",'1',"sym",0)));
        denied("Unsupported PAX",()->Rootfs.pax("15 path=../bad\n".getBytes(US_ASCII)));
        denied("Missing ARM64 dash",()->parse(file));
        denied("ELF",()->parse(header("usr",'5',"",0),header("usr/bin",'5',"",0),header("usr/bin/dash",'0',"",0)));
        file[0]++;
        denied("Tar header",()->parse(file));
        if(!"../../usr/bin/mawk".equals(Rootfs.link("etc/alternatives/awk","/usr/bin/mawk")))throw new AssertionError();
        for(int i=0;i<2;i++){
            int id=i;
            int n=Rootfs.unpack(new File(args[i]),i,(p,t,m,l,d)->{},s->{});
            if(n!=(id==0?3268:3413))throw new AssertionError(n);
            denied("SHA-256",()->Rootfs.unpack(new File(args[id]),1-id,(p,t,m,l,d)->{},s->{}));
            System.out.println("PASS "+Images.names[i]+" "+n);
        }
        System.out.println("PASS negative cases: "+passes);
    }
}
