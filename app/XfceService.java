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
    FrameLayout root;
    SurfaceView screen;
    TextView label;
    int width;
    volatile boolean stopped,ready;
    volatile java.lang.Process process;
    volatile Tunnel tunnel;
    volatile int epoch;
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
            root=new FrameLayout(this);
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

            screen=new SurfaceView(this);
            screen.getHolder().addCallback(new SurfaceHolder.Callback(){
                public void surfaceCreated(SurfaceHolder h){epoch++;}
                public void surfaceChanged(SurfaceHolder h,int format,int w,int height){}
                public void surfaceDestroyed(SurfaceHolder h){}
            });
            screen.setOnTouchListener((v,e)->touch(e));
            root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
            root.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
            Button full=new Button(this);
            full.setText("⛶");
            full.setContentDescription("XFCE / Панель управления");
            full.setMinimumWidth(0);full.setMinWidth(0);full.setAlpha(.65f);
            int side=(int)(48*getResources().getDisplayMetrics().density);
            root.addView(full,new FrameLayout.LayoutParams(side,side,Gravity.END|Gravity.CENTER_VERTICAL));
            full.setOnClickListener(v->{
                boolean hide=bar.getVisibility()==View.VISIBLE;
                bar.setVisibility(hide?View.GONE:View.VISIBLE);
                FrameLayout.LayoutParams layout=(FrameLayout.LayoutParams)screen.getLayoutParams();
                layout.topMargin=hide?bar.getPaddingTop():bar.getMeasuredHeight();
                layout.bottomMargin=hide?bar.getPaddingTop()/2:0;
                screen.setLayoutParams(layout);
            });
            bar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                if(v.getVisibility()!=View.VISIBLE||b==t)return;
                FrameLayout.LayoutParams layout=(FrameLayout.LayoutParams)screen.getLayoutParams();
                if(layout.topMargin!=b-t){layout.topMargin=b-t;screen.setLayoutParams(layout);}
            });
            WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,-1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.OPAQUE);
            p.screenOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
            if(Build.VERSION.SDK_INT>=30)p.setFitInsetsTypes(0);
            p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            bar.setBackgroundColor(Color.BLACK);
            bar.setPadding(0,(int)(32*getResources().getDisplayMetrics().density),0,0);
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
        try(GpuDisplay gpu=new GpuDisplay(width)){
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
            byte[] raw=new byte[width*480*4];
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
                Surface surface=screen.getHolder().getSurface();
                if(surface.isValid()){
                    gpu.present(surface,raw,viewport,epoch);
                    ready=true;
                    int count=++frames;
                    if(count%5==1){
                        Tunnel proxy=tunnel;
                        String net=proxy==null||proxy.stopped?"offline":"TCP × "+proxy.connections.get();
                        String info=" "+gpu.renderer+" · "+net+" · "+count+" / "+serial;
                        ui.post(()->label.setText(info));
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
