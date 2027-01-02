package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.provider.Settings;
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
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;
import org.json.JSONObject;
import org.json.JSONException;
import java.io.*;
import java.net.*;
import java.util.*;

/** A temporary, explicitly enabled Wi-Fi receiver. No ADB session is required. */
final class ReceivePanel implements AutoCloseable {
    private final Activity activity;
    private final AlertDialog dialog;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final TextView name, status, detail;
    private final ProgressBar progress;
    private final NsdManager nsd;
    private volatile boolean closed;
    private volatile ServerSocket server;
    private volatile Socket client;
    private boolean registered;
    private int saved;
    private boolean approved;
    private String location;
    private long lastUpdate;
    private String phoneName;
    private final NsdManager.RegistrationListener registration = new NsdManager.RegistrationListener() {
        @Override public void onServiceRegistered(NsdServiceInfo service) {
            ui.post(() -> {
                registered = true;
                if (closed) { unregister(); return; }
                phoneName = service.getServiceName();
                name.setText(phoneName);
                status.setText("Ready to receive automatically");
                detail.setText("On your TV, open Send Files to TV → Send → select files → select this phone. The transfer will start automatically.");
            });
        }
        @Override public void onRegistrationFailed(NsdServiceInfo info, int code) {
            post(() -> fail("Could not advertise this phone on Wi-Fi (error " + code + ")."));
        }
        @Override public void onServiceUnregistered(NsdServiceInfo info) {}
        @Override public void onUnregistrationFailed(NsdServiceInfo info, int code) {}
    };

    ReceivePanel(Activity activity) {
        this.activity = activity;
        location=StoragePrefs.label(activity,StoragePrefs.RECEIVE);
        nsd = (NsdManager) activity.getSystemService(Context.NSD_SERVICE);
        View view = LayoutInflater.from(activity).inflate(R.layout.receive, null, false);
        name = view.findViewById(R.id.receive_name);
        status = view.findViewById(R.id.receive_status);
        detail = view.findViewById(R.id.receive_detail);
        progress = view.findViewById(R.id.receive_progress);
        ((TextView)view.findViewById(R.id.receive_location)).setText("Files are automatically accepted while receiving. Use trusted Wi-Fi only.\n\nSave to: "+location);
        phoneName = deviceName(activity);
        name.setText(phoneName);
        dialog = new AlertDialog.Builder(activity).setTitle("Receive files").setView(view)
                .setPositiveButton("Stop receiving", null).create();
        dialog.setOnDismissListener(d -> close());
        dialog.show();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(this::listen, "wifi-file-receiver").start();
    }

    static String deviceName(Context c) {
        String n = Settings.Global.getString(c.getContentResolver(), "device_name");
        if (n == null || n.trim().isEmpty()) n = Build.MODEL;
        if (n == null || n.trim().isEmpty()) n = "Android";
        n = n.replaceAll("[\\p{Cntrl}]", "").trim();
        while (n.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 44)
            n = n.substring(0, n.offsetByCodePoints(n.length(), -1));
        return n + " (Send App to TV)";
    }

