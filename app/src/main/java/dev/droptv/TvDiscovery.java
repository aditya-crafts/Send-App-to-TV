package dev.droptv;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import java.net.Inet4Address;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** One foreground-only scan session. Results are delivered on the main thread. */
final class TvDiscovery {
    interface Listener {
        void found(Endpoint endpoint, String name);
        void finished(String status);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final NsdManager nsd;
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(32);
    private final ExecutorService mdnsPool = Executors.newFixedThreadPool(4);
    private final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    private Network network;
    private String ownIp;
    private int prefix;
    private boolean stopped, nsdStarted, resolving;
    private int mdnsCount;
    private boolean scanComplete;
    private final Runnable finish = () -> complete();
    private final Runnable earliestFinish = () -> {
        if (scanComplete) complete();
    };
    private long startedAt;

    TvDiscovery(Context context, Listener listener) {
        nsd = context.getSystemService(NsdManager.class);
        connectivity = context.getSystemService(ConnectivityManager.class);
        this.listener = listener;
    }

    void start() {
        if (!chooseNetwork()) {
            stop();
            listener.finished("Connect to a local Wi-Fi network, then scan again.");
            return;
        }
        startedAt = android.os.SystemClock.elapsedRealtime();
        main.postDelayed(finish, 15000);
        main.postDelayed(earliestFinish, 6500);
        List<String> candidates = LanProbe.candidates(ownIp, prefix);
        AtomicInteger remaining = new AtomicInteger(candidates.size());
        scanComplete = candidates.isEmpty();
        for (String address : candidates) {
            pool.execute(() -> {
                try {
                    if (!Thread.currentThread().isInterrupted()) {
                        probe(new Endpoint(address, "5555"), "", 550);
                    }
                } finally {
                    if (remaining.decrementAndGet() == 0) main.post(() -> {
                        scanComplete = true;
                        if (!stopped && android.os.SystemClock.elapsedRealtime() - startedAt >= 6500)
                            complete();
                    });
                }
            });
        }
        if (nsd != null) {
            try {
                nsd.discoverServices("_adb._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery);
                nsdStarted = true;
            } catch (RuntimeException ignored) { }
        }
    }

    private boolean chooseNetwork() {
        if (connectivity == null) return false;
        Network active = connectivity.getActiveNetwork();
        if (active != null && useNetwork(active)) return true;
        for (Network candidate : connectivity.getAllNetworks())
            if (useNetwork(candidate)) return true;
        return false;
    }

    private boolean useNetwork(Network candidate) {
        NetworkCapabilities caps = connectivity.getNetworkCapabilities(candidate);
        if (caps == null || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return false;
        LinkProperties lp = connectivity.getLinkProperties(candidate);
        if (lp == null) return false;
        for (LinkAddress address : lp.getLinkAddresses()) {
            if (!(address.getAddress() instanceof Inet4Address)
                    || address.getAddress().isLoopbackAddress()) continue;
            int length = address.getPrefixLength();
            if (length < 1 || length > 32) continue;
            try {
                ownIp = new Endpoint(address.getAddress().getHostAddress(), "5555").ip;
                prefix = length;
                network = candidate;
                return true;
            } catch (IllegalArgumentException ignored) { }
        }
        return false;
    }

    private void probe(Endpoint endpoint, String name, int timeout) {
        if (LanProbe.isClassicAdb(() -> network.getSocketFactory().createSocket(), endpoint, timeout)) {
            main.post(() -> { if (!stopped) listener.found(endpoint, name); });
        }
    }

    private final NsdManager.DiscoveryListener discovery = new NsdManager.DiscoveryListener() {
        @Override public void onDiscoveryStarted(String type) { }
        @Override public void onDiscoveryStopped(String type) { }
        @Override public void onStartDiscoveryFailed(String type, int code) { }
        @Override public void onStopDiscoveryFailed(String type, int code) { }
        @Override public void onServiceLost(NsdServiceInfo info) { }
        @Override public void onServiceFound(NsdServiceInfo info) {
            main.post(() -> {
                if (stopped || mdnsCount >= 32) return;
                mdnsCount++;
                pending.add(info);
                resolveNext();
            });
        }
    };

    @SuppressWarnings("deprecation")
    private void resolveNext() {
        if (stopped || resolving || pending.isEmpty()) return;
        resolving = true;
        try {
            nsd.resolveService(pending.remove(), new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo info, int code) {
                    main.post(() -> { resolving = false; resolveNext(); });
                }
                @Override public void onServiceResolved(NsdServiceInfo info) {
                    main.post(() -> {
                        resolving = false;
                        if (stopped) return;
                        if (info.getHost() instanceof Inet4Address) {
                            try {
                                Endpoint endpoint = new Endpoint(info.getHost().getHostAddress(),
                                        String.valueOf(info.getPort()));
                                if (!endpoint.ip.equals(ownIp) && LanProbe.sameSubnet(ownIp, endpoint.ip, prefix)) {
                                    String name = info.getServiceName();
                                    mdnsPool.execute(() -> probe(endpoint, name, 900));
                                }
                            } catch (IllegalArgumentException | RejectedExecutionException ignored) { }
                        }
                        resolveNext();
                    });
                }
            });
        } catch (RuntimeException ignored) {
            resolving = false;
            resolveNext();
        }
    }

    private void complete() {
        if (stopped) return;
        String status = prefix < 24 ? "Scan complete (nearby /24 and mDNS)."
                : "Scan complete.";
        stop();
        listener.finished(status);
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        main.removeCallbacks(finish);
        main.removeCallbacks(earliestFinish);
        if (nsdStarted) {
            try { nsd.stopServiceDiscovery(discovery); } catch (RuntimeException ignored) { }
        }
        pending.clear();
        pool.shutdownNow();
        mdnsPool.shutdownNow();
    }
}
