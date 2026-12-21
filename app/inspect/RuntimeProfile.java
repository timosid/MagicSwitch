package org.magicswitch;
import java.util.Map;

/** Distribution without privileged entry points or executable guest helpers. */
final class RuntimeProfile {
 static final String TITLE="Inspect 0.5.1 • без root и запуска ОС";
 static boolean active(){return false;}
 static void report(Main a,Map<String,Object> m){
  m.put("Root","NOT_REQUESTED");
  for(String name:new String[]{"Linux CLI","Linux GUI","Linux GPU","Independent session","Android GSI","iOS Experimental"})
   m.put(name,"UNSUPPORTED");
  m.put("Guest session","DISABLED_IN_INSPECT");
 }
 static void graphics(Main a){
  a.row("Только диагностика и подготовка образов. Статус загрузчика показан по свойствам Android и не гарантирует целостность системы.",15,0xffccd7e9);
 }
 static void terminal(Main a){
  a.row("Debian распакован. Запуск отключён в Inspect.",15,0xffccd7e9);
 }
}
