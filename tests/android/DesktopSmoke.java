package org.magicswitch;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

public class DesktopSmoke extends Instrumentation {
    Desktop d;
    public void onCreate(Bundle b){super.onCreate(b);start();}
    void report(String text){Bundle b=new Bundle();b.putString("stream",text+"\n");sendStatus(1,b);}
    void await(BooleanSupplier done,String what)throws Exception{
        long until=SystemClock.elapsedRealtime()+240000;
        while(!done.getAsBoolean()){
            if(d.failure!=null||SystemClock.elapsedRealtime()>until)throw new AssertionError(what+" "+d.failure+" frames="+d.frames);
            Thread.sleep(150);
        }
    }
    Bitmap read()throws Exception{
        Bitmap image=Bitmap.createBitmap(d.screen.getWidth(),d.screen.getHeight(),Bitmap.Config.ARGB_8888);
        CountDownLatch latch=new CountDownLatch(1);
        int[] status={-1};
        PixelCopy.request(d.screen,image,r->{status[0]=r;latch.countDown();},new Handler(Looper.getMainLooper()));
        if(!latch.await(30,TimeUnit.SECONDS)||status[0]!=PixelCopy.SUCCESS)throw new AssertionError("PixelCopy "+status[0]);
        return image;
    }
    int dark(Bitmap b,Rect v){
        int count=0;
        for(int y=155;y<195;y++)for(int x=125;x<206;x++){
            int p=b.getPixel(v.left+x*v.width()/480,v.top+y*v.height()/320);
            if(Color.red(p)<175)count++;
        }
        return count;
    }
    public void onStart(){
        Bundle result=new Bundle();
        try{
            if(!GuestSession.bench()||Build.VERSION.SDK_INT!=35||!"userdebug".equals(Build.TYPE))throw new AssertionError("AVD only");
            Intent i=new Intent(Intent.ACTION_MAIN).setClassName("org.magicswitch","org.magicswitch.Desktop")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            d=(Desktop)startActivitySync(i);
            runOnMainSync(d::startDesktop);
            report("DESKTOP_OPEN");
            await(()->d.frames>=3&&d.colors>30000,"frame");
            report("WESTON_FRAMES "+d.frames);
            Rect r;
            synchronized(d.viewport){r=new Rect(d.viewport);}
            // The desktop background arrives before the editor maps. Wait for its empty white field.
            int before=dark(read(),r);
            long limit=SystemClock.elapsedRealtime()+90000;
            while(before>10 && SystemClock.elapsedRealtime()<limit){
                Thread.sleep(500);
                before=dark(read(),r);
            }
            if(before>10)throw new AssertionError("Editor did not map "+before);
            report("EDITOR_READY");
            Thread.sleep(2500);
            runOnMainSync(()->{
                long t=SystemClock.uptimeMillis();
                for(int action:new int[]{0,1}){
                    MotionEvent e=MotionEvent.obtain(t,t,action,r.left+240*r.width()/480f,r.top+175*r.height()/320f,0);
                    d.screen.dispatchTouchEvent(e);e.recycle();
                }
            });
            await(()->d.sequence>=2,"touch");
            Thread.sleep(900);
            before=dark(read(),r);
            if(before>10)throw new AssertionError("Pointer overlaps keyboard sample");
            runOnMainSync(()->{d.input.setText("magic");d.submit();});
            await(()->d.sequence>=12,"keyboard");
            int f=d.frames;
            await(()->d.frames>=f+5,"present");
            int after=dark(read(),r);
            report("PIXEL_COPY dark before="+before+" after="+after+" input="+d.sequence);
            if(after<=before+100)throw new AssertionError("missing text on Surface");
            report("SURFACE_INPUT_PASS");
            Thread.sleep(5000);
            runOnMainSync(()->d.current.stop());
            await(()->!Desktop.active.get(),"stop");
            result.putString("stream","DESKTOP_PASS\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){
            if(d!=null&&d.current!=null)d.current.stop();
            result.putString("stream",android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
