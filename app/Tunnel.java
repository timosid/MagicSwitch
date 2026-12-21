package org.magicswitch;

import android.net.*;
import android.system.*;
import java.net.*;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;

final class Tunnel implements AutoCloseable {
    final String name="ms."+UUID.randomUUID();
    final LocalServerSocket server;
    final Map<Integer,Link> links=new ConcurrentHashMap<>();
    final Semaphore slots=new Semaphore(6);
    volatile LocalSocket control;
    volatile boolean stopped;
    final java.util.concurrent.atomic.AtomicInteger connections=new java.util.concurrent.atomic.AtomicInteger();
    DataOutputStream out;
    Tunnel() throws IOException {
        server=new LocalServerSocket(name);
        new Thread(this::listen,"ms-connect").start();
    }
    static byte[] systemRoots()throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidCAStore");
        store.load(null);
        StringBuilder pem=new StringBuilder();
        for(String alias:Collections.list(store.aliases())){
            if(!alias.startsWith("system:"))continue;
            pem.append("-----BEGIN CERTIFICATE-----\n")
               .append(Base64.getMimeEncoder().encodeToString(store.getCertificate(alias).getEncoded()))
               .append("\n-----END CERTIFICATE-----\n");
        }
        if(pem.length()==0)throw new IOException("No system roots");
        return pem.toString().getBytes("US-ASCII");
    }
    void listen(){
        try{
            control=server.accept();
            if(stopped||control.getPeerCredentials().getUid()!=0)throw new IOException("peer");
            // Plain read discards ancillary rights, including descriptors sent by guest code.
            FileDescriptor fd=control.getFileDescriptor();
            Os.setsockoptTimeval(fd,OsConstants.SOL_SOCKET,OsConstants.SO_SNDTIMEO,StructTimeval.fromMillis(15000));
            DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(fd)));
            out=new DataOutputStream(new FileOutputStream(fd));
            byte[] roots=systemRoots();
            out.writeInt(roots.length);out.write(roots);
            int highest=0;
            while(!stopped){
                int id=in.readInt(),n=in.readUnsignedShort();
                if(id<=0||n>16384)throw new IOException("protocol");
                byte[] data=new byte[n];in.readFully(data);
                Link link=links.get(id);
                if(n==0){if(link!=null)link.close();continue;}
                if(link==null){
                    if(id<=highest){send(id,data,0);continue;}
                    highest=id;
                    if(!slots.tryAcquire()){send(id,data,0);continue;}
                    if(n!=1||data[0]!=67)throw new IOException("open");
                    link=new Link(id);
                    links.put(id,link);
                    new Thread(link,"ms-uplink").start();
                    continue;
                }
                if(!link.queue.offer(data))link.close();
            }
        }catch(Exception e){if(!stopped)android.util.Log.w("MSProxy","Bridge "+e.getClass().getSimpleName());}
        finally{close();}
    }
    void send(int id,byte[] data,int n)throws IOException{
        synchronized(out){out.writeInt(id);out.writeShort(n);out.write(data,0,n);}
    }
    final class Link implements Runnable{
        final int id;
        final Socket remote=new Socket();
        final ArrayBlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(32);
        Link(int id){this.id=id;}
        byte[] next()throws Exception{
            byte[] b=queue.poll(30,TimeUnit.SECONDS);
            if(b==null||b.length==0)throw new EOFException();
            return b;
        }
        void close(){
            try{remote.close();}catch(IOException ignored){}
            queue.clear();queue.offer(new byte[0]);
        }
        public void run(){
            Thread reader=null;
            try{
                class Stream extends InputStream{
                    byte[] data=new byte[0];
                    int pos;
                    public int read()throws IOException{
                        if(pos==data.length){
                            try{data=next();pos=0;}catch(Exception e){throw new EOFException();}
                        }
                        return data[pos++]&255;
                    }
                }
                Stream stream=new Stream();
                DataInputStream request=new DataInputStream(stream);
                int first=request.readUnsignedByte();
                Endpoint.Destination target;
                if(first==5){
                    target=Endpoint.socks(request,new OutputStream(){
                        public void write(int val)throws IOException{send(id,new byte[]{(byte)val},1);}
                        public void write(byte[] data)throws IOException{send(id,data,data.length);}
                    });
                }else{
                    StringBuilder req=new StringBuilder().append((char)first);
                    for(;;){
                        req.append((char)request.readUnsignedByte());
                        int len=req.length();
                        if(len>8192)throw new IOException("header");
                        if(len>=4&&req.substring(len-4).equals("\r\n\r\n"))break;
                    }
                    target=new Endpoint.Destination(Endpoint.host(req.toString().split("\r\n")[0]),443);
                }
                byte[] b=stream.data;
                int pos=stream.pos;
                String host=target.host;
                InetAddress ip=null;
                for(InetAddress a:InetAddress.getAllByName(host))if(Endpoint.allowed(a)){ip=a;break;}
                if(ip==null||stopped||NetworkInterface.getByInetAddress(ip)!=null)return;
                remote.connect(new InetSocketAddress(ip,target.port),8000);
                remote.setSoTimeout(25000);
                connections.incrementAndGet();
                byte[] ok=first==5?new byte[]{5,0,0,1,0,0,0,0,0,0}:"HTTP/1.1 200 Connection Established\r\n\r\n".getBytes("US-ASCII");
                send(id,ok,ok.length);
                reader=new Thread(()->{
                    byte[] data=new byte[16384];
                    try{
                        int n;
                        while((n=remote.getInputStream().read(data))>0)send(id,data,n);
                    }catch(IOException ignored){}finally{close();}
                },"ms-downlink");
                reader.start();
                remote.getOutputStream().write(b,pos,b.length-pos);
                while(!stopped)remote.getOutputStream().write(next());
            }catch(Exception ignored){}
            finally{
                close();
                try{if(reader!=null)reader.join();send(id,new byte[0],0);}catch(Exception ignored){}
                links.remove(id);slots.release();
            }
        }
    }
    public synchronized void close(){
        stopped=true;
        try{Os.shutdown(server.getFileDescriptor(),OsConstants.SHUT_RDWR);}catch(Exception ignored){}
        try{server.close();}catch(Exception ignored){}
        if(control!=null){
            try{control.shutdownInput();control.shutdownOutput();}catch(Exception ignored){}
            try{control.close();}catch(Exception ignored){}
        }
        for(Link l:links.values())l.close();
    }
}
