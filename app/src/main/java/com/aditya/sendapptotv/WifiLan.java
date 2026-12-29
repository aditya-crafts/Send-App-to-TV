package com.aditya.sendapptotv;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.io.IOException;

/** Use only an actual local Wi-Fi/Ethernet network, never mobile data or a VPN. */
final class WifiLan {
    final Network network;
    final String own;
    final int prefix;
    private WifiLan(Network network,String own,int prefix) {
        this.network=network; this.own=own; this.prefix=prefix;
    }

    static WifiLan find(Context context) {
        ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
        if(cm==null) return null;
        WifiLan active=on(cm,cm.getActiveNetwork());
        if(active!=null) return active;
        for(Network net:cm.getAllNetworks()) {
            WifiLan lan=on(cm,net);
            if(lan!=null) return lan;
        }
        return null;
    }

    private static WifiLan on(ConnectivityManager cm,Network net) {
        if(net==null) return null;
        NetworkCapabilities caps=cm.getNetworkCapabilities(net);
        LinkProperties props=cm.getLinkProperties(net);
        if(caps==null||props==null||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||
                !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))
            return null;
        for(LinkAddress link:props.getLinkAddresses()) {
            InetAddress addr=link.getAddress();
            if(!(addr instanceof Inet4Address)||addr.isLoopbackAddress()||addr.isAnyLocalAddress()) continue;
            int prefix=link.getPrefixLength();
            if(prefix<1||prefix>31) continue;
            try { return new WifiLan(net,new Endpoint(addr.getHostAddress(),"40818").ip,prefix); }
            catch(IllegalArgumentException ignored) {}
        }
        return null;
    }

    boolean allows(Endpoint endpoint) { return WifiPeerRules.allowed(own,endpoint.ip,prefix); }
    Socket socket() throws IOException { return network.getSocketFactory().createSocket(); }
    void connect(Socket socket,Endpoint endpoint) throws IOException {
        if(!allows(endpoint)) throw new IOException("Receiver must be on the same local network.");
        socket.connect(new InetSocketAddress(endpoint.ip,endpoint.port),5000);
        socket.setSoTimeout(45000);
    }
    boolean same(WifiLan other) { return other!=null&&network.equals(other.network)&&own.equals(other.own)&&prefix==other.prefix; }
}
