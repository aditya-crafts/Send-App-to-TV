package com.aditya.sendapptotv;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Foreground scan: verify ADB independently, then join TV advertisements by local IP. */
final class TvDiscovery {
    interface Listener {
        void found(Endpoint endpoint, String name, String identity);
        void finished(String status);
    }

    private static final String ADB = "_adb._tcp.";
    private static final String REMOTE2 = "_androidtvremote2._tcp.";
    private static final String REMOTE1 = "_androidtvremote._tcp.";
    private static final String CAST = "_googlecast._tcp.";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NsdManager nsd;
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(32);
    private final ExecutorService mdnsPool = Executors.newFixedThreadPool(4);
    private final ExecutorService metadataPool = Executors.newFixedThreadPool(4);
    private final ExecutorService ssdpPool = Executors.newSingleThreadExecutor();
    private final ArrayDeque<Service> pending = new ArrayDeque<>();
    private final List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
    private final Set<String> seenServices = new HashSet<>();
    private final Set<String> lookups = new HashSet<>();
    private final Map<String, URI> descriptions = new HashMap<>();
    private final DiscoveryCatalog catalog = new DiscoveryCatalog();
    private Network network;
    private String ownIp;
    private int prefix;
    private volatile boolean stopped;
    private volatile DatagramSocket ssdpSocket;
    private boolean resolving, scanComplete, ssdpComplete;
    private int metadataInFlight, mdnsInFlight;
    private long startedAt;
    private final Runnable finish = this::complete;
    private final Runnable earliestFinish = this::maybeFinish;

