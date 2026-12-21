package org.magicswitch;

import java.util.Map;

public class GuestProbeTest {
    static void check(Map<String,String> m,String key,String expected){
        if(!expected.equals(m.get(key)))throw new AssertionError(key+" "+m.get(key));
    }
    public static void main(String[] args) {
        Map<String,String> m=GuestProbe.inspect("arm64-v8a","true","ext4 binder tmpfs",p->true);
        check(m,"GSI binderfs","REGISTERED");
        check(m,"GSI vendor manifest","VISIBLE");
        check(m,"GSI runtime","UNSUPPORTED");
        check(m,"iOS hardware bridge","UNSUPPORTED");
        check(m,"iOS Hosted XNU / Mach IPC","UNSUPPORTED");
        check(m,"GSI private Binder / VINTF match","REQUIRES_DEVICE_TEST");
        m=GuestProbe.inspect("x86_64","UNKNOWN","notbinder",p->false);
        check(m,"GSI binderfs","UNKNOWN");
        check(m,"GSI Treble","UNKNOWN");
        check(m,"GSI ARM64 native ABI","UNSUPPORTED");
        check(m,"Namespace pid","UNKNOWN");
        check(m,"iOS graphics nodes","UNKNOWN");
        System.out.println("GUEST_PROBE_PASS");
    }
}
