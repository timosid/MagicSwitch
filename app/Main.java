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
  jobs.execute(()->{File part=new File(getFilesDir(),"incoming.part");if(part.exists()&&!part.delete())show("Cleanup failed");});
  home();
 }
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
  for(String key:new String[]{"ro.treble.enabled","ro.vndk.version","ro.soc.model"}){
   try(BufferedReader r=new BufferedReader(new InputStreamReader(new ProcessBuilder("/system/bin/getprop",key).start().getInputStream()))){
    String value=r.readLine();m.put(key,value==null||value.isEmpty()?"UNKNOWN":value);
   }catch(Exception e){m.put(key,"UNKNOWN");}
  }
  for(String path:new String[]{"/sys/fs/selinux/enforce","/proc/filesystems","/sys/class/kgsl/kgsl-3d0/gpu_model"}){
   try(BufferedReader r=new BufferedReader(new FileReader(path))){StringBuilder s=new StringBuilder();String l;while((l=r.readLine())!=null)s.append(l.replace("nodev","").trim()).append(" ");m.put(path,s.toString());}
   catch(Exception e){m.put(path,"UNKNOWN");}
  }
  m.put("Root","UNKNOWN");m.put("Linux CLI",Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a")?"REQUIRES_DEVICE_TEST":"UNSUPPORTED");
  for(String name:new String[]{"Linux GUI","Linux GPU","Independent session","Android GSI","iOS Experimental"})m.put(name,"UNKNOWN");
  json=new JSONObject(m).toString();StringBuilder t=new StringBuilder();m.forEach((k,v)->t.append(k+"   "+v+"\n"));txt=t.toString();
  row(Build.MODEL+"   /   Android "+Build.VERSION.RELEASE+"\n"+(mem.availMem>>20)+" MiB RAM свободно",20,0xffffffff);
  status=row("Только архивы • без запуска и root",15,0xffafbbcf);
  row("Linux   /   ARM64",21,0xffffffff);
  for(int i=0;i<2;i++){
   int id=i;File file=new File(getFilesDir(),i+".tgz");
   if(file.isFile())action(Images.names[i]+"   ✓   Удалить",()->new AlertDialog.Builder(this).setMessage("Удалить архив?").setNegativeButton("Нет",null).setPositiveButton("Да",(d,w)->{if(file.delete())home();else show("Delete failed");}).show());
   else action("↓   "+Images.names[i]+"   ·   ≈30 MB",()->load(id,null));
  }
  action("＋   Импорт .tar.gz из каталога выше",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1));
  action("Экспорт   /   JSON",()->save(true));action("Экспорт   /   TXT",()->save(false));
  action("Обновить диагностику",this::home);row(txt,15,0xffccd7e9);
 }
 void show(String s){runOnUiThread(()->{if(!isDestroyed()){home();status.setText(s);}});}
 void load(int id,android.net.Uri uri){
  status.setText("Проверка условий…");
  jobs.execute(()->{
   try{
    int level=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    if(level<20||getSystemService(PowerManager.class).getCurrentThermalStatus()>=3)throw new IOException("Battery / thermal");
    InputStream input;
    if(uri!=null)input=getContentResolver().openInputStream(uri);
    else{URLConnection c=new URL(Images.urls[id]).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(30000);input=c.getInputStream();}
    try(InputStream stream=input){Images.store(getFilesDir(),stream,s->runOnUiThread(()->{if(!isDestroyed()){if(s.contains("✓"))home();status.setText(s);}}));}
   }catch(Exception e){show("ERROR · "+e.getClass().getSimpleName()+" "+e.getMessage());}
  });
 }
 void save(boolean j){export=j?json:txt;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(j?"application/json":"text/plain").putExtra(Intent.EXTRA_TITLE,j?"MagicSwitch.json":"MagicSwitch.txt"),2);}
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme()))return;
  if(request==1)load(-1,data.getData());
  else try(OutputStream o=getContentResolver().openOutputStream(data.getData())){o.write(export.getBytes("UTF-8"));status.setText("✓");}catch(Exception e){status.setText("Export failed");}
 }
}
