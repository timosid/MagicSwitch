package org.magicswitch;

final class ReturnPolicy {
    static boolean exit(long elapsed,long sinceFrame,boolean trial,boolean locked,int thermal){
        return locked||thermal>=3||(trial&&elapsed>=45000)
            ||(sinceFrame<0?elapsed>=60000:sinceFrame>=10000);
    }
}
