package org.magicswitch.probe;

import android.app.*;
import android.content.Intent;
import android.graphics.Color;
import android.os.*;
import android.system.Os;
import android.system.StructStat;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.JSONObject;

public final class Probe extends Activity {
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private final Map<String,String> report=new LinkedHashMap<>();
    private TextView status,details,profile;
    private Button start,save;
    private volatile java.lang.Process child;
    private volatile boolean closed;
    private byte[] export;

    private int px(int dp){return Math.round(dp*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size,int color){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setPadding(0,px(7),0,px(7));return v;
    }
    private Button button(String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setEnabled(false);
        b.setFilterTouchesWhenObscured(true);b.setOnClickListener(v->action.run());return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null)export=state.getByteArray("export");
        ScrollView scroll=new ScrollView(this);scroll.setFitsSystemWindows(true);scroll.setBackgroundColor(Color.BLACK);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(20),px(36),px(20),px(48));scroll.addView(page);setContentView(scroll);
        page.addView(label("MagicSwitch  /  Root Probe",24,Color.WHITE));
        page.addView(label("0.5.3 r4   ·   "+Build.MANUFACTURER+" "+Build.MODEL+"   ·   Android "+Build.VERSION.RELEASE,15,0xffb7c9da));
        status=label("Чтение параметров без root…",18,0xff70e5ce);page.addView(status);
        profile=label("",15,0xffffce8a);page.addView(profile);
        page.addView(label("Только диагностика. Запуск ОС отсутствует. Проверка не гарантирует следующую загрузку телефона.",15,0xffccdaeb));
        start=button("Проверить изоляцию через su",this::confirm);page.addView(start);
        save=button("Экспорт JSON",()->{
            export=new JSONObject(report).toString().getBytes(StandardCharsets.UTF_8);
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE,"MagicSwitch-Probe.json"),7);
        });page.addView(save);
        details=label("",15,0xffc7d7e8);details.setTextIsSelectable(true);page.addView(details);
        run(false);
    }
    private void confirm(){
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Один запрос root")
          .setMessage("Разрешайте только этому APK через установленный менеджер, например ReSukiSU. Если доступно, выберите разовое разрешение. Проверим пустой chroot, пространства имён, сброс прав, seccomp и завершение собственного тестового процесса через канал. Без монтирования и запуска гостя. Риск ошибок ядра остаётся.")
          .setNegativeButton("Отмена",null).setPositiveButton("Запросить su",(dialog,which)->run(true)).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private String execute(Map<String,String> diagnostics,int seconds,String... args)throws Exception{
        if(closed)throw new InterruptedIOException();
        if(diagnostics!=null)diagnostics.put("step","SU_START");
        java.lang.Process p=new ProcessBuilder(args).redirectErrorStream(true).start();
        child=p;
        FutureTask<String> read=new FutureTask<>(()->{
            try(InputStream in=p.getInputStream();ByteArrayOutputStream data=new ByteArrayOutputStream()){
                byte[] buf=new byte[512];int n;
                while((n=in.read(buf))!=-1){
                    if(data.size()+n>4096)throw new IOException("Too much output");
                    data.write(buf,0,n);
                }
                return data.toString("UTF-8");
            }
        });
        try{
            if(closed)throw new InterruptedIOException();
            if(diagnostics!=null)diagnostics.put("step","SU_WAIT");
            p.getOutputStream().close();
            new Thread(read,"probe-output").start();
            if(!p.waitFor(seconds,TimeUnit.SECONDS))throw new TimeoutException();
            if(diagnostics!=null)diagnostics.put("su_exit",Integer.toString(p.exitValue()));
            if(p.exitValue()!=0)throw new SecurityException();
            if(diagnostics!=null)diagnostics.put("step","READ_PROTOCOL");
            return read.get(2,TimeUnit.SECONDS);
        }finally{
            if(p.isAlive())p.destroyForcibly();
            read.cancel(true);child=null;
        }
    }
    private String prop(String key){
        try{
            String v=execute(null,2,"/system/bin/getprop",key).trim();
            if(v.matches("[A-Za-z0-9._ -]{1,48}"))return v;
        }catch(Exception ignored){}
        return "UNKNOWN";
    }
    private static void checkDir(Map<String,String> m,String part,File actual,String fixed,
                                 boolean leaf)throws Exception{
        m.put("storage_check",part);
        StructStat a=Os.lstat(actual.getAbsolutePath()),b=Os.lstat(fixed);
        String decision=Policy.directoryCheck(android.os.Process.myUid(),a.st_uid,a.st_mode,a.st_dev,a.st_ino,
                b.st_uid,b.st_mode,b.st_dev,b.st_ino,leaf);
        if(!"PASS".equals(decision)){
            m.put("storage_check",part+"_"+decision);
            throw new IOException("Storage identity");
        }
    }
    private void preflight(Map<String,String> m)throws Exception{
        m.put("step","CHECK_USER");
        m.put("storage_check","USER_UNSUPPORTED");
        int uid=android.os.Process.myUid();
        if(uid<10000||uid>=20000||getApplicationInfo().uid!=uid)
            throw new IOException("Unsupported UID");
        File data=getDataDir(),files=getFilesDir();
        m.put("storage_check","BAD_LAYOUT");
        String layout=Policy.layout(files.getAbsolutePath());
        m.put("files_layout",layout);
        if("UNRECOGNIZED".equals(layout)||!data.equals(files.getParentFile()))
            throw new IOException("Unexpected app layout");
        // Canonical strings may differ across Android mounts and app sandboxes.
        // Only record the category to diagnose older revisions. It grants no access.
        try{m.put("canonical_layout",Policy.layout(files.getCanonicalPath()));}
        catch(IOException|SecurityException ignored){m.put("canonical_layout","UNAVAILABLE");}
        checkDir(m,"APP",data,Policy.APP,false);
        checkDir(m,"FILES",files,Policy.APP+"/files",false);
        m.put("step","DIRECTORY");
        m.put("storage_check","CREATE_LEAF");
        File dir=new File(files,"probe-empty");
        if(!dir.exists())Os.mkdir(dir.getPath(),0700);
        checkDir(m,"LEAF",dir,Policy.APP+"/files/probe-empty",true);
        String[] entries=dir.list();
        if(entries==null||entries.length!=0){
            m.put("storage_check",entries==null?"LEAF_UNREADABLE":"LEAF_NOT_EMPTY");
            throw new IOException("Not empty");
        }
        m.put("storage_check","PASS");
    }
    @Override public void dump(String prefix,FileDescriptor fd,PrintWriter writer,String[] args){
        if(args!=null&&args.length==1&&"ms-preflight".equals(args[0])){
            // Only bounded status values. No paths, hardware identifiers or su output.
            for(String key:new String[]{"revision","files_layout","canonical_layout","storage_check","step","root","result"})
                writer.println("MS_PREFLIGHT "+key+"="+report.getOrDefault(key,"PENDING"));
            return;
        }
        super.dump(prefix,fd,writer,args);
    }
    private void run(boolean root){
        if(!BUSY.compareAndSet(false,true)){
            status.setText("Проверка ещё выполняется. Откройте приложение позже.");return;
        }
        start.setEnabled(false);save.setEnabled(false);
        if(root){status.setText("Ожидание su и проверка…");details.setText("");profile.setVisibility(View.GONE);}
        new Thread(()->{
            Map<String,String> m=new LinkedHashMap<>();
            m.put("version","0.5.3");m.put("revision","4");m.put("device",Build.MANUFACTURER+" "+Build.MODEL);
            m.put("api",""+Build.VERSION.SDK_INT);m.put("abi",Build.SUPPORTED_ABIS[0]);
            m.put("soc",prop("ro.soc.model"));
            m.put("profile",AliNx1.match(Build.MANUFACTURER,Build.MODEL,m.get("abi"),m.get("soc"),Build.VERSION.SDK_INT));
            m.put("kernel",System.getProperty("os.version","UNKNOWN"));
            for(String key:Policy.BOOT)m.put(key,prop(key));
            m.put("guest","NOT_INCLUDED");m.put("root","NOT_REQUESTED");
            try{
                preflight(m);
                m.put("step","CHECK_HELPER");
                String cmd=Policy.command(getApplicationInfo().nativeLibraryDir);
                m.put("helper_check","PASS");
                if(root){
                    File su=new File("/system/bin/su");
                    boolean visible=su.canExecute();
                    m.put("system_su",visible?"EXECUTABLE":"NOT_VISIBLE_OR_DENIED");
                    String raw=execute(m,45,visible?su.getPath():"su","-c",cmd);
                    m.put("step","PARSE_PROTOCOL");
                    m.putAll(Policy.parse(raw));m.put("root","CONFIRMED");m.put("step","COMPLETE");
                }else m.put("step","READY");
            }catch(TimeoutException e){m.put("root","TIMEOUT");}
            catch(SecurityException e){m.put("root","DENIED_OR_FAILED");}
            catch(IllegalArgumentException|ExecutionException e){
                m.put("root","CHECK_HELPER".equals(m.get("step"))?"HELPER_PATH_ERROR":"INVALID_RESPONSE");
            }
            catch(Exception e){
                m.put("root",Policy.failure(m.get("step"),e));
                if(e instanceof android.system.ErrnoException)
                    m.put("errno",Integer.toString(((android.system.ErrnoException)e).errno));
            }
            finally{
                Policy.capabilities(m);
                String reason=AliNx1.describe(m);
                m.put("supervision",Policy.supervision(m));
                m.put("launch","DISABLED");
                if(root){
                    List<String> failed=new ArrayList<>();
                    for(String k:Policy.REQUIRED)if(!"PASS".equals(m.get(k)))failed.add(k);
                    m.put("unconfirmed_checks",failed.isEmpty()?"NONE":String.join(", ",failed));
                }
                boolean ready="PASS".equals(m.get("storage_check"))&&"PASS".equals(m.get("helper_check"));
                m.put("result",!ready?"BLOCKED":root?Policy.assess(m):"NOT_TESTED");
                BUSY.set(false);
                runOnUiThread(()->{
                    if(closed)return;
                    report.clear();report.putAll(m);
                    StringBuilder t=new StringBuilder();
                    m.forEach((k,v)->t.append(k).append("   ").append(v).append("\n"));
                    details.setText(t.toString());
                    String detail=reason;
                    if("CONFIRMED".equals(m.get("root"))){
                        detail=("PASS".equals(m.get("chroot"))?"Пустой chroot работает. ":"Пустой chroot не подтверждён. ")+
                            ("ONE_CHILD_CONFIRMED".equals(m.get("supervision"))?
                                "Выход тестового процесса подтверждён через pidfd.":"Проверка pidfd не пройдена.")+
                            (reason.isEmpty()?"":"\n"+reason);
                    }
                    profile.setText(detail);profile.setVisibility(detail.isEmpty()?View.GONE:View.VISIBLE);
                    status.setText(!ready?"Подготовка остановлена · "+m.get("root"):
                        !root?"Каталог проверен · root не запрашивался":m.get("result").equals("BLOCKED")?
                        (m.containsKey("uid")?"Строгая изоляция не подтверждена":"Проверка остановлена · "+m.get("root")):"Проверки пройдены · только диагностика");
                    start.setEnabled(ready);save.setEnabled(true);
                });
            }
        },"root-probe").start();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);state.putByteArray("export",export);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=7||result!=RESULT_OK||data==null||data.getData()==null||export==null||
            !"content".equals(data.getData().getScheme()))return;
        try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
            if(out==null)throw new IOException();
            out.write(export);Toast.makeText(this,"JSON сохранён",Toast.LENGTH_SHORT).show();
        }catch(Exception e){Toast.makeText(this,"Ошибка экспорта",Toast.LENGTH_LONG).show();}
        finally{export=null;}
    }
    @Override protected void onDestroy(){
        closed=true;java.lang.Process p=child;if(p!=null&&p.isAlive())p.destroyForcibly();super.onDestroy();
    }
}
