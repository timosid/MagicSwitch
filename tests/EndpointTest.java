package org.magicswitch;
import java.net.*;
import java.io.*;

public class EndpointTest {
    public static void main(String[] args)throws Exception{
        for(String ip:new String[]{"127.0.0.1","0.0.0.0","10.5.0.1","100.64.0.1","169.254.169.254",
            "172.16.0.1","172.31.1.1","192.168.1.2","198.18.0.1","198.51.100.1","203.0.113.1",
            "192.0.2.1","224.1.1.1","255.255.255.255","::1","fc00::1","fe80::1"})
            if(Endpoint.allowed(InetAddress.getByName(ip)))throw new AssertionError(ip);
        if(!Endpoint.allowed(InetAddress.getByName("8.8.8.8")))throw new AssertionError();
        for(String line:new String[]{"GET / HTTP/1.1","CONNECT localhost:443 HTTP/1.1",
            "CONNECT 127.0.0.1:443 HTTP/1.1","CONNECT x.example:80 HTTP/1.0",
            "CONNECT name@x.org:443 HTTP/1.1","CONNECT [::1]:443 HTTP/1.1"})
            try{Endpoint.host(line);throw new AssertionError(line);}catch(IOException ok){}
        if(!Endpoint.host("CONNECT deb.debian.org:443 HTTP/1.0").equals("deb.debian.org"))throw new AssertionError();
        System.out.println("ENDPOINT_POLICY_PASS");
    }
}
