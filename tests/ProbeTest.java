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
    static void inconsistent(Map<String,String> fixture,String field,String value){
        Map<String,String> copy=new HashMap<>(fixture);
        if(value==null)copy.remove(field);else copy.put(field,value);
        try{review(copy);}catch(IllegalArgumentException|AssertionError expected){return;}
        throw new AssertionError("Inconsistent report accepted");
    }
    // Exported reports are data, never admission tokens. No raw fields are printed.
    static String review(Map<String,String> m){
        check("0.5.3".equals(m.get("version"))&&"DISABLED".equals(m.get("launch")));
        check("NOT_INCLUDED".equals(m.get("guest")));
        String rev=m.getOrDefault("revision","");
        check(Set.of("2","3","4").contains(rev));
        Set<String> protocol=new HashSet<>(Arrays.asList(Policy.REQUIRED));
        protocol.addAll(Set.of("uid","selinux","context","gpu","kgsl","effective","owner","directory","capget",
                "CONFIG_PID_NS","CONFIG_IPC_NS","CONFIG_SYSVIPC","CONFIG_POSIX_MQUEUE",
                "CONFIG_CGROUP_PIDS","CONFIG_USER_NS","CONFIG_SECCOMP_FILTER"));
        if(rev.equals("4")){
            protocol.addAll(Arrays.asList(Policy.CHILD));protocol.add("child_setup");
            check(Policy.supervision(m).equals(m.get("supervision")));
        }else{
            for(String key:Policy.CHILD)check(!m.containsKey(key));
            check(!m.containsKey("supervision")&&!m.containsKey("child_setup"));
        }
        if(!"CONFIRMED".equals(m.get("root"))){
            check(m.containsKey("root")&&m.containsKey("step")&&!"COMPLETE".equals(m.get("step")));
            check(Collections.disjoint(protocol,m.keySet()));
            check("BLOCKED".equals(m.get("result"))||"NOT_TESTED".equals(m.get("result")));
            return "NO_PRIVILEGED_RESULT empty_chroot=UNVERIFIED";
        }
        check("COMPLETE".equals(m.get("step"))&&"0".equals(m.get("su_exit"))&&"0".equals(m.get("uid")));
        StringBuilder raw=new StringBuilder("MS_PROBE_053\nuid=0\n");
        for(String k:protocol)if(!k.equals("uid")&&m.containsKey(k))
            raw.append(k).append('=').append(m.get(k)).append('\n');
        Map<String,String> parsed=Policy.parse(raw.append("MS_PROBE_END\n").toString());
        Policy.capabilities(parsed);
        for(String key:parsed.keySet())check(parsed.get(key).equals(m.get(key)));
        if(!rev.equals("2")){
            check("PASS".equals(m.get("storage_check"))&&"PASS".equals(m.get("helper_check")));
        }
        List<String> missing=new ArrayList<>();
        for(String key:Policy.REQUIRED)if(!"PASS".equals(m.get(key)))missing.add(key);
        check((missing.isEmpty()?"NONE":String.join(", ",missing)).equals(m.get("unconfirmed_checks")));
        String decision=Policy.assess(m);
        check(decision.equals(m.get("result")));
        String chroot="PASS".equals(m.get("chroot"))?"PASS":"UNVERIFIED";
        return "EXPORT_CONSISTENT empty_chroot="+chroot+" checks="+
                (Policy.REQUIRED.length-missing.size())+"/"+Policy.REQUIRED.length+
                " missing="+missing+" policy="+decision+" supervision="+m.getOrDefault("supervision","NOT_TESTED")+" launch=DISABLED";
    }
    public static void main(String[] args)throws Exception{
        check(AliNx1.match("HONOR","ALI-NX1","arm64-v8a","SM6450",35).equals("HONOR_ALI-NX1_API35_SM6450"));
        check(AliNx1.match("Other","ALI-NX1","arm64-v8a","SM6450",35).equals("GENERIC"));
        check(AliNx1.match("HONOR","ALI-NX1","arm64-v8a","UNKNOWN",35).endsWith("UNVERIFIED"));
        check(AliNx1.match("HONOR","ALI-NX1","x86_64","SM6450",35).endsWith("UNVERIFIED"));
        check("SU_NOT_FOUND".equals(Policy.failure("SU_START",new java.io.IOException("error=2, No such file"))));
        check("SU_PERMISSION_DENIED".equals(Policy.failure("SU_START",new java.io.IOException("error=13, denied"))));
        check("SU_START_ERROR".equals(Policy.failure("SU_START",new java.io.IOException("error=20, private text"))));
        check("DIRECTORY_ERROR".equals(Policy.failure("DIRECTORY",new java.io.IOException("error=2"))));
        check("USER_0".equals(Policy.layout("/data/user/0/org.magicswitch.probe/files")));
        check("DATA_ALIAS".equals(Policy.layout("/data/data/org.magicswitch.probe/files")));
        for(String bad:new String[]{"/data/user/10/org.magicswitch.probe/files","/data/data/org.magicswitch/files",
                "/data/user/0/org.magicswitch.probe/files/../files","/sdcard/files","",null})
            check("UNRECOGNIZED".equals(Policy.layout(bad)));
        for(int[] row:new int[][]{
                {10749,10749,0040700,1,77,1},{10000,10000,0040700,1,77,1},
                {10749,10749,0040700,2,77,0},{10749,10749,0040700,1,78,0},
                {10749,10750,0040700,1,77,0},{10749,10749,0120700,1,77,0},
                {10749,10749,0100700,1,77,0},{10749,10749,0040755,1,77,0},
                {0,0,0040700,1,77,0},{110749,110749,0040700,1,77,0}}){
            String decision=Policy.directoryCheck(row[0],row[1],row[2],row[3],row[4],row[0],0040700,1,77,true);
            check("PASS".equals(decision)==(row[5]==1));
        }
        check("NOT_DIRECTORY".equals(Policy.directoryCheck(10749,10749,0040700,1,77,10749,0120700,1,77,true)));
        check("OWNER_MISMATCH".equals(Policy.directoryCheck(10749,10749,0040700,1,77,0,0040700,1,77,true)));
        String path="/data/app/~~abc==/org.magicswitch.probe-test==/lib/arm64";
        check(Policy.command(path).equals("exec "+path+"/libmsprobe.so"));
        for(String bad:new String[]{path+";id",path+"\n",path.replace("~~abc==",".."),path.replace("probe","lab"),"/data/local/tmp"})
            rejects(()->Policy.command(bad));
        String raw="MS_PROBE_053\nuid=0\nselinux=ENFORCING\ncontext=u:r:su:s0\neffective=00000000002400c0\n";
        for(String k:Policy.REQUIRED)raw+=k+"=PASS\n";
        final String valid=raw+"MS_PROBE_END\n";
        Map<String,String> m=Policy.parse(valid);
        for(int i=0;i<Policy.BOOT.length;i++)m.put(Policy.BOOT[i],Policy.VALUES[i]);
        check(Policy.assess(m).equals("CHECKS_PASSED_ONLY"));
        Map<String,String> lifecycle=new HashMap<>(m);
        lifecycle.put("revision","4");
        check(Policy.supervision(Collections.emptyMap()).equals("NOT_TESTED"));
        blocked(lifecycle);
        for(String key:Policy.CHILD)lifecycle.put(key,"PASS");
        check(Policy.supervision(lifecycle).equals("ONE_CHILD_CONFIRMED"));
        check(Policy.assess(lifecycle).equals("CHECKS_PASSED_ONLY"));
        for(String key:Policy.CHILD){
            lifecycle.remove(key);
            check(Policy.supervision(lifecycle).equals("UNCONFIRMED"));
            blocked(lifecycle);
            lifecycle.put(key,"ERR_1");blocked(lifecycle);lifecycle.put(key,"PASS");
        }
        lifecycle.put("child_setup","ERR_11");blocked(lifecycle);
        check(Policy.supervision(lifecycle).equals("UNCONFIRMED"));
        Map<String,String> honor=Policy.parse(valid.replace("pid=PASS","pid=KERNEL_DISABLED")
            .replace("ipc=PASS","ipc=KERNEL_DISABLED").replace("uid=0","uid=0\nCONFIG_PID_NS=OFF\nCONFIG_IPC_NS=UNKNOWN\nCONFIG_SYSVIPC=OFF\nCONFIG_POSIX_MQUEUE=OFF"));
        honor.put("profile","HONOR_ALI-NX1_API35_SM6450");
        honor.put("kernel",AliNx1.OBSERVED_KERNEL);
        for(int i=0;i<Policy.BOOT.length;i++)honor.put(Policy.BOOT[i],Policy.VALUES[i]);
        check(AliNx1.describe(honor).contains("PID и IPC"));
        check("PID_AND_IPC".equals(honor.get("namespace_limit")));
        blocked(honor);
        Map<String,String> fixture=new HashMap<>(honor);
        fixture.putAll(Map.of("version","0.5.3","revision","3","launch","DISABLED","guest","NOT_INCLUDED",
                "root","CONFIRMED","step","COMPLETE","su_exit","0","storage_check","PASS","helper_check","PASS"));
        fixture.put("unconfirmed_checks","ipc, pid");fixture.put("result","BLOCKED");
        Policy.capabilities(fixture);
        check(review(fixture).contains("empty_chroot=PASS checks=10/12"));
        check(review(fixture).contains("supervision=NOT_TESTED"));
        inconsistent(fixture,"result","CHECKS_PASSED_ONLY");
        inconsistent(fixture,"revision","5");
        inconsistent(fixture,"chroot","PASSED");
        inconsistent(fixture,"CAP_SYS_ADMIN","MISSING");
        inconsistent(fixture,"launch","ENABLED");
        inconsistent(fixture,"root","NOT_REQUESTED");
        inconsistent(fixture,"su_exit","1");
        inconsistent(fixture,"storage_check","BAD_LAYOUT");
        inconsistent(fixture,"pidfd_open","PASS");
        fixture.put("revision","4");
        for(String child:Policy.CHILD)fixture.put(child,"PASS");
        fixture.put("supervision","ONE_CHILD_CONFIRMED");
        check(review(fixture).contains("policy=BLOCKED supervision=ONE_CHILD_CONFIRMED"));
        inconsistent(fixture,"unconfirmed_checks","NONE");
        inconsistent(fixture,"pidfd_exit",null);
        inconsistent(fixture,"child_reap","ERR_1");
        inconsistent(fixture,"supervision",null);
        inconsistent(fixture,"revision","2");
        Map<String,String> denied=Map.of("version","0.5.3","revision","2","root","USER_PATH_ERROR",
                "step","CHECK_USER","guest","NOT_INCLUDED","launch","DISABLED","result","BLOCKED");
        check(review(denied).startsWith("NO_PRIVILEGED_RESULT"));
        inconsistent(denied,"chroot","PASS");
        honor.put("pid","PASS");honor.put("ipc","PASS");blocked(honor);
        rejects(()->Policy.parse(valid.replace("uid=0","uid=0\nCONFIG_PID_NS=PASS")));
        rejects(()->Policy.parse(valid.replace("mnt=PASS","mnt=KERNEL_DISABLED")));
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
        if(args.length==1&&args[0].equals("--export")){
            Map<String,String> export=new HashMap<>();
            try(var in=new java.io.BufferedReader(new java.io.InputStreamReader(System.in,java.nio.charset.StandardCharsets.UTF_8))){
                String line;
                while((line=in.readLine())!=null){
                    int i=line.indexOf('=');
                    check(i>0&&export.put(line.substring(0,i),line.substring(i+1))==null);
                }
            }
            System.out.println(review(export));
        }else if(args.length>0){
            Map<String,String> actual=Policy.parse(Files.readString(Path.of(args[0])));
            check("0".equals(actual.get("uid")));
            actual.put("revision","4");
            check("ONE_CHILD_CONFIRMED".equals(Policy.supervision(actual)));
            for(int i=0;i<Policy.BOOT.length;i++)actual.put(Policy.BOOT[i],Policy.VALUES[i]);
            if(actual.containsValue("KERNEL_DISABLED")||actual.containsValue("ERR_2")||actual.containsValue("ERR_22"))blocked(actual);
            System.out.println("AVD_REPORT_PARSED with simulated green boot: "+Policy.assess(actual));
        }
        System.out.println("ROOT_PROBE_POLICY_PASS");
    }
}
