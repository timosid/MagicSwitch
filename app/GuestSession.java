package org.magicswitch;

import android.content.Context;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Single owner of the launch, control stream, terminal buffer and watchdog. */
final class GuestSession {
    static final GuestSession INSTANCE = new GuestSession();
    static final String SOCKET = "org.magicswitch.avd.v3";
    static final String POLICY = "MS_ISOLATED chroot mnt net uts ro nodev nosuid tmpfs uid-drop caps=0 nnp seccomp";
    static boolean bench(){return "x86_64".equals(Build.SUPPORTED_ABIS[0]);}
    static boolean supported(){return bench() || "arm64-v8a".equals(Build.SUPPORTED_ABIS[0]);}
    private static final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
    private final StringBuilder buffer=new StringBuilder();
    private Images.State state=Images.State.READY;
    private Attempt current;
    private volatile String isolation="UNKNOWN";
    private long revision;
    synchronized long revision(){return revision;}
    synchronized Images.State state(){return state;}
    synchronized String text(){return buffer.toString();}
    synchronized boolean active(){return current!=null;}
    String isolation(){return isolation;}
    private synchronized void log(String s){
        buffer.append(s);
        if(buffer.length()>32768)buffer.delete(0,buffer.length()-32768);
        revision++;
    }
    private synchronized void set(Images.State s){state=s;revision++;}
    synchronized void start(Context context) throws IOException {
        if(active() || Main.busy)throw new IOException("Операция уже выполняется");
        if(!supported())throw new IOException("Неподдерживаемая ABI");
        File root=Rootfs.tree(context.getFilesDir(),0,false).toFile();
        if(!new File(root,"usr/bin/dash").isFile())throw new IOException("Нужен распакованный Debian");
        if(bench()&&!new File(root,"ms-translate").isFile())throw new IOException("Сначала подготовьте тестовый AVD");
        Attempt a=new Attempt(context.getApplicationInfo().nativeLibraryDir);
        buffer.setLength(0);
        isolation="UNKNOWN";
        current=a;
        set(Images.State.STARTING);
        log(bench()?"Ожидание помощника AVD…\n":"Ожидание разрешения su…\n");
        a.deadline=timer.schedule(()->cancel(a,true),bench()?360:45,TimeUnit.SECONDS);
        new Thread(a,"ms-session").start();
    }
    synchronized void send(String line)throws IOException{
        if(state!=Images.State.RUNNING||current==null)throw new IOException("Сеанс не запущен");
        if(line.length()>2048 || line.indexOf('\n')>=0 || line.indexOf('\r')>=0 || line.indexOf(0)>=0)
            throw new IOException("Нужна одна строка до 2048 символов");
        current.enqueue(line);
        log(line+"\n");
    }
    void stop(){Attempt a; synchronized(this){a=current;} if(a!=null)cancel(a,false);}
    private void cancel(Attempt a,boolean timeout){
        synchronized(this){
            if(current!=a || (timeout && state!=Images.State.STARTING) || !a.ended.compareAndSet(false,true))return;
            a.failed=timeout;
            if(timeout)log("Таймаут запуска\n");
            set(Images.State.STOPPING);
        }
        new Thread(a::close,"ms-cancel").start();
    }
    final class Attempt implements Runnable {
        final String dir;
        final AtomicBoolean ended=new AtomicBoolean();
        final ThreadPoolExecutor writer=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8));
        volatile boolean failed;
        volatile LocalServerSocket server;
        volatile LocalSocket socket;
        volatile java.lang.Process process;
        volatile OutputStream output;
        ScheduledFuture<?> deadline;
        Attempt(String dir){this.dir=dir;}
        InputStream open()throws Exception{
            if(bench()){
                server=new LocalServerSocket(SOCKET);
                if(ended.get())throw new InterruptedIOException();
                socket=server.accept();
                if(socket.getPeerCredentials().getUid()!=0)throw new IOException("AVD peer UID");
                output=socket.getOutputStream();
                return socket.getInputStream();
            }
            File launcher=new File(dir,"libmsguest.so");
            if(!dir.matches("/data/app/[a-zA-Z0-9_./=+~-]+")||!launcher.canExecute())throw new IOException("Путь к помощнику недоступен");
            process=new ProcessBuilder("su","-c","exec "+launcher.getAbsolutePath()).redirectErrorStream(true).start();
            output=process.getOutputStream();
            return process.getInputStream();
        }
        void enqueue(String line)throws IOException{
            try{
                writer.execute(()->{
                    try{
                        output.write((line+"\n").getBytes(StandardCharsets.UTF_8));
                        output.flush();
                    }catch(IOException e){if(!ended.get()){log("Ошибка записи\n");failed=true;close();}}
                });
            }catch(RejectedExecutionException e){throw new IOException("Очередь ввода заполнена");}
        }
        void close(){
            writer.shutdownNow();
            // A concurrent LocalSocket read can retain the open socket after close(2).
            // Wake both directions first, including the helper's poll on the peer.
            LocalSocket client=socket;
            if(client!=null){
                try{Os.shutdown(client.getFileDescriptor(),OsConstants.SHUT_RDWR);}catch(Exception ignored){}
                try{client.close();}catch(IOException ignored){}
            }
            try{if(server!=null)Os.shutdown(server.getFileDescriptor(),OsConstants.SHUT_RDWR);}catch(Exception ignored){}
            try{if(server!=null)server.close();}catch(IOException ignored){}
            try{if(output!=null)output.close();}catch(IOException ignored){}
            java.lang.Process p=process;
            if(p!=null)try{
                if(!p.waitFor(3,TimeUnit.SECONDS))p.destroyForcibly();
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
        public void run(){
            boolean checked=false,ready=false;
            try(Reader in=new InputStreamReader(open(),StandardCharsets.UTF_8)){
                if(ended.get())return;
                char[] chunk=new char[1024];
                StringBuilder startup=new StringBuilder();
                for(int n;(n=in.read(chunk))!=-1;){
                    String s=new String(chunk,0,n);
                    log(s);
                    if(ready)continue;
                    startup.append(s);
                    if(startup.length()>8192)throw new IOException("Ошибка протокола запуска");
                    if(!checked && startup.indexOf(POLICY+"\n")>=0){
                        checked=true;
                        isolation="PARTIALLY_SUPPORTED · chroot/mnt/net/uts/seccomp · PID/IPC shared";
                        enqueue("printf 'MS_SHELL_%s\\n' READY");
                    }
                    if(checked && startup.indexOf("MS_SHELL_READY\n")>=0){
                        synchronized(GuestSession.this){
                            if(ended.get())return;
                            ready=true;
                            set(Images.State.RUNNING);
                            deadline.cancel(false);
                        }
                    }
                }
                if(!ready && !ended.get())throw new IOException("Оболочка не подтвердила запуск");
            }catch(Exception e){
                if(!ended.get()){failed=true;log("\n"+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");}
            }finally{
                deadline.cancel(false);
                close();
                synchronized(GuestSession.this){
                    current=null;
                    set(failed?Images.State.ERROR:Images.State.READY);
                    log("\nСеанс завершён\n");
                }
            }
        }
    }
}
