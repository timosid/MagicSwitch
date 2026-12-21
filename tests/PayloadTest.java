package org.magicswitch;

import java.io.*;
import java.nio.file.*;

public final class PayloadTest {
    public static void main(String[] args)throws Exception {
        for(String arch:new String[]{"arm64","amd64"}){
            String expected=Files.readString(Path.of("app/lab/assets",arch+".raw.sha")).trim();
            Path file=Path.of("out/weston-"+arch+".msraw");
            try(InputStream in=Files.newInputStream(file)){
                Payload.copy(in,OutputStream.nullOutputStream(),expected);
            }
            try(InputStream in=Files.newInputStream(file)){
                in.skipNBytes(1);
                Payload.copy(in,OutputStream.nullOutputStream(),expected);
                throw new AssertionError("Truncated input accepted");
            }catch(IOException e){if(!"SHA-256".equals(e.getMessage()))throw e;}
            System.out.println("PAYLOAD_PASS "+arch);
        }
    }
}
