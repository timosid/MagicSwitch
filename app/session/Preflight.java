package org.magicswitch.sessionlab;

import java.io.*;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;

final class Preflight {
    // All paths are fixed. No app, profile or user data is passed to su.
    static final String COMMAND =
        "PATH=/system/bin; export PATH; id -u; " +
        "c=''; if [ -r /sys/fs/cgroup/cgroup.controllers ]; then " +
        "read -r c < /sys/fs/cgroup/cgroup.controllers; fi; " +
        "for k in cpu memory pids; do case \" $c \" in *\" $k \"*) echo yes;; *) echo unknown;; esac; done; " +
        "for f in /dev/cpuctl/tasks /dev/memcg/tasks /sys/fs/cgroup/cgroup.controllers; do " +
        "if [ -r \"$f\" ]; then echo yes; else echo unknown; fi; done; " +
        "id -u";
    private volatile Process child;
    private volatile boolean cancelled;

    void cancel() {
        cancelled=true;
        Process p=child;
        if(p!=null&&p.isAlive())p.destroyForcibly();
    }

    String run() {
        if(cancelled)return "CANCELLED";
        try {
            String su=new File("/system/bin/su").canExecute()?"/system/bin/su":"su";
            Process p=new ProcessBuilder(su,"-c",COMMAND).redirectErrorStream(true).start();
            child=p;
            p.getOutputStream().close();
            if(cancelled)return "CANCELLED";
            if(!p.waitFor(40,TimeUnit.SECONDS))return "TIMEOUT";
            if(p.exitValue()!=0)return "SU_DENIED_OR_FAILED";
            byte[] data=new byte[512];
            int n=p.getInputStream().read(data);
            if(cancelled||n<=0||n==data.length)return "UNKNOWN";
            return parse(new String(data,0,n,StandardCharsets.US_ASCII));
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            return "CANCELLED";
        } catch(IOException|SecurityException e) {
            return "SU_UNAVAILABLE";
        } finally {
            cancel();
            Process p=child;
            if(p!=null)try { p.getInputStream().close(); } catch(IOException ignored) {}
        }
    }

    static String parse(String raw) {
        String[] f=raw.split("\n",-1);
        if(f.length!=9||!f[8].isEmpty())return "UNKNOWN";
        if(!"0".equals(f[0]))return "NO_ROOT";
        if(!"0".equals(f[7]))return "ROOT_LOST";
        for(int i=1;i<=6;i++)
            if(!f[i].equals("yes")&&!f[i].equals("unknown"))return "UNKNOWN";
        boolean resources="yes".equals(f[6])&&"yes".equals(f[1])&&"yes".equals(f[2]);
        String route=!resources?"CPU/RAM v2 не подтверждены":
            "yes".equals(f[3])?"Профиль cgroup v2":"Для RLIMIT_NPROC нужен выделенный UID";
        return "UID 0 только во время проверки\ncgroup v2  "+f[6]+"\nCPU  "+f[1]+"   RAM  "+f[2]+"   PID  "+f[3]+
            "\n/dev/cpuctl  "+f[4]+"   /dev/memcg  "+f[5]+"\n"+
            route+"\nДелегирование и cgroup.kill не проверены"+
            "\nСтарт заблокирован";
    }
}
