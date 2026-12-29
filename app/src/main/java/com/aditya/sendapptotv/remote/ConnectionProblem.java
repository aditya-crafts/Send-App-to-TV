package com.aditya.sendapptotv.remote;

import java.net.*;
import java.util.Locale;
import javax.net.ssl.SSLException;

final class ConnectionProblem {
    static String details(Throwable t){
        StringBuilder b=new StringBuilder("Send App to TV Keyboard (v3.0.3)\n");
        for(int i=0;t!=null&&i<8;i++,t=t.getCause()){
            b.append(t.getClass().getName()).append(": ").append(t.getMessage()).append('\n');
        }
        return b.toString();
    }
    static String describe(Throwable t){
        String d=details(t).toLowerCase(Locale.ROOT);
        if(d.contains("certificate mismatch")||d.contains("certificate changed"))
            return "The TV's saved certificate no longer matches. Tap Pair again and confirm the new code on your TV.";
        if(d.contains("saved remote identity")||d.contains("remote identity protection"))
            return "The saved remote identity cannot be opened. Copy the error for troubleshooting.";
        if(d.contains("04000044")||d.contains("rsa routines"))
            return "The phone could not sign the secure connection. Try connecting again. If the error persists, copy it for troubleshooting.";
        for(Throwable p=t;p!=null;p=p.getCause()){
            if(p instanceof SSLException)
                return "The TV rejected the secure connection. Check that Android TV Remote Service is enabled and try pairing again.";
            if(p instanceof SocketTimeoutException)
                return "The TV did not respond in time. Check that it is awake and connected to the same Wi-Fi.";
            if(p instanceof ConnectException||p instanceof UnknownHostException||p instanceof NoRouteToHostException)
                return "The TV could not be reached. Check its IP address, Wi-Fi connection and Android TV Remote Service.";
        }
        return "The TV connection could not be established. Check the TV and Wi-Fi, or copy the error for troubleshooting.";
    }
}
