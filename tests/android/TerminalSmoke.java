package org.magicswitch;

import android.app.*;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.math.BigInteger;

/** Dedicated, disposable userdebug AVD only. No shell command is sent to Android. */
public class TerminalSmoke extends Instrumentation {
    public void onCreate(Bundle b){super.onCreate(b);start();}
    void report(String s){Bundle b=new Bundle();b.putString("stream",s+"\n");sendStatus(1,b);}
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    GuestSession session=GuestSession.INSTANCE;
    void expect(String marker,long seconds)throws Exception{
        long end=SystemClock.elapsedRealtime()+seconds*1000;
        while(SystemClock.elapsedRealtime()<end){
            if(session.text().contains(marker))return;
            if(!session.active())break;
            Thread.sleep(250);
        }
        throw new AssertionError("Missing "+marker+"\n"+session.text());
    }
    void prepare()throws Exception{
        File dir=getTargetContext().getFilesDir();
        Path tree=Rootfs.tree(dir,0,false);
        if(!Files.exists(tree)){
            if(!new File(dir,"0.tgz").isFile())try(InputStream in=getContext().getAssets().open("fixture.tgz")){
                Images.store(dir,in,s->{});
            }
            report("Debian verified");
            report("Rootfs "+Rootfs.install(dir,0,s->{if(s.endsWith("000"))report(s);}));
        }
        Path helper=tree.resolve("ms-translate");
        if(!Files.exists(helper)){
            Path tmp=Files.createTempFile(dir.toPath(),"translate",".part");
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new DigestInputStream(getContext().getAssets().open("translate.bin"),digest);
                OutputStream out=Files.newOutputStream(tmp)){
                byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);
            }
            check(String.format("%064x",new BigInteger(1,digest.digest())).equals("d4aa1c68da16ec83de7517aaa976f536b8a0eb0b14aea7f3ff1f093a7ebbcb4e"),"translator sha");
            check(tmp.toFile().setExecutable(true,true),"mode");
            Files.move(tmp,helper);
        }
    }
    public void onStart(){
        Bundle result=new Bundle();
        try{
            check(GuestSession.bench() && Build.VERSION.SDK_INT==35 && Build.TYPE.equals("userdebug"),"dedicated AVD required");
            prepare();
            Intent intent=new Intent(Intent.ACTION_MAIN).setClassName("org.magicswitch","org.magicswitch.Terminal")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Terminal terminal=(Terminal)startActivitySync(intent);
            report("TERMINAL_OPEN");
            runOnMainSync(terminal::startGuest);
            expect("MS_SHELL_READY",365);
            report("SHELL_READY");
            session.send("test -t 0 && test -t 1 && test -t 2 && echo PTY_$((20+22))");
            expect("PTY_42",30);
            session.send("/ms-translate /usr/bin/stty size");
            expect("24 80",60);
            session.keys("echo RAW_$((4");
            session.keys("0+2))\r");
            expect("RAW_42",30);
            session.keys("echo UNFINISHED");
            session.keys("\003");
            Thread.sleep(500);
            session.send("echo INTERRUPT_$((41+1))");
            expect("INTERRUPT_42",30);
            check(!session.text().contains("\nUNFINISHED"),"Ctrl+C");
            try{session.send("я".repeat(2050));throw new AssertionError("overlong");}catch(IOException expected){}

            try{session.start(terminal);throw new AssertionError("duplicate launch");}catch(IOException expected){}
            runOnMainSync(()->{
                terminal.input.setText(". /etc/os-release; echo OS=$ID-$VERSION_ID; echo 42 > /tmp/answer; read x < /tmp/answer; echo RESULT=$x");
                terminal.sendLine();
            });
            expect("RESULT=42",60);
            expect("OS=debian-13",15);
            session.send("if test ! -e /data && test ! -e /proc/self && test ! -e /dev/block; then echo ISOLATION_$x; fi");
            expect("ISOLATION_42",30);
            session.send("/ms-translate /usr/bin/dpkg --print-architecture");
            expect("arm64",90);
            session.send("/ms-translate /usr/bin/uname -m");
            expect("aarch64",90);
            session.send("if (echo hi > /etc/ms-test) 2>/tmp/errors; then echo BAD; else echo RO_$x; fi");
            expect("RO_42",30);
            String token="ms-test-"+Long.toHexString(System.nanoTime());
            session.send("test \"$HOME\" = /home && echo $x > ~/"+token+" && echo SAVED_$x");
            expect("SAVED_42",30);
            report(session.text());
            session.stop();
            for(int i=0;i<100 && session.active();i++)Thread.sleep(200);
            check(!session.active()&&session.state()==Images.State.READY,"stop");
            report("TERMINAL_OPEN_2");
            runOnMainSync(terminal::startGuest);
            expect("MS_SHELL_READY",365);
            session.send("read y < ~/"+token+" && test ! -e /tmp/answer && echo RESTORED_$y");
            expect("RESTORED_42",30);
            session.send("/ms-translate /usr/bin/rm ~/"+token+" && echo CLEAN_$y");
            expect("CLEAN_42",60);
            report(session.text());
            session.stop();
            for(int i=0;i<100 && session.active();i++)Thread.sleep(200);
            check(!session.active()&&session.state()==Images.State.READY,"second stop");
            result.putString("stream","TERMINAL_PASS\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable t){
            result.putString("stream",android.util.Log.getStackTraceString(t)+"\n"+session.text());
            session.stop();
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
