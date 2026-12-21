package org.magicswitch.sessionlab;

import android.app.Activity;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.*;

// Receiver only. A fixed-size pixel stream cannot pass shell commands or paths.
public final class Panel extends Activity implements SurfaceHolder.Callback {
    private TextView label;
    private volatile LocalSocket link;
    private void note(String text){runOnUiThread(()->label.setText(text));}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(0,100,0,90);
        layout.setBackgroundColor(Color.BLACK);
        label=new TextView(this);
        label.setGravity(Gravity.CENTER);
        label.setTextColor(0xff85efcd);
        label.setTextSize(17);
        label.setText("Weston · ожидание стенда");
        layout.addView(label);
        SurfaceView panel=new SurfaceView(this);
        panel.getHolder().addCallback(this);
        layout.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(layout);
    }
    @Override public void surfaceCreated(SurfaceHolder holder){
        LocalSocket socket=new LocalSocket();
        link=socket;
        new Thread(()->receive(holder,socket),"WestonPanel").start();
    }
    @Override public void surfaceChanged(SurfaceHolder h,int f,int w,int height){}
    @Override public void surfaceDestroyed(SurfaceHolder holder){
        LocalSocket old=link;
        link=null;
        if(old!=null)try{old.close();}catch(IOException ignored){}
    }
    private void receive(SurfaceHolder holder,LocalSocket socket){
        int frames=0;
        try(LocalSocket s=socket){
            s.connect(new LocalSocketAddress("magicswitch_weston_058"));
            int uid=s.getPeerCredentials().getUid();
            if(uid!=0&&uid!=2000)throw new IOException("peer");
            s.setSoTimeout(45000);
            DataInputStream input=new DataInputStream(s.getInputStream());
            byte[] data=new byte[480*320*4];
            int[] colors=new int[480*320];
            Bitmap image=Bitmap.createBitmap(480,320,Bitmap.Config.ARGB_8888);
            Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
            if(Build.VERSION.SDK_INT>=30)
                holder.getSurface().setFrameRate(60f,Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
            while(link==s){
                if(input.readInt()!=0x4d533538)throw new IOException("header");
                input.readFully(data);
                ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(colors);
                for(int i=0;i<colors.length;i++)colors[i]|=0xff000000;
                image.setPixels(colors,0,480,0,0,480,320);
                if(link!=s)return;
                Canvas canvas=holder.lockHardwareCanvas();
                try{
                    int w=canvas.getWidth(),h=canvas.getHeight();
                    float k=Math.min(w/480f,h/320f);
                    canvas.drawColor(Color.BLACK);
                    canvas.drawBitmap(image,null,new RectF(w/2f-240*k,h/2f-160*k,w/2f+240*k,h/2f+160*k),paint);
                }finally{holder.unlockCanvasAndPost(canvas);}
                note("Weston · ARM64 QEMU · кадр "+(++frames));
                s.getOutputStream().write(1);
            }
        }catch(IOException|RuntimeException e){
            if(link==socket)note("Weston · "+frames+" кадров · "+(e instanceof EOFException?"конец потока":e.getClass().getSimpleName()));
        }
    }
}
