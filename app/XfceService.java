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
    View screen;
    DirectLayer layer;
    volatile Surface target;
    volatile long lastFrame;
    long started;
    boolean trial;
    final Runnable guard=new Runnable(){
        public void run(){
            long now=SystemClock.elapsedRealtime(),last=lastFrame;
            if(stopped)return;
            if(ReturnPolicy.exit(now-started,last==0?-1:now-last,trial,
                getSystemService(KeyguardManager.class).isKeyguardLocked(),
                getSystemService(PowerManager.class).getCurrentThermalStatus())){
                stopSelf();return;
            }
            ui.postDelayed(this,500);
        }
    };
    TextView label;
    int width;
    volatile boolean stopped;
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
        if(intent!=null&&"org.magicswitch.STOP".equals(intent.getAction())){
            stopSelf();return START_NOT_STICKY;
        }
        if(root!=null)return START_NOT_STICKY;
        if(intent==null||Main.busy||GuestSession.INSTANCE.active()||!Desktop.active.compareAndSet(false,true)){
            stopSelf();return START_NOT_STICKY;
        }
        try{
            started=SystemClock.elapsedRealtime();
            trial=intent.getBooleanExtra("trial",false);
            width=intent.getIntExtra("width",800);
            if(width<800||width>1080||width%4!=0)throw new IOException("width");
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("xfce","XFCE",NotificationManager.IMPORTANCE_LOW));
            PendingIntent exit=PendingIntent.getService(this,65,new Intent(this,XfceService.class)
                .setAction("org.magicswitch.STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            startForeground(63,new Notification.Builder(this,"xfce").setContentTitle("MagicSwitch · XFCE")
                .setContentText("Debian · SOCKS5 + HTTPS")
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Остановить XFCE",exit).build())
                .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).build());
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
            stop.setText("В MagicOS");
            stop.setOnClickListener(v->stopSelf());
            bar.addView(stop);

            if(Build.VERSION.SDK_INT>=35){
                screen=new View(this);
                screen.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                    if(r>l&&b>t)v.post(this::placeLayer);
                });
            }else{
                SurfaceView legacy=new SurfaceView(this);
                screen=legacy;
                legacy.getHolder().addCallback(new SurfaceHolder.Callback(){
                    public void surfaceCreated(SurfaceHolder h){epoch++;target=h.getSurface();}
                    public void surfaceChanged(SurfaceHolder h,int format,int w,int height){}
                    public void surfaceDestroyed(SurfaceHolder h){target=null;}
                });
                screen.setOnTouchListener((v,e)->touch(e));
            }
            root.addView(screen,new FrameLayout.LayoutParams(-1,-1));
            root.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
            Button full=new Button(this);
            full.setText("⛶");
            full.setContentDescription("XFCE / Панель управления");
            full.setMinimumWidth(0);full.setMinWidth(0);full.setAlpha(.65f);
            int side=(int)(48*getResources().getDisplayMetrics().density);
            root.addView(full,new FrameLayout.LayoutParams(side,side,Gravity.END|Gravity.CENTER_VERTICAL));
            if(Build.VERSION.SDK_INT>=35)((FrameLayout.LayoutParams)screen.getLayoutParams()).rightMargin=side;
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
            ui.post(guard);
            new Thread(this::run,"xfce-service").start();
        }catch(Exception e){Desktop.active.set(false);android.util.Log.e("MSDisplay","start",e);stopSelf();}
        return START_NOT_STICKY;
    }
    void placeLayer(){
        if(stopped||!screen.isAttachedToWindow()||screen.getWidth()<1||screen.getHeight()<1)return;
        try{
            if(layer==null)layer=new DirectLayer(windows,root,width,event->
                event instanceof MotionEvent&&event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)&&touch((MotionEvent)event));
            layer.place(screen);
            target=layer.surface();
        }catch(RuntimeException e){
            android.util.Log.e("MSDisplay","layer",e);
            stopSelf();
        }
    }
    int pointer=-1;
    boolean touch(MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN)pointer=e.getPointerId(0);
        if(a==MotionEvent.ACTION_POINTER_UP&&e.getPointerId(e.getActionIndex())==pointer)a=MotionEvent.ACTION_UP;
        if(a>3||pointer<0)return true;
        int index=e.findPointerIndex(pointer);
        if(index<0){a=MotionEvent.ACTION_CANCEL;index=0;}
        int x=(int)e.getX(index),y=(int)e.getY(index);
        synchronized(viewport){
            if(viewport.isEmpty()||(!pressed&&!viewport.contains(x,y)))return true;
            x=Math.max(0,Math.min(width-1,(x-viewport.left)*width/viewport.width()));
            y=Math.max(0,Math.min(479,(y-viewport.top)*480/viewport.height()));
        }
        if(a==0)pressed=true;
        if(!pressed)return true;
        if(a==1||a==3){pressed=false;pointer=-1;}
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
                Surface surface=target;
                if(surface!=null&&surface.isValid()){
                    gpu.present(surface,raw,viewport,epoch);
                    lastFrame=SystemClock.elapsedRealtime();
                    int count=++frames;
                    if(count%5==1){
                        Tunnel proxy=tunnel;
                        String net=proxy==null||proxy.stopped?"offline":"TCP × "+proxy.connections.get();
                        String info=(trial?" "+Math.max(0,45-(lastFrame-started)/1000)+" с · ":" ")+gpu.renderer+" · "+net+" · "+count+" / "+serial;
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
        target=null;
        if(layer!=null)try{layer.close();}catch(RuntimeException e){android.util.Log.w("MSDisplay","release",e);}
        if(root!=null&&root.isAttachedToWindow())windows.removeViewImmediate(root);
        new Thread(this::closeSession).start();
        super.onDestroy();
    }
}
