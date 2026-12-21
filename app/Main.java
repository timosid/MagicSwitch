package org.magicswitch;
import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import android.graphics.drawable.*;
import java.util.*;
import java.io.*;
import java.net.*;
import org.json.JSONObject;
public class Main extends Activity {
 LinearLayout box;
 TextView status;
 String json,txt,export;
 static volatile String message="Debian CLI • экспериментальный chroot";
 static volatile Map<String,String> properties=Collections.emptyMap();
 static void readProperties(){
  Map<String,String> values=new LinkedHashMap<>();
  for(String key:new String[]{"ro.treble.enabled","ro.vndk.version","ro.soc.model"}){
   String value=null;
   java.lang.Process child=null;
   try{
    child=new ProcessBuilder("/system/bin/getprop",key).start();
    if(child.waitFor(2,java.util.concurrent.TimeUnit.SECONDS) && child.exitValue()==0){
     try(BufferedReader r=new BufferedReader(new InputStreamReader(child.getInputStream()))){
      value=r.readLine();
     }
    }
   }catch(IOException ignored){}
   catch(InterruptedException e){Thread.currentThread().interrupt();}
   finally{if(child!=null && child.isAlive())child.destroyForcibly();}
   values.put(key,value==null||value.isEmpty()?"UNKNOWN":value);
  }
  properties=values;
 }
 static boolean busy;
 static java.lang.ref.WeakReference<Main> active=new java.lang.ref.WeakReference<>(null);
 static final Handler ui=new Handler(Looper.getMainLooper());
 interface Operation {String run() throws Exception;}
 static void progress(String text){
  message=text;
  ui.post(()->{Main m=active.get();if(m!=null && !m.isDestroyed())m.status.setText(text);});
 }
 void task(String start,Operation op){
  if(busy || Desktop.active.get() || GuestSession.INSTANCE.active()){Toast.makeText(this,"Операция уже выполняется",Toast.LENGTH_SHORT).show();return;}
  busy=true;
  progress(start);
  jobs.execute(()->{
   try{message=op.run();}
   catch(Exception e){message="ERROR · "+e.getClass().getSimpleName()+" "+e.getMessage();}
   ui.post(()->{busy=false;Main m=active.get();if(m!=null&&!m.isDestroyed())m.home();});
  });
 }
 static final java.util.concurrent.ExecutorService jobs=java.util.concurrent.Executors.newSingleThreadExecutor();
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 TextView row(String s,int size,int color){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
  t.setPadding(dp(18),dp(15),dp(18),dp(15));
  GradientDrawable bg=new GradientDrawable();bg.setColor(0xff141820);bg.setCornerRadius(dp(20));t.setBackground(bg);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(10);box.addView(t,p);return t;
 }
 void action(String label,Runnable r){row(label,17,0xff80efd5).setOnClickListener(v->r.run());}
 public void onCreate(Bundle b){
  super.onCreate(b);
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff000000);scroll.setFitsSystemWindows(true);
  box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),dp(38),dp(16),dp(48));scroll.addView(box);setContentView(scroll);
  active=new java.lang.ref.WeakReference<>(this);
  if(!busy && !GuestSession.INSTANCE.active())task("Проверка хранилища…",()->{
   File dir=getFilesDir();
   Gsi.recover(dir);
   java.nio.file.Files.deleteIfExists(new File(dir,"incoming.part").toPath());
   for(int i=0;i<Images.names.length;i++)Rootfs.remove(dir,i,true);
   readProperties();
   return "Debian CLI • экспериментальный chroot";
  });
  if(b!=null)export=b.getString("export");
  home();
 }
 protected void onResume(){super.onResume();if(box!=null && !busy)home();}
 void home(){
  box.removeAllViews();row("MagicSwitch",30,0xffffffff);
  ActivityManager am=getSystemService(ActivityManager.class);
  ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();am.getMemoryInfo(mem);
  BatteryManager bat=getSystemService(BatteryManager.class);
  Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
  int temp=battery==null?-1:battery.getIntExtra("temperature",-1);
  Map<String,Object> m=new LinkedHashMap<>();
  m.put("Device",Build.MANUFACTURER+" "+Build.MODEL);m.put("Android",Build.VERSION.RELEASE);m.put("Firmware",Build.DISPLAY);
  m.put("ABI",Arrays.toString(Build.SUPPORTED_ABIS));m.put("Kernel",System.getProperty("os.version"));
  m.put("RAM MiB",mem.totalMem>>20);m.put("Available MiB",mem.availMem>>20);m.put("Storage free MiB",getFilesDir().getUsableSpace()>>20);
  m.put("Battery %",bat.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY));
  m.put("Battery °C",temp==-1?"UNKNOWN":String.valueOf(temp/10f));m.put("Thermal status",getSystemService(PowerManager.class).getCurrentThermalStatus());
  m.put("OpenGL ES",am.getDeviceConfigurationInfo().getGlEsVersion());
  for(android.content.pm.FeatureInfo f:getPackageManager().getSystemAvailableFeatures())if("android.hardware.vulkan.version".equals(f.name))m.put("Vulkan",(f.version>>22)+"."+((f.version>>12)&1023));
  m.putAll(properties);
  for(String path:new String[]{"/sys/fs/selinux/enforce","/proc/filesystems","/sys/class/kgsl/kgsl-3d0/gpu_model"}){
   try(BufferedReader r=new BufferedReader(new FileReader(path))){StringBuilder s=new StringBuilder();String l;while((l=r.readLine())!=null)s.append(l.replace("nodev","").trim()).append(" ");m.put(path,s.toString());}
   catch(Exception e){m.put(path,"UNKNOWN");}
  }
  boolean installedDebian=new File(getFilesDir(),"linux-0/usr/bin/dash").isFile();
  m.put("Root","UNKNOWN");m.put("Linux CLI",GuestSession.INSTANCE.state()==Images.State.RUNNING?"PARTIALLY_SUPPORTED":
      GuestSession.supported()?"REQUIRES_DEVICE_TEST":"UNSUPPORTED");
  m.put("Linux CLI mode",GuestSession.bench()?"x86_64 AVD only / qemu-user + chroot":
      GuestSession.supported()?"ARM64 / chroot":"UNSUPPORTED");
  for(String name:new String[]{"Linux GUI","Linux GPU","Independent session","Android GSI","iOS Experimental"})m.put(name,"UNKNOWN");
  m.put("Debian home",new File(getFilesDir(),"home-0").isDirectory()?"PRIVATE · persistent":"NOT_CREATED");
  m.put("Linux GUI","REQUIRES_DEVICE_TEST");
  m.put("Guest isolation",GuestSession.INSTANCE.isolation());
  m.put("Guest session",installedDebian?GuestSession.INSTANCE.state().name():"NOT_INSTALLED");
  GuestProbe.append(m,Build.SUPPORTED_ABIS[0]);
  json=new JSONObject(m).toString();StringBuilder t=new StringBuilder();m.forEach((k,v)->t.append(k+"   "+v+"\n"));txt=t.toString();
  row(Build.MODEL+"   /   Android "+Build.VERSION.RELEASE+"\n"+(mem.availMem>>20)+" MiB RAM свободно",20,0xffffffff);
  status=row(message,15,0xffafbbcf);
  if(GuestSession.supported())action("▣   Weston   /   графический сеанс",()->startActivity(new Intent(this,Desktop.class)));
  if(new File(getFilesDir(),"gui-05").isDirectory())action("Удалить временное окружение Weston",()->new AlertDialog.Builder(this).setMessage("Удалить распакованные файлы Weston? При следующем запуске они восстановятся из APK.")
   .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->task("Удаление…",()->{
    Rootfs.removeTree(getFilesDir().toPath().resolve("gui-05"));return "Weston удалён";
   })).show());
  row("Linux   /   ARM64",21,0xffffffff);
  for(int i=0;i<2;i++){
   int id=i;File file=new File(getFilesDir(),i+".tgz");
   boolean installed=new File(getFilesDir(),"linux-"+id).isDirectory();
   row(Images.names[id]+"   ·   "+(installed?"rootfs распакован":file.isFile()?"архив сохранён":"≈30 MB"),17,0xffccd7e9);
   if(installed && id==0 && GuestSession.supported())action("›_   Терминал Debian",()->startActivity(new Intent(this,Terminal.class)));
   if(id==0 && new File(getFilesDir(),"home-0").isDirectory())
    action("Очистить сохранённый /home…",()->new AlertDialog.Builder(this)
     .setMessage("Удалить все сохранённые файлы Debian в /home? Это необратимо.")
     .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->task("Удаление…",()->{
       Rootfs.clearHome(getFilesDir());return "Файлы /home удалены";
     })).show());
   if(installed)action("Удалить rootfs",()->confirm(id,true));
   else if(file.isFile())action("Распаковать   →   нужно 200 МиБ",()->task("Подготовка…",()->{
    preflight();
    int n=Rootfs.install(getFilesDir(),id,Main::progress);
    return Images.names[id]+" • распаковано записей: "+n;
   }));
   if(file.isFile())action("Удалить архив",()->confirm(id,false));
   else action("↓   Загрузить "+Images.names[id],()->load(id,null));
  }
  action("＋   Импорт .tar.gz из каталога выше",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1));
  row("Android GSI   /   только проверка",21,0xffffffff);
  File image=Gsi.image(getFilesDir());
  if(image.isFile()){
   row("system.img · "+(image.length()>>20)+" МиБ\nABI и загрузка не проверены",16,0xffccd7e9);
   action("Удалить system.img",()->new AlertDialog.Builder(this).setMessage("Удалить копию system.img в MagicSwitch?")
    .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->task("Удаление…",()->{
      java.nio.file.Files.delete(image.toPath());return "Копия system.img удалена";
    })).show());
  }else action("＋   Импорт raw system.img",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
     .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),3));
  action("Экспорт   /   JSON",()->save(true));action("Экспорт   /   TXT",()->save(false));
  action("Обновить диагностику",this::home);row(txt,15,0xffccd7e9);
 }
 void confirm(int id,boolean tree){
  new AlertDialog.Builder(this).setMessage("Удалить "+(tree?"rootfs (сохранённый /home останется)":"архив")+" "+Images.names[id]+"?")
   .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->task("Удаление…",()->{
    if(tree) Rootfs.uninstall(getFilesDir(),id);
    else java.nio.file.Files.deleteIfExists(new File(getFilesDir(),id+".tgz").toPath());
    return "Удалено";
   })).show();
 }
 void preflight()throws IOException{
  int level=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
  if(level<20||getSystemService(PowerManager.class).getCurrentThermalStatus()>=3)throw new IOException("Battery / thermal");
 }
 void load(int id,android.net.Uri uri){
  task("Проверка условий…",()->{
    preflight();
    InputStream input;
    if(uri!=null)input=getContentResolver().openInputStream(uri);
    else{URLConnection c=new URL(Images.urls[id]).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(30000);input=c.getInputStream();}
    try(InputStream stream=input){Images.store(getFilesDir(),stream,Main::progress);}
    return message;
  });
 }
 protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("export",export);}
 void save(boolean j){export=j?json:txt;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(j?"application/json":"text/plain").putExtra(Intent.EXTRA_TITLE,j?"MagicSwitch.json":"MagicSwitch.txt"),2);}
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme()))return;
  if(request==1)load(-1,data.getData());
  else if(request==3){
   EditText hash=new EditText(this);
   hash.setHint("SHA-256");hash.setSingleLine(true);
   new AlertDialog.Builder(this).setTitle("Проверить system.img")
    .setMessage("Вставьте SHA-256 исходного raw-образа от поставщика. Лимит 8 ГиБ. Проверяются сумма и заголовок ext или EROFS. Запуск недоступен.")
    .setView(hash).setNegativeButton("Отмена",null).setPositiveButton("Импорт",(dialog,which)->{
     String expected=hash.getText().toString().trim();
     task("Проверка образа…",()->{
      preflight();
      try(InputStream in=getContentResolver().openInputStream(data.getData())){
       if(in==null)throw new IOException("Документ недоступен");
       return Gsi.store(getFilesDir(),in,expected,getFilesDir()::getUsableSpace,Main::progress);
      }
     });
    }).show();
  }
  else try(OutputStream o=getContentResolver().openOutputStream(data.getData())){o.write(export.getBytes("UTF-8"));status.setText("✓");}catch(Exception e){status.setText("Export failed");}
 }
}
