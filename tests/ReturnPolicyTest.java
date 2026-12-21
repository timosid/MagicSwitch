package org.magicswitch;

public class ReturnPolicyTest {
    public static void main(String[] args) {
        if(ReturnPolicy.exit(44999,9999,true,false,2) ||
           ReturnPolicy.exit(59999,-1,false,false,0) ||
           ReturnPolicy.exit(3600000,1,false,false,0) ||
           !ReturnPolicy.exit(45000,0,true,false,0) ||
           !ReturnPolicy.exit(60000,-1,false,false,0) ||
           !ReturnPolicy.exit(15000,10000,false,false,0) ||
           !ReturnPolicy.exit(50,0,false,true,0) ||
           !ReturnPolicy.exit(50,0,false,false,3))throw new AssertionError();
        System.out.println("RETURN_POLICY_PASS");
    }
}
