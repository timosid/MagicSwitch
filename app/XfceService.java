package org.magicswitch;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;

public final class XfceService extends Service {
    final Handler ui=new Handler(Looper.getMainLooper());
    final ArrayBlockingQueue<byte[]> input=new ArrayBlockingQueue<>(128);
    final Rect viewport=new Rect();
    WindowManager windows;
    LinearLayout root;
    SurfaceView screen;
    TextView label;
    int width;
    volatile boolean stopped,ready;
    volatile java.lang.Process process;
    volatile Tunnel tunnel;
    boolean pressed;
    boolean registered;
    final android.content.BroadcastReceiver screenOff=new android.content.BroadcastReceiver(){
        public void onReceive(android.content.Context c,Intent intent){stopSelf();}
    };
    public IBinder onBind(Intent intent){return null;}
    public int onStartCommand(Intent intent,int flags,int id){
        if(root!=null)return START_NOT_STICKY;
        if(intent==null||Main.busy||GuestSession.INSTANCE.active()||!Desktop.active.compareAndSet(false,true)){
            stopSelf();return START_NOT_STICKY;
        }
        try{
            width=intent.getIntExtra("width",800);
            if(width<800||width>1080||width%4!=0)throw new IOException("width");
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("xfce","XFCE",NotificationManager.IMPORTANCE_LOW));
            startForeground(63,new Notification.Builder(this,"xfce").setContentTitle("MagicSwitch · XFCE")
                .setContentText("Debian · HTTPS proxy").setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).build());
            if(getSystemService(KeyguardManager.class).isKeyguardLocked())throw new IOException("locked");
            registerReceiver(screenOff,new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF));
            registered=true;
            windows=getSystemService(WindowManager.class);
            root=new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(Color.BLACK);
            LinearLayout bar=new LinearLayout(this);
            label=new TextView(this);
            label.setTextColor(Color.WHITE);
            label.setText(" XFCE · запуск…");
            bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            Button stop=new Button(this);
            stop.setText("Стоп");
            stop.setOnClickListener(v->stopSelf());
            bar.addView(stop);
            root.addView(bar);
            screen=new SurfaceView(this);
            screen.setOnTouchListener((v,e)->touch(e));
            root.addView(screen,new LinearLayout.LayoutParams(-1,0,1));
            WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,-1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.OPAQUE);
            p.screenOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
            windows.addView(root,p);
            ui.postDelayed(()->{if(!ready)stopSelf();},60000);
            new Thread(this::run,"xfce-service").start();
        }catch(Exception e){Desktop.active.set(false);android.util.Log.e("MSDisplay","start",e);stopSelf();}
        return START_NOT_STICKY;
    }
    boolean touch(MotionEvent e){
        int a=e.getActionMasked();
        if(a>3)return true;
        int x=(int)e.getX(),y=(int)e.getY();
        synchronized(viewport){
            if(viewport.isEmpty()||(!pressed&&!viewport.contains(x,y)))return true;
            x=Math.max(0,Math.min(width-1,(x-viewport.left)*width/viewport.width()));
            y=Math.max(0,Math.min(479,(y-viewport.top)*480/viewport.height()));
        }
        if(a==0)pressed=true;
        if(!pressed)return true;
        if(a==1||a==3)pressed=false;
        if((a!=2||input.size()<16)&&!input.offer(new byte[]{1,(byte)(a==0?1:a==2?0:2),(byte)(x>>8),(byte)x,(byte)(y>>8),(byte)y,0,0}))stopSelf();
        return true;
    }
    void run(){
        try{
            if(getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)<20||
                getSystemService(PowerManager.class).getCurrentThermalStatus()>=3)throw new IOException("battery/thermal");
            String lib=getApplicationInfo().nativeLibraryDir;
            if(!lib.matches("/data/app/[a-zA-Z0-9_./=+~-]+"))throw new IOException("path");
            tunnel=new Tunnel();
            if(stopped)return;
            process=new ProcessBuilder("su","-c","export MS_WIDTH="+width+" MS_PROXY="+tunnel.name+" && exec "+lib+"/libmsdesktop.so")
                .redirectErrorStream(true).start();
            DataInputStream in=new DataInputStream(new BufferedInputStream(process.getInputStream(),65536));
            OutputStream out=process.getOutputStream();
            Bitmap bmp=Bitmap.createBitmap(width,480,Bitmap.Config.ARGB_8888);
            byte[] raw=new byte[width*480*4];
            IntBuffer source=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            int[] pixels=new int[width*480];
            int frames=0;
            while(!stopped){
                StringBuilder line=new StringBuilder();
                for(int c;(c=in.read())!=10;){
                    if(c<0||line.length()>512)throw new IOException("frame header");
                    line.append((char)c);
                }
                if(!line.toString().startsWith("MS05F ")){
                    if(line.toString().startsWith("MS_ERROR")||line.toString().startsWith("MS_DENIED"))android.util.Log.w("MSDisplay",line.toString());
                    continue;
                }
                int serial=Integer.parseInt(line.substring(6));
                in.readFully(raw);
                source.rewind();source.get(pixels);
                for(int i=0;i<pixels.length;i++)pixels[i]|=0xff000000;
                bmp.setPixels(pixels,0,width,0,0,width,480);
                SurfaceHolder holder=screen.getHolder();
                if(holder.getSurface().isValid()){
                    Canvas c=holder.lockHardwareCanvas();
                    if(c!=null)try{
                        int w=Math.min(c.getWidth(),c.getHeight()*width/480),h=w*480/width;
                        int x=(c.getWidth()-w)/2,y=(c.getHeight()-h)/2;
                        c.drawColor(Color.BLACK);
                        synchronized(viewport){viewport.set(x,y,x+w,y+h);c.drawBitmap(bmp,null,viewport,null);}
                    }finally{holder.unlockCanvasAndPost(c);}
                    if(c!=null){
                        ready=true;
                        int count=++frames;
                        if(count%5==1){
                            Tunnel proxy=tunnel;
                            String net=proxy==null||proxy.stopped?"offline":"TCP 443 × "+proxy.connections.get();
                            ui.post(()->label.setText(" XFCE · "+net+" · "+count+" / "+serial));
                        }
                    }
                }
                byte[] e=input.poll(120,TimeUnit.MILLISECONDS);
                while(e!=null){out.write(e);e=input.poll();}
                out.write(new byte[]{3,0,0,0,0,0,0,0});out.flush();
            }
        }catch(Exception e){if(!stopped){
                android.util.Log.e("MSDisplay","session",e);
                ui.post(()->Toast.makeText(this,"XFCE остановлен. Проверьте su и пакеты Debian.",Toast.LENGTH_LONG).show());
            }}
        finally{
            closeSession();
            Desktop.active.set(false);
            ui.post(this::stopSelf);
        }
    }
    synchronized void closeSession(){
        if(tunnel!=null){tunnel.close();tunnel=null;}
        if(process!=null){
            try{process.getOutputStream().close();if(!process.waitFor(4,TimeUnit.SECONDS))process.destroyForcibly();}
            catch(Exception e){process.destroyForcibly();}
            process=null;
        }
    }
    public void onDestroy(){
        stopped=true;
        if(registered)unregisterReceiver(screenOff);
        ui.removeCallbacksAndMessages(null);
        if(root!=null&&root.isAttachedToWindow())windows.removeViewImmediate(root);
        new Thread(this::closeSession).start();
        super.onDestroy();
    }
}
