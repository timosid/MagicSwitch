package org.magicswitch;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.nio.file.*;
import org.json.JSONObject;

/** Run only on a fresh API 35 AVD. Test fixtures never enter the product APK. */
public class Smoke extends Instrumentation {
    public void onCreate(Bundle b) { super.onCreate(b); start(); }
    void check(boolean ok,String message){ if(!ok) throw new AssertionError(message); }
    void report(String s){
        Bundle b=new Bundle();b.putString("stream",s+"\n");sendStatus(1,b);
    }
    public void onStart(){
        Bundle result=new Bundle();
        try {
            check(Build.VERSION.SDK_INT==35,"API 35 required");
            Intent intent=new Intent(Intent.ACTION_MAIN).setClassName("org.magicswitch","org.magicswitch.Main")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Main main=(Main)startActivitySync(intent);
            waitForIdleSync();
            JSONObject report=new JSONObject(main.json);
            check(report.getString("Android").equals("15") && main.txt.contains("Available MiB"),"probe");
            check(report.getLong("RAM MiB")>0 && report.has("Linux CLI"),"matrix");
            check(report.getString("GSI runtime").equals("UNSUPPORTED") &&
                  report.getString("iOS hardware bridge").equals("UNSUPPORTED"),"guest matrix");
            report("ACTIVITY_PASS API 35 "+Build.SUPPORTED_ABIS[0]);
            Path scratch=Files.createTempDirectory(getTargetContext().getFilesDir().toPath(),"smoke-");
            File dir=scratch.toFile();
            try(InputStream input=getContext().getAssets().open("fixture.tgz")){
                Images.store(dir,input,s->{});
            }
            report("IMPORT_PASS");
            int count=Rootfs.install(dir,0,s->{if(s.endsWith("000"))report(s);});
            Path tree=Rootfs.tree(dir,0,false);
            check(count==3268 && Files.isRegularFile(tree.resolve("bin/sh")),"installed shell");
            check(Files.readAllLines(tree.resolve("etc/os-release")).contains("ID=debian"),"os-release");
            Path bin=tree.resolve("usr/bin");
            check(java.util.Arrays.equals(Files.readAllBytes(bin.resolve("perl")),
                 Files.readAllBytes(bin.resolve("perl5.40.1"))),"hard link content");
            report("ROOTFS_PASS "+count);
            Rootfs.uninstall(dir,0);
            check(!Files.exists(tree) && Files.exists(scratch.resolve("0.tgz")),"cleanup");
            Files.delete(scratch.resolve("0.tgz"));Files.delete(scratch);
            result.putString("stream","ANDROID_PASS\n");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable t) {
            result.putString("stream",android.util.Log.getStackTraceString(t));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
