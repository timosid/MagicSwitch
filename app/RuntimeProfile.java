package org.magicswitch;
import android.content.Intent;
import java.io.File;
import java.util.Map;

final class RuntimeProfile {
 static final String TITLE="Debian CLI • экспериментальный chroot";
 static boolean active(){return Desktop.active.get() || GuestSession.INSTANCE.active();}
 static void report(Main a,Map<String,Object> m){
  boolean installedDebian=new File(a.getFilesDir(),"linux-0/usr/bin/dash").isFile();
  m.put("Root","UNKNOWN");m.put("Linux CLI",GuestSession.INSTANCE.state()==Images.State.RUNNING?"PARTIALLY_SUPPORTED":
      GuestSession.supported()?"REQUIRES_DEVICE_TEST":"UNSUPPORTED");
  m.put("Linux CLI mode",GuestSession.bench()?"x86_64 AVD only / qemu-user + chroot":
      GuestSession.supported()?"ARM64 / chroot":"UNSUPPORTED");
  for(String name:new String[]{"Linux GUI","Linux GPU","Independent session","Android GSI","iOS Experimental"})m.put(name,"UNKNOWN");
  m.put("Debian home",new File(a.getFilesDir(),"home-0").isDirectory()?"PRIVATE · persistent":"NOT_CREATED");
  m.put("Linux GUI","REQUIRES_DEVICE_TEST");
  m.put("Guest isolation",GuestSession.INSTANCE.isolation());
  m.put("Guest session",installedDebian?GuestSession.INSTANCE.state().name():"NOT_INSTALLED");
 }
 static void graphics(Main a){
  if("org.magicswitch.local".equals(a.getPackageName()))
   a.action("Debian   /   UID 0  ·  сеть и APT",()->a.startActivity(new Intent(a,Terminal.class).putExtra("admin",true)));
  if("org.magicswitch.local".equals(a.getPackageName()))
   a.action("XFCE   /   Debian + Weston",()->a.startActivity(new Intent(a,Desktop.class).putExtra("xfce",true)));
  if(GuestSession.supported())a.action("▣   Weston   /   графический сеанс",()->a.startActivity(new Intent(a,Desktop.class)));
 }
 static void terminal(Main a){
   if(GuestSession.supported())a.action("›_   Терминал Debian",()->a.startActivity(new Intent(a,Terminal.class)));
 }
}
