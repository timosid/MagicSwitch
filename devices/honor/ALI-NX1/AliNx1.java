package org.magicswitch.probe;

/** Device matching never grants access or changes the isolation policy. */
public final class AliNx1 {
    public static String match(String brand,String model,String abi,String soc,int api){
        if(!"HONOR".equalsIgnoreCase(brand)||!"ALI-NX1".equalsIgnoreCase(model))return "GENERIC";
        if(!"arm64-v8a".equals(abi)||api!=35)return "ALI-NX1_UNVERIFIED";
        if(!"SM6450".equalsIgnoreCase(soc))return "ALI-NX1_SOC_UNVERIFIED";
        return "HONOR_ALI-NX1_API35_SM6450";
    }
    private AliNx1(){}
}
