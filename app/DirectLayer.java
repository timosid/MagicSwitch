package org.magicswitch;

import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Looper;
import android.view.*;
import android.window.InputTransferToken;

// API 35. A buffer layer and its own input channel, scoped to the foreground window.
final class DirectLayer implements AutoCloseable {
    private final WindowManager wm;
    private final SurfaceControl control;
    private boolean registered;
    private Surface surface;
    private final int width;
    private final SurfaceControlInputReceiver receiver;

    DirectLayer(WindowManager wm,View owner,int width,SurfaceControlInputReceiver receiver){
        this.wm=wm;
        this.width=width;
        this.receiver=receiver;
        AttachedSurfaceControl parent=owner.getRootSurfaceControl();
        if(parent==null)throw new IllegalStateException("missing parent");
        InputTransferToken token=parent.getInputTransferToken();
        if(token==null)throw new IllegalStateException("missing token");
        control=new SurfaceControl.Builder().setName("MagicSwitch-XFCE")
            .setFormat(PixelFormat.RGBA_8888).setOpaque(true).setHidden(true)
            .setBufferSize(width,480).build();
        try{
            try(SurfaceControl.Transaction t=parent.buildReparentTransaction(control)){
                if(t==null)throw new IllegalStateException("missing transaction");
                t.setLayer(control,1).setCrop(control,new Rect(0,0,width,480)).apply();
            }
            surface=new Surface(control);
            wm.registerUnbatchedSurfaceControlInputReceiver(token,control,Looper.getMainLooper(),this.receiver);
            registered=true;
        }catch(RuntimeException e){close();throw e;}
    }
    Surface surface(){return surface;}
    void place(View area){
        int[] location=new int[2];
        area.getLocationInWindow(location);
        float scale=Math.min(area.getWidth()/(float)width,area.getHeight()/480f);
        try(SurfaceControl.Transaction t=new SurfaceControl.Transaction()){
            t.setPosition(control,location[0]+(area.getWidth()-width*scale)/2,
                          location[1]+(area.getHeight()-480*scale)/2)
                .setScale(control,scale,scale).setVisibility(control,true).apply();
        }
    }
    public void close(){
        try{
            if(registered)wm.unregisterSurfaceControlInputReceiver(control);
        }catch(RuntimeException e){android.util.Log.w("MSDisplay","unregister",e);}
        registered=false;
        if(surface!=null)surface.release();
        try(SurfaceControl.Transaction t=new SurfaceControl.Transaction()){
            if(control.isValid())t.setVisibility(control,false).reparent(control,null).apply();
        }finally{control.release();}
    }
}
