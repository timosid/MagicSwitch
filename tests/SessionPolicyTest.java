package org.magicswitch.sessionlab;

public final class SessionPolicyTest {
    private static void expect(String raw,String token) {
        String result=Preflight.parse(raw);
        if(!result.contains(token))throw new AssertionError(result);
        if(result.startsWith("UID 0")&&!result.endsWith("Старт заблокирован"))
            throw new AssertionError("fail closed");
    }

    public static void main(String[] args) {
        String ok="0\nyes\nyes\nyes\nunknown\nunknown\nyes\n"+"unknown\n".repeat(18)+"0\n";
        expect(ok.replace("unknown","yes"),"Видны v1 и v2");
        expect(ok,"120 Гц  unknown");
        expect(ok,"DRM card0  unknown");
        expect(ok,"Профиль cgroup v2");
        expect(ok.replaceFirst("yes\nyes\nyes","yes\nyes\nunknown"),"RLIMIT_NPROC");
        expect(ok.replaceFirst("yes","unknown"),"CPU/RAM");
        expect(ok.replaceFirst("0","2000"),"NO_ROOT");
        expect(ok.substring(0,ok.length()-2)+"2000\n","ROOT_LOST");
        expect(ok.substring(0,ok.length()-2),"UNKNOWN");
        expect(ok+"noise","UNKNOWN");
        expect(ok.replace("yes","1"),"UNKNOWN");
        Preflight cancelled=new Preflight();
        cancelled.cancel();
        if(!cancelled.run().equals("CANCELLED"))throw new AssertionError();
        System.out.println("SESSION_POLICY_PASS");
    }
}
