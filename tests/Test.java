package org.magicswitch;
import java.io.*;
class Test {
 public static void main(String[] args)throws Exception{
 File dir=java.nio.file.Files.createTempDirectory("magic").toFile();
 for(String name:args)try(InputStream s=new FileInputStream(name)){Images.store(dir,s,System.out::println);}
 try{Images.store(dir,new ByteArrayInputStream(new byte[4]),System.out::println);throw new AssertionError();}catch(IOException ok){}
 if(new File(dir,"incoming.part").exists()||dir.list().length!=2)throw new AssertionError();
 for(File file:dir.listFiles())file.delete();
 dir.delete();
 System.out.println("PASS");
 }
}
