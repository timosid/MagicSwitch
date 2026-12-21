package org.magicswitch;

import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Observable hints only. Never opens Binder, GPU, input or block devices. */
final class GuestProbe {
    static Map<String,String> inspect(String abi, String treble, String filesystems,
                                      Predicate<String> visible) {
        Map<String,String> m=new LinkedHashMap<>();
        boolean arm="arm64-v8a".equals(abi);
        m.put("GSI ARM64 native ABI",arm?"SUPPORTED":"UNSUPPORTED");
        m.put("GSI Treble","true".equals(treble)?"SUPPORTED":
                "false".equals(treble)?"UNSUPPORTED":"UNKNOWN");
        boolean binder=Arrays.stream(filesystems.split("\\s+")).anyMatch("binder"::equals);
        m.put("GSI binderfs",binder?"REGISTERED":"UNKNOWN");
        m.put("GSI vendor manifest",visible.test("/vendor/etc/vintf/manifest.xml")?"VISIBLE":"UNKNOWN");
        for(String ns:new String[]{"mnt","net","uts","pid","ipc"})
            m.put("Namespace "+ns,visible.test("/proc/self/ns/"+ns)?"VISIBLE":"UNKNOWN");
        m.put("GSI private Binder / VINTF match","REQUIRES_DEVICE_TEST");
        m.put("GSI runtime","UNSUPPORTED");
        m.put("iOS ARM64 native ABI",arm?"SUPPORTED":"UNSUPPORTED");
        m.put("iOS graphics nodes",visible.test("/dev/kgsl-3d0")?"KGSL visible":
                visible.test("/dev/dri/renderD128")?"DRM render node visible":"UNKNOWN");
        m.put("iOS Hosted XNU / Mach IPC","UNSUPPORTED");
        m.put("iOS hardware bridge","UNSUPPORTED");
        return m;
    }

    static void append(Map<String,Object> report,String abi) {
        report.putAll(inspect(abi,String.valueOf(report.get("ro.treble.enabled")),
                String.valueOf(report.get("/proc/filesystems")),path->new File(path).exists()));
    }
}