    private static final class Service {
        final String type;
        final NsdServiceInfo info;
        Service(String type, NsdServiceInfo info) { this.type = type; this.info = info; }
    }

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
        startedAt = SystemClock.elapsedRealtime();
        main.postDelayed(finish, 15000);
        main.postDelayed(earliestFinish, 9000);
        // Launch the friendly-name discovery first. ADB service identifiers are not TV names.
        for (String type : new String[]{REMOTE2, REMOTE1, CAST, ADB}) discover(type);
        ssdpPool.execute(this::searchSsdp);
        List<String> candidates = LanProbe.candidates(ownIp, prefix);
        AtomicInteger remaining = new AtomicInteger(candidates.size());
        scanComplete = candidates.isEmpty();
        for (String address : candidates) {
            pool.execute(() -> {
                try {
                    if (!stopped && !Thread.currentThread().isInterrupted())
                        probe(new Endpoint(address, "5555"), 550);
                } finally {
                    if (remaining.decrementAndGet() == 0) main.post(() -> {
                        scanComplete = true;
                        maybeFinish();
                    });
                }
            });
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
            if (!(address.getAddress() instanceof Inet4Address) || address.getAddress().isLoopbackAddress()) continue;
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

    private boolean local(String ip) {
        try { return !ip.equals(ownIp) && LanProbe.sameSubnet(ownIp, ip, prefix); }
        catch (RuntimeException ignored) { return false; }
    }

    private void probe(Endpoint endpoint, int timeout) {
        if (stopped) return;
        LanProbe.Reply reply = LanProbe.inspect(() -> network.getSocketFactory().createSocket(), endpoint, timeout);
        if (reply != null) main.post(() -> {
            if (stopped) return;
            catalog.confirm(endpoint, reply.model);
            publish(endpoint.ip);
            // Try a standard, read-only DIAL description only on confirmed ADB hosts.
            if (!catalog.hasStrongName(endpoint.ip)) {
                fetchDescription(endpoint.ip, descriptions.get(endpoint.ip));
                fetchDescription(endpoint.ip, LocalNameLookup.safeUri(
                        "http://" + endpoint.ip + ":8008/ssdp/device-desc.xml", endpoint.ip));
            }
        });
    }

    private void publish(String ip) {
        if (stopped) return;
        for (Endpoint endpoint : catalog.at(ip))
            listener.found(endpoint, catalog.name(endpoint), catalog.identity(endpoint));
    }

    private void note(String ip, String name, int priority) {
        if (stopped || !local(ip)) return;
        catalog.advertise(ip, name, priority);
        publish(ip);
    }

    private void discover(String type) {
        if (nsd == null) return;
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onStartDiscoveryFailed(String t, int code) { }
            @Override public void onStopDiscoveryFailed(String t, int code) { }
            @Override public void onServiceLost(NsdServiceInfo info) { }
            @Override public void onServiceFound(NsdServiceInfo info) {
                main.post(() -> {
                    if (stopped || seenServices.size() >= 96
                            || !seenServices.add(type + "|" + info.getServiceName())) return;
                    // Name services take precedence over queued raw ADB advertisements.
                    Service service = new Service(type, info);
                    if (type.equals(ADB)) pending.addLast(service);
                    else pending.addFirst(service);
                    resolveNext();
                });
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 33)
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, network, main::post, listener);
            else nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
            listeners.add(listener);
        } catch (RuntimeException ignored) { }
    }

    @SuppressWarnings("deprecation")
    private void resolveNext() {
        if (stopped || resolving || pending.isEmpty()) return;
        resolving = true;
        Service service = pending.removeFirst();
        try {
            nsd.resolveService(service.info, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo info, int code) {
                    main.post(() -> { resolving = false; resolveNext(); maybeFinish(); });
                }
                @Override public void onServiceResolved(NsdServiceInfo info) {
                    main.post(() -> {
                        resolving = false;
                        if (stopped) return;
                        List<InetAddress> hosts = new ArrayList<>();
                        if (Build.VERSION.SDK_INT >= 34) hosts.addAll(info.getHostAddresses());
                        if (hosts.isEmpty() && info.getHost() != null) hosts.add(info.getHost());
                        for (InetAddress host : hosts) {
                            if (host instanceof Inet4Address && local(host.getHostAddress()))
                                resolved(service.type, info, host.getHostAddress());
                        }
                        resolveNext();
                        maybeFinish();
                    });
                }
            });
        } catch (RuntimeException ignored) {
            resolving = false;
            resolveNext();
        }
    }

    private void resolved(String type, NsdServiceInfo info, String ip) {
        if (type.equals(ADB)) {
            try {
                Endpoint endpoint = new Endpoint(ip, String.valueOf(info.getPort()));
                catalog.identify(endpoint, info.getServiceName());
                publish(ip);
                mdnsInFlight++;
                mdnsPool.execute(() -> {
                    try { probe(endpoint, 900); }
                    finally { main.post(() -> { mdnsInFlight--; maybeFinish(); }); }
                });
            } catch (IllegalArgumentException | RejectedExecutionException ignored) { }
        } else if (type.equals(CAST)) {
            String name = DeviceNames.txt(info.getAttributes(), "fn", "friendlyName", "name");
            note(ip, name, DeviceNames.CAST_NAME);
            note(ip, DeviceNames.txt(info.getAttributes(), "md", "model"), DeviceNames.CAST_INSTANCE);
            // Cast service instance names often contain a UUID; prefer the TXT friendlyName.
        } else {
            String name = DeviceNames.first(DeviceNames.txt(info.getAttributes(),
                    "fn", "friendlyName", "name", "deviceName"), info.getServiceName());
            note(ip, name, DeviceNames.REMOTE);
        }
    }

    private void searchSsdp() {
        try (DatagramSocket socket = new DatagramSocket(null)) {
            ssdpSocket = socket;
            if (stopped) return;
            network.bindSocket(socket);
            socket.bind(new InetSocketAddress(InetAddress.getByName(ownIp), 0));
            socket.setSoTimeout(450);
            InetSocketAddress multicast = new InetSocketAddress("239.255.255.250", 1900);
            for (String target : new String[]{"urn:dial-multiscreen-org:service:dial:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:1"}) {
                String query = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n"
                        + "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + target + "\r\n\r\n";
                byte[] bytes = query.getBytes(StandardCharsets.US_ASCII);
                socket.send(new DatagramPacket(bytes, bytes.length, multicast));
            }
            long end = SystemClock.elapsedRealtime() + 4500;
            int responses = 0;
            while (!stopped && SystemClock.elapsedRealtime() < end && responses < 80) {
                try {
                    byte[] bytes = new byte[8192];
                    DatagramPacket packet = new DatagramPacket(bytes, bytes.length);
                    socket.receive(packet);
                    responses++;
                    String ip = packet.getAddress().getHostAddress();
                    if (!(packet.getAddress() instanceof Inet4Address) || !local(ip)) continue;
                    URI uri = LocalNameLookup.location(new String(packet.getData(), packet.getOffset(),
                            packet.getLength(), StandardCharsets.US_ASCII), ip);
                    if (uri != null) main.post(() -> {
                        if (stopped) return;
                        descriptions.putIfAbsent(ip, uri);
                        if (catalog.verified(ip) && !catalog.hasStrongName(ip)) fetchDescription(ip, uri);
                    });
                } catch (java.net.SocketTimeoutException ignored) { }
            }
        } catch (Exception ignored) { }
        finally {
            ssdpSocket = null;
            main.post(() -> { ssdpComplete = true; maybeFinish(); });
        }
    }

    private void fetchDescription(String ip, URI uri) {
        if (stopped || uri == null || !catalog.verified(ip) || !local(ip) || lookups.size() >= 80
                || !lookups.add(uri.toASCIIString())) return;
        metadataInFlight++;
        metadataPool.execute(() -> {
            String name = LocalNameLookup.fetch(() -> network.getSocketFactory().createSocket(), ip, uri);
            main.post(() -> {
                metadataInFlight--;
                if (!stopped) note(ip, name, DeviceNames.DIAL);
                maybeFinish();
            });
        });
    }

    private void maybeFinish() {
        if (!stopped && scanComplete && ssdpComplete && !resolving && pending.isEmpty()
                && metadataInFlight == 0 && mdnsInFlight == 0
                && SystemClock.elapsedRealtime() - startedAt >= 9000) complete();
    }

    private void complete() {
        if (stopped) return;
        String status = prefix < 24 ? "Scan complete (nearby /24 and mDNS)." : "Scan complete.";
        stop();
        listener.finished(status);
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        main.removeCallbacks(finish);
        main.removeCallbacks(earliestFinish);
        if (nsd != null) for (NsdManager.DiscoveryListener listener : listeners) {
            try { nsd.stopServiceDiscovery(listener); } catch (RuntimeException ignored) { }
        }
        listeners.clear();
        pending.clear();
        DatagramSocket socket = ssdpSocket;
        if (socket != null) socket.close();
        pool.shutdownNow();
        mdnsPool.shutdownNow();
        metadataPool.shutdownNow();
        ssdpPool.shutdownNow();
    }
}
