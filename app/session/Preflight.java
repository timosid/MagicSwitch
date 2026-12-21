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
        "for f in /dev/cpuctl/tasks /dev/memcg/tasks /sys/fs/cgroup/cgroup.controllers " +
        "/dev/cpuctl/cpu.shares /dev/cpuctl/cpu.cfs_quota_us /dev/memcg/memory.limit_in_bytes " +
        "/dev/memcg/memory.memsw.limit_in_bytes /dev/frz/cgroup.procs " +
        "/dev/dri/card0 /dev/dri/renderD128 /dev/kgsl-3d0; do " +
        "if [ -r \"$f\" ]; then echo yes; else echo unknown; fi; done; " +
        "if grep -qx connected /sys/class/drm/card0-DSI-1/status 2>/dev/null; then echo yes; else echo unknown; fi; " +
        "if grep -q 'android.hardware.graphics.composer' /vendor/etc/vintf/manifest*.xml " +
        "/vendor/etc/vintf/manifest/*.xml 2>/dev/null; then echo yes; else echo unknown; fi; " +
        "for f in /dev/fb0 /dev/graphics/fb0; do if [ -c \"$f\" ]; then echo yes; else echo unknown; fi; done; " +
        "if grep -qx enabled /sys/class/drm/card0-DSI-1/enabled 2>/dev/null; then echo yes; else echo unknown; fi; " +
        "for mode in 1200x2652x60cmd 1200x2652x120cmd; do if grep -qx \"$mode\" /sys/class/drm/card0-DSI-1/modes 2>/dev/null; " +
        "then echo yes; else echo unknown; fi; done; " +
        "case $(readlink /sys/class/drm/card0/device/driver) in */msm_drm) echo yes;; *) echo unknown;; esac; " +
        "if lshal -i 2>/dev/null | grep -q 'graphics.composer@2.4::IComposer/default'; then echo yes; else echo unknown; fi; " +
        "if dumpsys SurfaceFlinger --display-id 2>/dev/null | grep -q 'HWC display 0'; then echo yes; else echo unknown; fi; id -u";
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
        if(f.length!=27||!f[26].isEmpty())return "UNKNOWN";
        if(!"0".equals(f[0]))return "NO_ROOT";
        if(!"0".equals(f[25]))return "ROOT_LOST";
        for(int i=1;i<=24;i++)
            if(!f[i].equals("yes")&&!f[i].equals("unknown"))return "UNKNOWN";
        boolean resources="yes".equals(f[6])&&"yes".equals(f[1])&&"yes".equals(f[2]);
        String route=!resources?"CPU/RAM v2 не подтверждены":
            "yes".equals(f[3])?"Профиль cgroup v2":"Для RLIMIT_NPROC нужен выделенный UID";
        if(f[4].equals("yes")&&f[5].equals("yes")&&f[6].equals("yes"))
            route="Видны v1 и v2. Проверить делегирование";
        return "UID 0 только во время проверки\ncgroup v2  "+f[6]+"\nCPU  "+f[1]+"   RAM  "+f[2]+"   PID  "+f[3]+
            "\n/dev/cpuctl  "+f[4]+"   /dev/memcg  "+f[5]+"\n"+
            "v1 shares  "+f[7]+"   квота CPU  "+f[8]+"\nRAM  "+f[9]+"   RAM+swap  "+f[10]+"   freezer  "+f[11]+"\n"+
            "DRM card0  "+f[12]+"   renderD128  "+f[13]+"\nKGSL  "+f[14]+"   DSI  "+f[15]+"   HWC (VINTF)  "+f[16]+"\n"+
            "/dev/fb0  "+f[17]+"   graphics/fb0  "+f[18]+"\nDSI enabled  "+f[19]+
            "\n1200×2652 · 60 Гц  "+f[20]+"   120 Гц  "+f[21]+"\n"+
            "msm_drm  "+f[22]+"   HWC 2.4  "+f[23]+"   HWC 0  "+f[24]+"\n"+
            "Независимый вывод не проверен\n"+
            route+"\nДелегирование и cgroup.kill не проверены"+
            "\nСтарт заблокирован";
    }
}
