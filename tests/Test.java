package org.magicswitch;
import java.io.*;
class Test {
 public static void main(String[] args)throws Exception{
 File dir=java.nio.file.Files.createTempDirectory("magic").toFile();
 try {
  Images.store(dir,new InputStream(){
   public int read()throws IOException{throw new InterruptedIOException();}
  },s->{});
  throw new AssertionError();
 } catch(InterruptedIOException expected){
  if(dir.list().length!=0) throw new AssertionError("Interrupted transfer left files");
 }
 File lowSpace=new File(dir.getPath()){public long getUsableSpace(){return 1;}};
 try{
  Images.store(lowSpace,new ByteArrayInputStream(new byte[0]),s->{});
  throw new AssertionError();
 }catch(IOException expected){if(!"Space".equals(expected.getMessage())) throw expected;}
 try{
  Rootfs.install(lowSpace,0,s->{});
  throw new AssertionError();
 }catch(IOException expected){if(!expected.getMessage().contains("200 MiB"))throw expected;}
 for(String name:args)try(InputStream s=new FileInputStream(name)){Images.store(dir,s,System.out::println);}
 try{Images.store(dir,new ByteArrayInputStream(new byte[4]),System.out::println);throw new AssertionError();}catch(IOException ok){}
 if(new File(dir,"incoming.part").exists()||dir.list().length!=2)throw new AssertionError();
 for(File file:dir.listFiles())file.delete();
 dir.delete();
 System.out.println("PASS");
 }
}
