package org.magicswitch.probe;
import java.nio.file.*;
import java.util.*;

public final class ProbeTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void rejects(Runnable r){
        try{r.run();throw new AssertionError("Unexpected acceptance");}
        catch(IllegalArgumentException expected){}
    }
    static void blocked(Map<String,String> m){check(Policy.assess(m).equals("BLOCKED"));}
    public static void main(String[] args)throws Exception{
        check(AliNx1.match("HONOR","ALI-NX1","arm64-v8a","SM6450",35).equals("HONOR_ALI-NX1_API35_SM6450"));
        check(AliNx1.match("Other","ALI-NX1","arm64-v8a","SM6450",35).equals("GENERIC"));
        check(AliNx1.match("HONOR","ALI-NX1","arm64-v8a","UNKNOWN",35).endsWith("UNVERIFIED"));
        check(AliNx1.match("HONOR","ALI-NX1","x86_64","SM6450",35).endsWith("UNVERIFIED"));
        String path="/data/app/~~abc==/org.magicswitch.probe-test==/lib/arm64";
        check(Policy.command(path).equals("exec "+path+"/libmsprobe.so"));
        for(String bad:new String[]{path+";id",path+"\n",path.replace("~~abc==",".."),path.replace("probe","lab"),"/data/local/tmp"})
            rejects(()->Policy.command(bad));
        String raw="MS_PROBE_052\nuid=0\nselinux=ENFORCING\ncontext=u:r:su:s0\neffective=00000000002400c0\n";
        for(String k:Policy.REQUIRED)raw+=k+"=PASS\n";
        final String valid=raw+"MS_PROBE_END\n";
        Map<String,String> m=Policy.parse(valid);
        for(int i=0;i<Policy.BOOT.length;i++)m.put(Policy.BOOT[i],Policy.VALUES[i]);
        check(Policy.assess(m).equals("CHECKS_PASSED_ONLY"));
        Map<String,String> decoded=new HashMap<>(m);
        Policy.capabilities(decoded);
        check("PRESENT".equals(decoded.get("CAP_SYS_ADMIN")));
        decoded.put("effective","00000000000400c0");
        Policy.capabilities(decoded);
        check("MISSING".equals(decoded.get("CAP_SYS_ADMIN")));
        blocked(Collections.emptyMap());
        for(String k:m.keySet()){
            if(k.equals("context"))continue;
            Map<String,String> bad=new HashMap<>(m);bad.remove(k);blocked(bad);
            bad.put(k,"UNKNOWN");blocked(bad);
        }
        m.put("effective","00000000000400c0");blocked(m);
        for(String bad:new String[]{"",raw,valid+"x",valid.replace("uid=0","uid=1"),valid.replace("mnt=PASS","mnt=PASS\nmnt=PASS"),
             valid.replace("seccomp=PASS","arbitrary=PASS"),"a".repeat(4097)})rejects(()->Policy.parse(bad));
        if(args.length>0){
            Map<String,String> actual=Policy.parse(Files.readString(Path.of(args[0])));
            check("0".equals(actual.get("uid")));
            for(int i=0;i<Policy.BOOT.length;i++)actual.put(Policy.BOOT[i],Policy.VALUES[i]);
            if(actual.containsValue("ERR_2")||actual.containsValue("ERR_22"))blocked(actual);
            System.out.println("AVD_REPORT_PARSED with simulated green boot: "+Policy.assess(actual));
        }
        System.out.println("ROOT_PROBE_POLICY_PASS");
    }
}