    private LinkAddress wifiAddress() throws IOException {
        ConnectivityManager cm = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null) for (Network network : cm.getAllNetworks()) {
            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            LinkProperties properties = cm.getLinkProperties(network);
            if (properties == null) continue;
            for (LinkAddress link : properties.getLinkAddresses())
                if (link.getAddress() instanceof Inet4Address && !link.getAddress().isLoopbackAddress())
                    return link;
        }
        throw new IOException("Connect your phone and TV to the same Wi-Fi network first.");
    }

    private static boolean localPeer(LinkAddress local, InetAddress peer) {
        byte[] a = local.getAddress().getAddress(), b = peer.getAddress();
        if (a.length != b.length) return false;
        int bits = local.getPrefixLength();
        if (bits < 1 || bits > a.length * 8) return false;
        for (int i = 0; i < bits; i++)
            if (((a[i / 8] ^ b[i / 8]) & (1 << (7 - i % 8))) != 0) return false;
        return true;
    }

    private void listen() {
        try {
            ReceivedFiles storage=new ReceivedFiles(activity);
            location=storage.location();
            LinkAddress address = wifiAddress();
            if (closed) return;
            ServerSocket listener = new ServerSocket();
            server = listener;
            if (closed) { listener.close(); return; }
            try { listener.bind(new InetSocketAddress(address.getAddress(), ReceiveProtocol.PORT), 1); }
            catch (BindException busy) {
                listener.close();
                listener = new ServerSocket();
                server = listener;
                if (closed) { listener.close(); return; }
                listener.bind(new InetSocketAddress(address.getAddress(), 0), 1);
            }
            listener.setSoTimeout(180000);
            final int boundPort = listener.getLocalPort();
            post(() -> advertise(boundPort));
            while (!closed) {
                Socket incoming = listener.accept();
                client = incoming;
                if (closed) { incoming.close(); return; }
                try (Socket socket = incoming) {
                    if (!localPeer(address, socket.getInetAddress())) continue;
                    socket.setSoTimeout(30000);
                    lastUpdate = 0; saved=0; approved=false;
                    ReceiveProtocol.receive(socket.getInputStream(), socket.getOutputStream(),
                            ReceivePanel::decode, storage, observer(socket));
                    final int confirmed=saved;
                    TransferNotifications.post(activity,true,"Files received",confirmed+" file(s) saved to "+location);
                    post(() -> {
                        progress.setProgress(100);
                        status.setText("Received successfully");
                        detail.setText(confirmed + " file(s) saved to " + location +
                                ". Ready for another transfer.");
                    });
                } catch (IOException | RuntimeException error) {
                    final int partial=saved;
                    TransferService.LOG.add("Wi-Fi receive • Error: "+error.toString());
                    final String explanation=FriendlyErrors.describe(error,FriendlyErrors.Area.RECEIVE);
                    if (!closed) {
                        if(approved)TransferNotifications.post(activity,false,"Receive interrupted",partial+" file(s) saved. "+explanation);
                        post(() -> {
                            status.setText("Transfer interrupted");
                            detail.setText(explanation + "\n" + partial + " completed file(s) saved. You can try again.");
                        });
                    }
                } finally { client = null; }
            }
        } catch (SocketTimeoutException e) {
            post(() -> fail("No incoming transfers for 3 minutes. Tap Receive files again to restart."));
        } catch (IOException | RuntimeException e) {
            if (!closed) { TransferService.LOG.add("Wi-Fi receive • Error: "+e.toString()); post(() -> fail(FriendlyErrors.describe(e,FriendlyErrors.Area.RECEIVE))); }
        } finally {
            closeSocket(server);
        }
    }

    private void advertise(int port) {
        if (closed) return;
        try {
            if (nsd == null) throw new IllegalStateException("Network discovery unavailable");
            NsdServiceInfo service = new NsdServiceInfo();
            service.setServiceType(ReceiveProtocol.SERVICE_TYPE);
            service.setServiceName(phoneName);
            service.setPort(port);
            nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, registration);
        } catch (RuntimeException e) { TransferService.LOG.add("Wi-Fi receive discovery • Error: "+e.toString()); fail(FriendlyErrors.describe(e,FriendlyErrors.Area.RECEIVE)); }
    }

    private static Map<String, String> decode(String json) throws IOException {
        try {
            JSONObject parsed = new JSONObject(json);
            Map<String, String> result = new HashMap<>();
            for (String key : new String[]{"name", "count", "size", "type", "directory"}) {
                if (!parsed.isNull(key)) result.put(key, parsed.getString(key));
            }
            return result;
        } catch (JSONException e) { throw new IOException("Malformed transfer metadata", e); }
    }

    private ReceiveProtocol.Observer observer(Socket socket) {
        return new ReceiveProtocol.Observer() {
            private String senderLabel;
            @Override public void approve(String sender, int count, long bytes) throws IOException {
                if (closed || socket.isClosed()) throw new IOException("Receiving stopped");
                approved=true;
                // Opening Receive files is consent to accept transfers during this
                // local, foreground-only receiving session. No per-batch dialog.
                String safe = sender.replaceAll("[\\p{Cntrl}\\p{Cf}]", "").trim();
                if (safe.length() > 80) safe = safe.substring(0, 80);
                senderLabel = (safe.isEmpty() ? "Local device" : safe) + " (" +
                        socket.getInetAddress().getHostAddress() + ")";
                post(() -> {
                    status.setText("Receiving files");
                    progress.setProgress(0);
                    detail.setText("From " + senderLabel + "\n" + count + " file(s) • "
                            + android.text.format.Formatter.formatFileSize(activity, bytes));
                });
            }
            @Override public void progress(String file, int index, int count, long bytes, long total) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastUpdate < 150 && bytes != total) return;
                lastUpdate = now;
                int percent = total == 0 ? 100 : (int) Math.min(100, 100.0 * bytes / total);
                post(() -> {
                    status.setText("Receiving " + index + " of " + count + " • " + percent + "%");
                    progress.setProgress(percent);
                    detail.setText("From " + senderLabel + "\n" + file + "\n" + android.text.format.Formatter.formatFileSize(activity, bytes)
                            + " / " + android.text.format.Formatter.formatFileSize(activity, total));
                });
            }
            @Override public void saved(String file) { saved++; }
        };
    }

    private void post(Runnable action) { ui.post(() -> { if (!closed) action.run(); }); }
    private void fail(String reason) {
        status.setText("Receiver stopped");
        detail.setText(reason);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Close");
        stop();
    }
    private void unregister() {
        if (registered) {
            registered = false;
            try { nsd.unregisterService(registration); } catch (RuntimeException ignored) {}
        }
    }
    private static void closeSocket(Closeable socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
    }
    private void stop() {
        closed = true;
        closeSocket(client);
        closeSocket(server);
        unregister();
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override public void close() {
        stop();
        if (dialog.isShowing()) dialog.dismiss();
    }
}
