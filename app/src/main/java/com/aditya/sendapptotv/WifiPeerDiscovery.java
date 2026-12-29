package com.aditya.sendapptotv;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.util.*;

/** Discover only advertised file receivers on the selected local network. */
final class WifiPeerDiscovery implements AutoCloseable {
    interface Listener {
        void found(String key,String name,Endpoint endpoint);
        void lost(String key);
        void finished(String detail);
    }
    private final NsdManager nsd;
    private final WifiLan lan;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> queue=new ArrayDeque<>();
    private final Set<String> seen=new HashSet<>();
    private boolean closed,resolving,started;
    private final Runnable finish=()->finish("Scan complete. Open Receive on the TV and scan again if needed.");

    private final NsdManager.DiscoveryListener discovery=new NsdManager.DiscoveryListener() {
        public void onDiscoveryStarted(String type) {}
        public void onDiscoveryStopped(String type) {}
        public void onStartDiscoveryFailed(String type,int code) {
            main.post(()->finish("Wi-Fi discovery unavailable ("+code+"). Try manual connection."));
        }
        public void onStopDiscoveryFailed(String type,int code) {}
        public void onServiceFound(NsdServiceInfo info) {
            main.post(()->{
                if(closed || !seen.add(key(info))) return;
                queue.addLast(info); resolve();
            });
        }
        public void onServiceLost(NsdServiceInfo info) {
            main.post(()->{
                if(closed) return;
                String key=key(info);
                seen.remove(key); queue.removeIf(item->key(item).equals(key)); listener.lost(key);
            });
        }
    };

    WifiPeerDiscovery(Context context,WifiLan lan,Listener listener) {
        nsd=context.getSystemService(NsdManager.class); this.lan=lan; this.listener=listener;
    }
    void start() {
        if(nsd==null) { finish("Discovery unavailable. Use manual connection."); return; }
        main.postDelayed(finish,15000);
        try {
            if(Build.VERSION.SDK_INT>=33)
                nsd.discoverServices(ReceiveProtocol.SERVICE_TYPE,NsdManager.PROTOCOL_DNS_SD,lan.network,main::post,discovery);
            else nsd.discoverServices(ReceiveProtocol.SERVICE_TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);
            started=true;
        } catch(RuntimeException e) { finish("Cannot scan this Wi-Fi. Try manual connection."); }
    }
    private static String key(NsdServiceInfo info) { return info.getServiceName()+"|"+info.getServiceType(); }

    @SuppressWarnings("deprecation")
    private void resolve() {
        if(closed||resolving||queue.isEmpty()) return;
        NsdServiceInfo item=queue.removeFirst();
        final String id=key(item);
        resolving=true;
        try {
            nsd.resolveService(item,new NsdManager.ResolveListener() {
                public void onResolveFailed(NsdServiceInfo info,int error) {
                    main.post(()->{ resolving=false; resolve(); });
                }
                public void onServiceResolved(NsdServiceInfo info) {
                    main.post(()->{
                        resolving=false;
                        if(closed) return;
                        if(seen.contains(id)) {
                            List<InetAddress> hosts=new ArrayList<>();
                            if(Build.VERSION.SDK_INT>=34) hosts.addAll(info.getHostAddresses());
                            if(hosts.isEmpty()&&info.getHost()!=null) hosts.add(info.getHost());
                            for(InetAddress host:hosts) {
                                if(!(host instanceof Inet4Address)) continue;
                                try {
                                    Endpoint endpoint=new Endpoint(host.getHostAddress(),String.valueOf(info.getPort()));
                                    if(lan.allows(endpoint)) {
                                        listener.found(id,WifiPeerRules.name(info.getServiceName()),endpoint); break;
                                    }
                                } catch(IllegalArgumentException ignored) {}
                            }
                        }
                        resolve();
                    });
                }
            });
        } catch(RuntimeException ignored) { resolving=false; resolve(); }
    }

    private void finish(String detail) {
        if(closed) return;
        close(); listener.finished(detail);
    }
    @Override public void close() {
        if(closed) return;
        closed=true; main.removeCallbacks(finish); queue.clear(); seen.clear();
        if(started&&nsd!=null) try { nsd.stopServiceDiscovery(discovery); } catch(RuntimeException ignored) {}
    }
}
