package org.magicswitch;
import java.net.*;
import java.io.*;

final class Endpoint {
    static boolean allowed(InetAddress ip){
        byte[] b=ip.getAddress();
        if(b.length!=4)return false;
        int a=b[0]&255,s=b[1]&255,t=b[2]&255;
        return a>0 && a<224 && a!=10 && a!=127 && !(a==100&&s>=64&&s<=127)
            && !(a==169&&s==254) && !(a==172&&s>=16&&s<=31)
            && !(a==192&&((s==0&&(t==0||t==2))||s==168||(s==88&&t==99))) && !(a==198&&(s==18||s==19||(s==51&&t==100)))
            && !(a==203&&s==0&&t==113);
    }
    static final class Destination {
        final String host;
        final int port;
        Destination(String name,int number)throws IOException{
            if(number<1||number>65535||name.length()>253||
                !name.matches("([a-zA-Z0-9-]{1,63}\\.)+[a-zA-Z]{2,63}|([0-9]{1,3}\\.){3}[0-9]{1,3}"))
                throw new IOException("destination");
            host=name;port=number;
        }
    }
    static Destination socks(DataInputStream in,OutputStream replies)throws IOException{
        int count=in.readUnsignedByte();
        boolean plain=false;
        for(int i=0;i<count;i++)if(in.readUnsignedByte()==0)plain=true;
        if(!plain)throw new IOException("auth");
        replies.write(new byte[]{5,0});
        if(in.readUnsignedByte()!=5||in.readUnsignedByte()!=1||in.readUnsignedByte()!=0)
            throw new IOException("CONNECT required");
        int kind=in.readUnsignedByte();
        String name;
        if(kind==1){
            byte[] raw=new byte[4];in.readFully(raw);
            name=InetAddress.getByAddress(raw).getHostAddress();
        }else if(kind==3){
            byte[] raw=new byte[in.readUnsignedByte()];in.readFully(raw);
            name=new String(raw,"US-ASCII");
        }else throw new IOException("address type");
        return new Destination(name,in.readUnsignedShort());
    }
    static String host(String request)throws IOException{
        if(!request.matches("CONNECT [a-zA-Z0-9.-]{1,253}:443 HTTP/1\\.[01]"))
            throw new IOException("HTTPS only");
        String name=request.substring(8,request.indexOf(':'));
        if(!name.matches("([a-zA-Z0-9-]{1,63}\\.)+[a-zA-Z]{2,63}"))throw new IOException("DNS name required");
        return name;
    }
}
