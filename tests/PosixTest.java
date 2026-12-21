package org.magicswitch;

import java.io.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.US_ASCII;

public class PosixTest {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    public static void main(String[] args)throws Exception {
        Path dir=Files.createTempDirectory("magic-posix");
        File f=dir.toFile();
        Path outside=Files.write(dir.resolve("keep"),"keep".getBytes(US_ASCII));
        Rootfs.HardLinks links=new Rootfs.HardLinks();
        Path copy=dir.resolve("copy");
        links.duplicate(copy,outside);
        check(Files.readAllLines(copy).get(0).equals("keep"));
        Files.delete(copy);
        links.remaining=0;
        try {links.duplicate(copy,outside);throw new AssertionError();}
        catch(IOException expected){check(!Files.exists(copy));}
        for(int id=0;id<2;id++){
            Path arc=dir.resolve(id+".tgz");
            Files.copy(Paths.get(args[id]),arc);
            Path stage=Rootfs.tree(f,id,true), tree=Rootfs.tree(f,id,false);
            Files.createDirectory(stage);
            Files.createSymbolicLink(stage.resolve("outside"),dir);
            try {
                Rootfs.install(f,id,s->{if(s.endsWith("250"))throw new IllegalStateException("interrupted");});
                throw new AssertionError();
            } catch(IllegalStateException expected){check(expected.getMessage().equals("interrupted"));}
            check(!Files.exists(stage) && !Files.exists(tree) && Files.exists(outside));
            int n=Rootfs.install(f,id,s->{});
            check(n==(id==0?3268:3413));
            check(Files.isExecutable(tree.resolve("bin/sh")));
            check(Files.readAllLines(tree.resolve("etc/os-release")).contains("ID="+(id==0?"debian":"ubuntu")));
            check(Files.isSameFile(tree.resolve("usr/bin/perl"),tree.resolve("usr/bin/perl"+(id==0?"5.40.1":"5.38.2"))));
            check(!Files.readSymbolicLink(tree.resolve("etc/alternatives/awk")).isAbsolute());
            try { Rootfs.install(f,id,s->{}); throw new AssertionError(); }
            catch(IOException expected){check(expected.getMessage().equals("Already installed"));}
            Files.createSymbolicLink(tree.resolve("outside"),dir);
            Path home=Files.createDirectory(dir.resolve("home-0"));
            Files.createSymbolicLink(home.resolve("outside"),dir);
            Files.write(home.resolve("save"),new byte[]{42});
            Rootfs.uninstall(f,id);
            Rootfs.uninstall(f,id);
            check(Files.readAllBytes(home.resolve("save"))[0]==42);
            Rootfs.clearHome(f);
            Rootfs.clearHome(f);
            check(!Files.exists(home));
            check(!Files.exists(tree) && !Files.exists(stage) && Files.exists(outside));
            Files.delete(arc);
            System.out.println("POSIX_PASS "+Images.names[id]+" "+n);
        }
        Files.delete(outside);Files.delete(dir);
    }
}
