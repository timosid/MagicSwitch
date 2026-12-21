package org.magicswitch;

import android.graphics.Rect;
import android.opengl.*;
import android.view.Surface;
import java.nio.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

// Sole owner is the service frame thread. No GPU device or driver fd enters Debian.
final class GpuDisplay implements AutoCloseable {
    private EGLDisplay display=EGL_NO_DISPLAY;
    private EGLContext context=EGL_NO_CONTEXT;
    private EGLSurface window=EGL_NO_SURFACE;
    private int generation=-1;
    private final ByteBuffer data;
    private final FloatBuffer quad;
    private final int width;
    String renderer;
    GpuDisplay(int width){
        this.width=width;
        data=ByteBuffer.allocateDirect(width*480*4);
        quad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).rewind();
    }
    private static void check(boolean ok){
        if(!ok)throw new IllegalStateException("EGL "+eglGetError());
    }
    private static int shader(int type,String source){
        int id=glCreateShader(type);
        glShaderSource(id,source);glCompileShader(id);
        int[] state=new int[1];
        glGetShaderiv(id,GL_COMPILE_STATUS,state,0);
        if(state[0]==0)throw new IllegalStateException(glGetShaderInfoLog(id));
        return id;
    }
    private void open(Surface surface){
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
        check(eglInitialize(display,null,0,null,0));
        EGLConfig[] configs=new EGLConfig[1];
        int[] n=new int[1];
        int[] cfg={EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
            EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};
        check(eglChooseConfig(display,cfg,0,configs,0,1,n,0)&&n[0]>0);
        context=eglCreateContext(display,configs[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
        check(context!=EGL_NO_CONTEXT);
        window=eglCreateWindowSurface(display,configs[0],surface,new int[]{EGL_NONE},0);
        check(window!=EGL_NO_SURFACE&&eglMakeCurrent(display,window,window,context));
        int program=glCreateProgram();
        glAttachShader(program,shader(GL_VERTEX_SHADER,"attribute vec2 p; varying vec2 uv; void main(){gl_Position=vec4(p,0.,1.);uv=p*vec2(.5,-.5)+.5;}"));
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,"precision mediump float; varying vec2 uv; uniform sampler2D tex; void main(){gl_FragColor=vec4(texture2D(tex,uv).bgr,1.);}"));
        glBindAttribLocation(program,0,"p");glLinkProgram(program);
        glGetProgramiv(program,GL_LINK_STATUS,n,0);check(n[0]!=0);
        glUseProgram(program);glEnableVertexAttribArray(0);
        glVertexAttribPointer(0,2,GL_FLOAT,false,0,quad);
        glGenTextures(1,n,0);glBindTexture(GL_TEXTURE_2D,n[0]);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,width,480,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        renderer=glGetString(GL_RENDERER);

    }
    void present(Surface surface,byte[] raw,Rect viewport,int epoch){
        if(epoch!=generation){close();open(surface);generation=epoch;}
        int[] size=new int[2];
        check(eglQuerySurface(display,window,EGL_WIDTH,size,0)&&eglQuerySurface(display,window,EGL_HEIGHT,size,1));
        int w=Math.min(size[0],size[1]*width/480),h=w*480/width,x=(size[0]-w)/2,y=(size[1]-h)/2;
        data.clear();data.put(raw);data.flip();
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,width,480,GL_RGBA,GL_UNSIGNED_BYTE,data);
        glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
        glViewport(x,size[1]-y-h,w,h);glDrawArrays(GL_TRIANGLE_STRIP,0,4);
        check(glGetError()==GL_NO_ERROR&&eglSwapBuffers(display,window));
        synchronized(viewport){viewport.set(x,y,x+w,y+h);}
    }
    public void close(){
        if(display==EGL_NO_DISPLAY)return;
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
        if(window!=EGL_NO_SURFACE)eglDestroySurface(display,window);
        if(context!=EGL_NO_CONTEXT)eglDestroyContext(display,context);
        eglTerminate(display);eglReleaseThread();
        display=EGL_NO_DISPLAY;window=EGL_NO_SURFACE;context=EGL_NO_CONTEXT;generation=-1;
    }
}
