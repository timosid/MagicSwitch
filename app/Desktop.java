package org.magicswitch;

import android.app.*;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.system.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class Desktop extends Activity {
    int W=480,H=320;
    boolean xfce;
    static final AtomicBoolean active=new AtomicBoolean();
    final Handler ui=new Handler(Looper.getMainLooper());
    SurfaceView screen;
    TextView status;
    EditText input;
    Button toggle;
    volatile int frames, sequence, colors;
    volatile String failure;
    volatile Session current;
    final Rect viewport=new Rect();
    int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    Button button(String text,Runnable r){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);
        b.setOnClickListener(v->r.run());return b;
    }
    void note(String msg){ui.post(()->status.setText(msg));}
    public void onCreate(Bundle b){
        super.onCreate(b);
        xfce="org.magicswitch.local".equals(getPackageName())&&getIntent().getBooleanExtra("xfce",false);
        if(xfce){
            android.util.DisplayMetrics m=getResources().getDisplayMetrics();
            H=480;
            W=Math.max(800,Math.min(1080,Math.round(120f*Math.max(m.widthPixels,m.heightPixels)
                    /Math.min(m.widthPixels,m.heightPixels))*4));
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);page.setFitsSystemWindows(true);
        page.setBackgroundColor(Color.BLACK);page.setPadding(dp(12),dp(32),dp(12),dp(36));
        TextView title=new TextView(this);title.setText(xfce?"XFCE   /   "+W+" × 480":"Weston   /   480 × 320");title.setTextSize(22);
        title.setTextColor(Color.WHITE);page.addView(title);
        status=new TextView(this);status.setTextColor(0xff80efd5);status.setTextSize(14);status.setMaxLines(3);
        status.setText("Debian · Pixman · "+(GuestSession.bench()?"AVD x86_64":"ARM64"));
        page.addView(status);
        screen=new SurfaceView(this);
        screen.setOnTouchListener((v,e)->touch(e));
        page.addView(screen,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bar=new LinearLayout(this);
        input=new EditText(this);input.setSingleLine(true);input.setSaveEnabled(false);
        input.setHint("Текст · US");input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setOnEditorActionListener((v,id,key)->{submit();return true;});
        bar.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(button("Ввод",this::submit));bar.addView(button("⌫",()->key(14)));
        bar.addView(button("↵",()->key(28)));page.addView(bar);
        toggle=button("Запустить",()->{
            if(current!=null){current.stop();return;}
            AlertDialog.Builder dialog=new AlertDialog.Builder(this);
            CheckBox trial=new CheckBox(this);
            trial.setText("GPU + TCP · остановить через 45 с");
            if(xfce)dialog.setView(trial);
            if(xfce)dialog.setNeutralButton("GPU + TCP",(d,w)->{
                if(!android.provider.Settings.canDrawOverlays(this)){
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
                    return;
                }
                startForegroundService(new android.content.Intent().setClassName(this,"org.magicswitch.XfceService").putExtra("width",W).putExtra("trial",trial.isChecked()));
                startActivity(new android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME));
                finish();
            });
            dialog.setTitle(xfce?"Открыть XFCE в Debian?":"Открыть Weston?")
            .setMessage(xfce?"Записываемый Debian UID 0. PID общие. «Запустить» без сети. «GPU + TCP» разрешает внешний TCP через SOCKS5 и HTTPS, проверку deb.debian.org и вывод поверх приложений. Сначала установите пакеты через APT. Остановка прерывает приложения. Перед сеансом GPU + TCP откроется домашний экран.": "Только на отдельном стенде с разрешённым root. PID и IPC общие с Android. Файлы графического сеанса временные.")
            .setNegativeButton("Отмена",null).setPositiveButton("Запустить",(d,w)->startDesktop()).show();
        });
        try{
            if(!xfce&&GuiTree.external(this)){
                status.setText("Lab · только стенд · weston-"+GuiTree.arch()+".msraw");
                page.addView(button("Импорт Weston",()->startActivityForResult(new android.content.Intent(
                    android.content.Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(android.content.Intent.CATEGORY_OPENABLE),5)));
            }
        }catch(IOException e){note(e.toString());}
        page.addView(toggle);
        if(!xfce){setContentView(page);}
        else {
            page.setPadding(dp(12),dp(8),dp(12),dp(8));
            FrameLayout root=new FrameLayout(this);
            root.addView(page);
            Button expand=button("⛶",()->{
                boolean full=toggle.getVisibility()==View.VISIBLE;
                for(View control:new View[]{title,status,bar,toggle})
                    control.setVisibility(full?View.GONE:View.VISIBLE);
                int pad=full?0:dp(8);
                page.setPadding(pad,pad,pad,pad);
                page.setFitsSystemWindows(!full);
                getWindow().getDecorView().setSystemUiVisibility(full?
                    View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY:View.SYSTEM_UI_FLAG_VISIBLE);
                page.requestApplyInsets();
            });
            expand.setContentDescription("Полный экран / Панель управления");
            expand.setAlpha(.65f);
            root.addView(expand,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.END|Gravity.CENTER_VERTICAL));
            setContentView(root);
        }
    }
    protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request!=5||result!=RESULT_OK||data==null||data.getData()==null)return;
        if(Main.busy||GuestSession.INSTANCE.active()||!active.compareAndSet(false,true)){note("Занято");return;}
        note("Проверка SHA-256…");
        new Thread(()->{
            try{GuiTree.importRaw(this,data.getData());note("Weston проверен. Запуск вручную.");}
            catch(Exception e){note(e.toString());}
            finally{active.set(false);}
        }).start();
    }
    void startDesktop(){
        if(current!=null||Main.busy||GuestSession.INSTANCE.active()||!active.compareAndSet(false,true)){note("Операция уже выполняется");return;}
        frames=sequence=colors=0;failure=null;
        current=new Session();
        toggle.setText("Остановить");
        current.worker.start();
    }
    boolean down;
    boolean touch(MotionEvent e){
        int action=e.getActionMasked();
        if(action!=0 && action!=1 && action!=2 && action!=3)return true;
        Session s=current;
        if(s==null||frames==0)return false;
        int x=(int)e.getX(), y=(int)e.getY();
        synchronized(viewport){
            if(viewport.isEmpty()||(!down && !viewport.contains(x,y)))return false;
            x=Math.max(0,Math.min(W-1,(x-viewport.left)*W/viewport.width()));
            y=Math.max(0,Math.min(H-1,(y-viewport.top)*H/viewport.height()));
        }
        if(action==0)down=true;
        if(!down)return true;
        int detail=action==0?1:action==2?0:2;
        if(detail==2)down=false;
        if(detail!=0||s.events.size()<16)s.add(1,detail,x,y);
        return true;
    }
    void key(int code){
        Session s=current;
        if(s==null||frames==0)return;
        s.add(2,code,1,0);s.add(2,code,0,0);
    }
    void submit(){
        Session s=current;
        if(s==null||frames==0)return;
        String t=input.getText().toString();
        String normal="1234567890-=qwertyuiop[]asdfghjkl;'\u0060\\zxcvbnm,./ ";
        String shifted="!@#$%^&*()_+QWERTYUIOP{}ASDFGHJKL:\"~|ZXCVBNM<>? ";
        int[] codes={2,3,4,5,6,7,8,9,10,11,12,13,16,17,18,19,20,21,22,23,24,25,26,27,
            30,31,32,33,34,35,36,37,38,39,40,41,43,44,45,46,47,48,49,50,51,52,53,57};
        if(t.length()>64 || s.events.remainingCapacity()<4*t.length()){
            note("До 64 знаков за раз");return;
        }
        for(char c:t.toCharArray())if(normal.indexOf(c)<0 && shifted.indexOf(c)<0){
            Toast.makeText(this,"Поддерживается раскладка US",Toast.LENGTH_SHORT).show();return;
        }
        for(char c:t.toCharArray()){
            int k=normal.indexOf(c);
            if(k<0)s.add(2,42,1,0);
            key(codes[k<0?shifted.indexOf(c):k]);
            if(k<0)s.add(2,42,0,0);
        }
        input.setText("");
    }
    protected void onDestroy(){Session s=current;if(s!=null)s.stop();super.onDestroy();}
    final class Session implements Runnable{
        final Thread worker=new Thread(this,"weston-io");
        final ArrayBlockingQueue<byte[]> events=new ArrayBlockingQueue<>(300);
        volatile boolean cancelled;
        volatile LocalServerSocket server;
        volatile LocalSocket client;
        volatile java.lang.Process launcher;
        final Runnable timeout=()->{if(current==this&&frames==0){failure="Таймаут запуска";stop();}};
        void add(int k,int d,int x,int y){
            if(!events.offer(new byte[]{(byte)k,(byte)d,(byte)(x>>8),(byte)x,(byte)(y>>8),(byte)y,0,0})){
                failure="Очередь ввода заполнена";stop();
            }
        }
        void close(){
            try{if(server!=null)Os.shutdown(server.getFileDescriptor(),OsConstants.SHUT_RDWR);}catch(Exception ignored){}
            try{if(server!=null)server.close();}catch(Exception ignored){}
            try{if(client!=null)Os.shutdown(client.getFileDescriptor(),OsConstants.SHUT_RDWR);}catch(Exception ignored){}
            try{if(client!=null)client.close();}catch(Exception ignored){}
            if(launcher!=null){
                try{launcher.getOutputStream().close();if(!launcher.waitFor(3,TimeUnit.SECONDS))launcher.destroyForcibly();}
                catch(Exception e){launcher.destroyForcibly();}
            }
        }
        void stop(){cancelled=true;worker.interrupt();new Thread(this::close).start();}
        public void run(){
            try{
                if(getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)<20 ||
                    getSystemService(PowerManager.class).getCurrentThermalStatus()>=3)throw new IOException("Заряд или нагрев");
                note("Проверка графического окружения…");
                if(!xfce)GuiTree.prepare(Desktop.this);
                if(cancelled)return;
                ui.postDelayed(timeout,GuestSession.bench()?360000:60000);
                InputStream from; OutputStream to;
                if(GuestSession.bench()){
                    note("Ожидание помощника AVD…");
                    server=new LocalServerSocket("org.magicswitch.gui.v5");
                    if(cancelled)return;
                    client=server.accept();
                    if(client.getPeerCredentials().getUid()!=0)throw new IOException("AVD peer");
                    from=client.getInputStream();to=client.getOutputStream();
                }else{
                    String lib=getApplicationInfo().nativeLibraryDir;
                    if(!lib.matches("/data/app/[a-zA-Z0-9_./=+~-]+"))throw new IOException("Путь к помощнику");
                    note("Ожидание разрешения su…");
                    launcher=new ProcessBuilder("su","-c",(xfce?"export MS_WIDTH="+W+" && ":"")+"exec "+lib+(xfce?"/libmsdesktop.so":"/libmsgui.so")).redirectErrorStream(true).start();
                    from=launcher.getInputStream();to=launcher.getOutputStream();
                }
                if(cancelled)return;
                note("Запуск Weston…");
                DataInputStream in=new DataInputStream(new BufferedInputStream(from,65536));
                byte[] raw=new byte[W*H*4];int[] pixels=new int[W*H];
                Bitmap bmp=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
                IntBuffer src=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                String last="";
                while(!cancelled){
                    StringBuilder line=new StringBuilder();
                    for(int c;(c=in.read())!=10;){
                        if(c<0)throw new IOException("Weston завершился "+last);
                        if(line.length()>512)throw new IOException("Формат кадра");
                        line.append((char)c);
                    }
                    if(!line.toString().startsWith("MS05F ")){if(line.length()>0)last=line.toString();continue;}
                    int serial=Integer.parseInt(line.substring(6));
                    in.readFully(raw);
                    src.rewind();src.get(pixels);
                    int diff=0;
                    for(int i=0;i<pixels.length;i++){pixels[i]|=0xff000000;if(pixels[i]!=pixels[0])diff++;}
                    bmp.setPixels(pixels,0,W,0,0,W,H);
                    Canvas c=xfce?screen.getHolder().lockHardwareCanvas():screen.getHolder().lockCanvas();
                    if(c!=null)try{
                        int w=Math.min(c.getWidth(),c.getHeight()*W/H),h=w*H/W;
                        int x=(c.getWidth()-w)/2,y=(c.getHeight()-h)/2;
                        c.drawColor(Color.BLACK);
                        synchronized(viewport){viewport.set(x,y,x+w,y+h);c.drawBitmap(bmp,null,viewport,null);}
                    }finally{screen.getHolder().unlockCanvasAndPost(c);}
                    if(c!=null){
                        frames++;sequence=serial;colors=diff;
                        note("Weston "+(c.isHardwareAccelerated()?"HW":"SW")+" · кадр "+frames+"   /   ввод "+serial);
                    }
                    byte[] e=events.poll(120,TimeUnit.MILLISECONDS);
                    while(e!=null){to.write(e);e=events.poll();}
                    to.write(new byte[]{3,0,0,0,0,0,0,0});to.flush();
                }
            }catch(Exception e){if(!cancelled)failure=e.toString();}
            finally{
                ui.removeCallbacks(timeout);close();
                ui.post(()->{current=null;down=false;active.set(false);toggle.setText("Запустить");
                    status.setText(failure==null?"Сеанс завершён":failure);});
            }
        }
    }
}
