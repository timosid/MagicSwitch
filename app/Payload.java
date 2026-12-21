package org.magicswitch;

import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.util.Locale;

final class Payload {
    static void copy(InputStream in,OutputStream out,String expected)throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        byte[] buf=new byte[65536];
        long total=0;
        for(int n;(n=in.read(buf))!=-1;){
            if(Thread.interrupted())throw new InterruptedIOException();
            if((total+=n)>(160L<<20))throw new IOException("Size");
            md.update(buf,0,n);
            out.write(buf,0,n);
        }
        if(!expected.equals(String.format(Locale.ROOT,"%064x",new BigInteger(1,md.digest()))))
            throw new IOException("SHA-256");
    }
}
