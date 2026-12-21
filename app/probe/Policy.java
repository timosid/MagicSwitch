package org.magicswitch.probe;

import java.util.*;

final class Policy {
    static final String APP="/data/user/0/org.magicswitch.probe";
    static final String LEGACY="/data/data/org.magicswitch.probe";

    static String layout(String path){
        if((APP+"/files").equals(path))return "USER_0";
        if((LEGACY+"/files").equals(path))return "DATA_ALIAS";
        return "UNRECOGNIZED";
    }

    // Keep these checks in sync with openat(O_NOFOLLOW) in native/probe.c.
    static String directoryCheck(int uid,int owner,int mode,long device,long inode,
                                 int expectedOwner,int expectedMode,long expectedDevice,long expectedInode,
                                 boolean privateLeaf){
        if(uid<10000||uid>=20000)return "USER_UNSUPPORTED";
        if((mode&0170000)!=0040000||(expectedMode&0170000)!=0040000)return "NOT_DIRECTORY";
        if(owner!=uid||expectedOwner!=uid)return "OWNER_MISMATCH";
        if(device!=expectedDevice||inode!=expectedInode)return "OBJECT_MISMATCH";
        if(privateLeaf&&((mode|expectedMode)&0077)!=0)return "NOT_PRIVATE";
        return "PASS";
    }
    static final String[] REQUIRED={"mnt","net","uts","ipc","pid","chroot","nnp","drop","paths","seccomp","signal_filter","unix_filter"};
    static final String[] CHILD={"pidfd_open","pidfd_signal0","child_mnt","pipe_eof","pidfd_exit","child_reap"};
    static String supervision(Map<String,String> m){
        if(!"0".equals(m.get("uid")))return "NOT_TESTED";
        if(m.containsKey("child_setup"))return "UNCONFIRMED";
        for(String k:CHILD)if(!"PASS".equals(m.get(k)))return "UNCONFIRMED";
        return "ONE_CHILD_CONFIRMED";
    }
    static final String[] BOOT={"ro.boot.verifiedbootstate","ro.boot.veritymode","ro.boot.vbmeta.device_state","ro.boot.flash.locked"};
    static final String[] VALUES={"green","enforcing","locked","1"};
    static String failure(String step,Exception e){
        if("DIRECTORY".equals(step))return "DIRECTORY_ERROR";
        if("CHECK_USER".equals(step))return "USER_CHECK_ERROR";
        if("CHECK_HELPER".equals(step))return "HELPER_PATH_ERROR";
        if("SU_START".equals(step)){
            String message=String.valueOf(e.getMessage());
            if(message.matches("(?s).*error=2([^0-9].*|$)"))return "SU_NOT_FOUND";
            if(message.matches("(?s).*error=13([^0-9].*|$)"))return "SU_PERMISSION_DENIED";
            return "SU_START_ERROR";
        }
        if("SU_WAIT".equals(step))return "SU_WAIT_ERROR";
        return "IO_ERROR";
    }
    static String command(String dir){
        if(!dir.matches("/data/app/[A-Za-z0-9_~=+.-]+/org[.]magicswitch[.]probe-[A-Za-z0-9_~=+-]+/lib/(arm64|x86_64)") &&
           !dir.matches("/data/app/org[.]magicswitch[.]probe-[A-Za-z0-9_~=+-]+/lib/(arm64|x86_64)"))
            throw new IllegalArgumentException("Untrusted native path");
        if(dir.contains("/../")||dir.contains("/./"))throw new IllegalArgumentException("Path");
        return "exec "+dir+"/libmsprobe.so";
    }
    static Map<String,String> parse(String text){
        String[] lines=text.replace("\r\n","\n").split("\n",-1);
        if(text.length()>4096||lines.length<4||!lines[0].equals("MS_PROBE_053")||
           !lines[1].equals("uid=0")||!lines[lines.length-2].equals("MS_PROBE_END")||
           !lines[lines.length-1].isEmpty())throw new IllegalArgumentException("Incomplete");
        Map<String,String> out=new LinkedHashMap<>();
        for(int i=1;i<lines.length-2;i++){
            int split=lines[i].indexOf('=');
            if(split<1)throw new IllegalArgumentException("Field");
            String k=lines[i].substring(0,split),v=lines[i].substring(split+1).trim();
            boolean ok;
            switch(k){
                case "uid":ok=v.equals("0");break;
                case "selinux":ok=v.matches("ENFORCING|PERMISSIVE|UNKNOWN");break;
                case "context":ok=v.matches("UNKNOWN|u:r:[a-zA-Z0-9_]+:s0(:[c0-9,.]+)?");break;
                case "gpu":ok=v.matches("UNKNOWN|(?i:Adreno[ a-zA-Z0-9()._-]{1,48})");break;
                case "kgsl":ok=v.matches("VISIBLE|UNKNOWN");break;
                case "effective":ok=v.matches("[0-9a-f]{16}");break;
                case "pid":case "ipc":ok=v.matches("PASS|KERNEL_DISABLED|ERR_[1-9][0-9]{0,3}");break;
                case "CONFIG_PID_NS":case "CONFIG_IPC_NS":case "CONFIG_SYSVIPC":case "CONFIG_POSIX_MQUEUE":
                case "CONFIG_CGROUP_PIDS":case "CONFIG_USER_NS":case "CONFIG_SECCOMP_FILTER":
                    ok=v.matches("ON|OFF|UNKNOWN");break;
                default:ok=(Arrays.asList(REQUIRED).contains(k)||Arrays.asList(CHILD).contains(k)||
                           k.matches("owner|directory|capget|child_setup"))&&
                           v.matches("PASS|ERR_[1-9][0-9]{0,3}");
            }
            if(!ok||out.put(k,v)!=null)throw new IllegalArgumentException("Invalid field");
        }
        return out;
    }
    static void capabilities(Map<String,String> m){
        String mask=m.get("effective");
        if(mask==null||!mask.matches("[a-f0-9]{16}"))return;
        long bits=Long.parseUnsignedLong(mask,16);
        String[] names={"SETGID","SETUID","SYS_CHROOT","SYS_ADMIN"};
        int[] positions={6,7,18,21};
        for(int i=0;i<positions.length;i++)
            m.put("CAP_"+names[i],(bits&(1L<<positions[i]))!=0?"PRESENT":"MISSING");
    }
    static String assess(Map<String,String> m){
        if(!"0".equals(m.get("uid")))return "BLOCKED";
        if("4".equals(m.get("revision"))&&!"ONE_CHILD_CONFIRMED".equals(supervision(m)))return "BLOCKED";
        if(!"ENFORCING".equals(m.get("selinux")))return "BLOCKED";
        for(int i=0;i<BOOT.length;i++)if(!VALUES[i].equals(m.get(BOOT[i])))return "BLOCKED";
        if("OFF".equals(m.get("CONFIG_PID_NS"))||"OFF".equals(m.get("CONFIG_IPC_NS"))||
           "OFF".equals(m.get("CONFIG_SECCOMP_FILTER"))||
           ("OFF".equals(m.get("CONFIG_SYSVIPC"))&&"OFF".equals(m.get("CONFIG_POSIX_MQUEUE"))))return "BLOCKED";
        for(String k:REQUIRED)if(!"PASS".equals(m.get(k)))return "BLOCKED";
        for(String v:m.values())if(v.startsWith("ERR_"))return "BLOCKED";
        String mask=m.get("effective");
        if(mask==null||!mask.matches("[a-f0-9]{16}"))return "BLOCKED";
        long need=(1L<<6)|(1L<<7)|(1L<<18)|(1L<<21);
        return (Long.parseUnsignedLong(mask,16)&need)==need?"CHECKS_PASSED_ONLY":"BLOCKED";
    }
}
