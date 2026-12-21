package org.magicswitch.probe;

import java.util.Map;

/** Device matching never grants access or changes the isolation policy. */
public final class AliNx1 {
    static final String OBSERVED_KERNEL="5.10.236-android12-9-00006-g71f3aedc8b92-ab14427738";

    // Prior ADB measurements guide the diagnosis only. Never count them as live tests.
    static String describe(Map<String,String> m){
        if(!"HONOR_ALI-NX1_API35_SM6450".equals(m.get("profile")))return "";
        boolean known=OBSERVED_KERNEL.equals(m.get("kernel"));
        m.put("kernel_reference",known?"ALI-NX1_5.10.236_MATCH":"UNVERIFIED");
        if("0".equals(m.get("uid"))){
            boolean pid="KERNEL_DISABLED".equals(m.get("pid"));
            boolean ipc="KERNEL_DISABLED".equals(m.get("ipc"));
            if(pid||ipc){
                m.put("namespace_limit",pid&&ipc?"PID_AND_IPC":pid?"PID":"IPC");
                return "Ядро не поддерживает "+(pid&&ipc?"PID и IPC":pid?"PID":"IPC")+" namespace. Запуск заблокирован.";
            }
            if(!"PASS".equals(m.get("pid"))||!"PASS".equals(m.get("ipc")))
                return "PID или IPC не подтверждены. Запуск заблокирован.";
        }
        return known?"Для этой версии ядра ранее выявлены ограничения PID и IPC.":"Версия ядра отличается от проверенной.";
    }
    public static String match(String brand,String model,String abi,String soc,int api){
        if(!"HONOR".equalsIgnoreCase(brand)||!"ALI-NX1".equalsIgnoreCase(model))return "GENERIC";
        if(!"arm64-v8a".equals(abi)||api!=35)return "ALI-NX1_UNVERIFIED";
        if(!"SM6450".equalsIgnoreCase(soc))return "ALI-NX1_SOC_UNVERIFIED";
        return "HONOR_ALI-NX1_API35_SM6450";
    }
    private AliNx1(){}
}
