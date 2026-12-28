package dev.droptv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongConsumer;

import dev.droptv.adb.AdbClient;
import dev.droptv.files.FileSender;
import dev.droptv.install.Installer;

/**
 * The activity binds for UI state. A user-selected TV session stays foreground
 * across activity stops, with explicit disconnect and serialized ADB traffic.
 */
public final class TransferService extends Service {
    static final String CONNECT = "connect", SEND = "send", INSTALL = "install", APPS = "apps", TERMINAL = "terminal", DISCONNECT = "disconnect";
    static final EventLog LOG = new EventLog();
    static final TerminalBuffer TERMINAL_OUTPUT = new TerminalBuffer();
    private static final String CHANNEL = "transfers";
    private static final int NOTIFICATION = 42;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile AdbClient client;
    private NotificationManager notifications;
    private PowerManager.WakeLock wakeLock;
    private Job active;
    private int lastStart;
    private volatile boolean destroyed;
    private volatile Session session;
    private boolean foreground, heartbeatRunning, disconnectAfterJob;
    private final Runnable heartbeat = this::heartbeat;
    boolean online;

    /** The identity of the TV explicitly selected and authenticated by the user. */
    private static final class Session {
        final Endpoint target;
        final String serial, model, name;
        Session(Endpoint target, String serial, String model, String name) {
            this.target = target; this.serial = serial; this.model = model; this.name = name;
        }
    }

    // Main-thread UI state. An empty model means there is no established connection.
    String model = "", address = "", stage = "", detail = "", result = "";
    boolean error;
    int percent = -1;
    Runnable listener;

    final class LocalBinder extends Binder {
        TransferService service() { return TransferService.this; }
    }

    @Override public IBinder onBind(Intent intent) { return new LocalBinder(); }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "TV activity", NotificationManager.IMPORTANCE_LOW));
        wakeLock = getSystemService(PowerManager.class).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "droptv:operation");
        wakeLock.setReferenceCounted(false);
    }

    boolean busy() { return active != null; }
    boolean terminalBusy() { return active != null && TERMINAL.equals(active.action); }
    boolean shellSession() { return terminalBusy() && active.shellInput != null; }
    boolean shellReady() { return shellSession() && !active.cancelled && active.shellInput.ready(); }

    void shellLine(String text) {
        if (!shellReady()) throw new IllegalArgumentException("Wait for the interactive shell to open.");
        if (text.indexOf('\0') >= 0 || text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 3500)
            throw new IllegalArgumentException("Input is invalid or too long.");
        // Serialize the accepted local input annotation with incoming TV output.
        // The bounded queue offer is non-blocking; the socket writer remains off the UI thread.
        synchronized (TERMINAL_OUTPUT) {
            if (!active.shellInput.offer(text + "\n"))
                throw new IllegalArgumentException("Shell input queue is full. Try again.");
            TERMINAL_OUTPUT.recordInput(text);
        }
        changed();
    }

    void shellControl(char control) {
        synchronized (TERMINAL_OUTPUT) {
            if (!shellReady() || !active.shellInput.offer(String.valueOf(control)))
                throw new IllegalArgumentException("Shell input is not ready. Try again.");
            TERMINAL_OUTPUT.recordControl(control == 3 ? "Ctrl+C" : control == 4 ? "Ctrl+D" : "Control input");
        }
        changed();
    }
    boolean connected() { return !model.isEmpty(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        lastStart = startId;
        if (intent == null || intent.getAction() == null) {
            if (!connected() && !busy()) stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if (DISCONNECT.equals(intent.getAction())) {
            if (busy()) {
                disconnectAfterJob = true;
                cancel();
            } else disconnect();
            return START_NOT_STICKY;
        }
        if (busy()) return START_NOT_STICKY;
        main.removeCallbacks(heartbeat);
        active = new Job(intent);
        error = false;
        result = detail = "";
        percent = -1;
        stage = CONNECT.equals(intent.getAction()) ? "Connecting…"
                : TERMINAL.equals(intent.getAction()) ? (active.shellInput != null ? "Opening TV shell…" : "Running TV command…") : "Preparing files…";
        enterForeground();
        wakeLock.acquire(60 * 60 * 1000L);
        changed();
        worker.execute(active);
        return START_NOT_STICKY;
    }

    private void enterForeground() {
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(NOTIFICATION, notification());
        foreground = true;
    }

    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, TransferService.class).setAction(DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setContentTitle(busy() ? stage : online ? "Connected to " + model : "TV connection paused")
                .setContentText(busy() ? (detail.isEmpty() ? getString(R.string.app_name) : detail)
                        : online ? address : "Will reconnect when reachable")
                .setSmallIcon(R.drawable.ic_tv).setContentIntent(open)
                .setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(R.drawable.ic_tv, "Disconnect", stop).build());
        if (busy()) builder.setProgress(100, Math.max(0, percent), percent < 0);
        return builder.build();
    }

    private void updateNotification() {
        if (foreground) notifications.notify(NOTIFICATION, notification());
    }

    private void leaveForeground() {
        main.removeCallbacks(heartbeat);
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
        }
        stopSelfResult(lastStart);
    }

    void disconnect() {
        if (busy()) return;
        main.removeCallbacks(heartbeat);
        session = null; // invalidate any heartbeat that is currently connecting
        online = false;
        AdbClient old = client;
        client = null;
        if (old != null) old.close(); // close is safe from another thread
        LOG.add("Disconnected from " + address);
        model = address = result = "";
        leaveForeground();
        changed();
    }

    private void scheduleHeartbeat(long delay) {
        main.removeCallbacks(heartbeat);
        if (!destroyed && session != null && !busy()) main.postDelayed(heartbeat, delay);
    }

    private void heartbeat() {
        Session target = session;
        if (destroyed || target == null || busy() || heartbeatRunning) return;
        heartbeatRunning = true;
        worker.execute(() -> {
            boolean alive = false;
            try {
                ensureConnection(target, false, null);
                alive = true;
            } catch (IOException | RuntimeException ignored) { }
            final boolean success = alive;
            main.post(() -> {
                heartbeatRunning = false;
                if (destroyed || session != target || busy()) return;
                if (online != success) {
                    online = success;
                    LOG.add(success ? "Connection restored to " + model
                            : "TV connection interrupted; will retry automatically.");
                    updateNotification();
                    changed();
                }
                scheduleHeartbeat(success ? 10_000 : 30_000);
            });
        });
    }

    private void checkSession(Session target, Job job) throws IOException {
        if (destroyed || target == null || session != target) throw new IOException("TV session ended.");
        if (job != null) job.checkCancelled();
    }

    /** Called only on the single worker. Any reconnect uses the authorized key and verifies the target. */
    private void ensureConnection(Session target, boolean force, Job job) throws IOException {
        checkSession(target, job);
        AdbClient old = client;
        if (!force && old != null && !old.isClosed() && ConnectionRecovery.healthy(old::ping)) return;
        if (old != null) old.close();
        checkSession(target, job);
        if (job != null) job.progress("Reconnecting to TV", 0, -1);
        AdbClient fresh = null;
        try {
            fresh = new AdbClient(Identity.load());
            client = fresh; // a user disconnect or cancellation can interrupt the handshake
            checkSession(target, job);
            fresh.connect(target.target.ip, target.target.port, () -> {}, false);
            String serial = stableSerial(fresh.shell("getprop ro.serialno", 5_000));
            String hardware = fresh.shell("getprop ro.product.model", 5_000).trim();
            if ((!target.serial.isEmpty() && !target.serial.equals(serial))
                    || (!target.model.isEmpty() && !target.model.equals(hardware)))
                throw new IOException("A different TV is at this address. Disconnect and select it again.");
            checkSession(target, job);
            if (job != null) job.log("ADB connection restored to " + target.name);
        } catch (IOException | RuntimeException e) {
            if (fresh != null) fresh.close();
            throw e;
        } catch (java.security.GeneralSecurityException e) {
            if (fresh != null) fresh.close();
            throw new IOException("Could not access the ADB authorization key.", e);
        }
    }

    private static String stableSerial(String value) {
        String s = value == null ? "" : value.trim();
        return s.matches("[A-Za-z0-9._-]{1,100}") && !s.equalsIgnoreCase("unknown")
                && !s.equalsIgnoreCase("null") ? s : "";
    }

    void cancel() {
        Job job = active;
        if (job == null || job.cancelled) return;
        job.cancelled = true;
        stage = "Cancelling…";
        changed();
        if (TERMINAL.equals(job.action)) {
            if (client != null) client.close();
            return;
        }
        // Allow cooperative cancellation first so the worker can remove a staged
        // file or abandon an install session. A stalled socket needs a hard close.
        main.postDelayed(() -> {
            if (active == job && client != null) client.close();
        }, connected() ? 2500 : 0);
    }

    private void changed() {
        if (!destroyed && listener != null) listener.run();
    }

    private void finish(Job job, String message, boolean failed) {
        if (destroyed || job != active) return;
        if (CONNECT.equals(job.action)) session = failed || job.cancelled ? null : job.connectedSession;
        Session current = session;
        online = current != null && client != null && !client.isClosed();
        if (current == null) {
            if (client != null) client.close();
            client = null;
            model = address = "";
        } else {
            model = current.name;
            address = current.target.toString();
        }
        error = failed;
        if (TERMINAL.equals(job.action)) {
            TERMINAL_OUTPUT.finish(message);
            // Commands and their output may contain private data; keep them out of Logs.
            result = "";
            error = false;
        } else {
            LOG.add((failed ? "Error • " : "") + message);
            result = !failed && CONNECT.equals(job.action) && connected() ? "" : message;
        }
        active = null;
        if (wakeLock.isHeld()) wakeLock.release();
        if (disconnectAfterJob) {
            disconnectAfterJob = false;
            disconnect();
            return;
        }
        if (current == null) leaveForeground();
        else {
            updateNotification();
            scheduleHeartbeat(online ? 10_000 : 1_000);
        }
        changed();
    }

    @Override public void onTimeout(int startId, int fgsType) {
        cancel();
        if (client != null) client.close();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        destroyed = true;
        main.removeCallbacks(heartbeat);
        session = null;
        listener = null;
        if (active != null) active.cancelled = true;
        if (client != null) client.close();
        worker.shutdownNow();
        if (wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    private final class Job implements Runnable, Installer.Device {
        final String action;
        final Intent intent;
        final AdbClient.ShellInput shellInput;
        volatile boolean cancelled;
        String tvName = model, endpoint = address;
        final Session selectedSession = session;
        Session connectedSession;
        String file = "", previousStage = "";
        long lastUpdate, lastNotification;
        final Batch batch = new Batch();
        String lastItem;

        Job(Intent intent) {
            this.intent = intent;
            action = intent.getAction();
            shellInput = TERMINAL.equals(action) && intent.getBooleanExtra("interactive", false)
                    ? new AdbClient.ShellInput() : null;
        }

        @Override public void run() {
            try {
                String message = CONNECT.equals(action) ? connect()
                        : TERMINAL.equals(action) ? terminal() : transfer();
                main.post(() -> finish(this, message, batch.failed != 0));
            } catch (Exception failure) {
                boolean stopped = cancelled || failure instanceof CancellationException;
                String message = TERMINAL.equals(action)
                        ? (stopped ? "Stopped. Check the TV for any changes." : terminalError(failure))
                        : stopped ? "Cancelled." : explain(failure);
                if (batch.completed > 0 || batch.failed > 1) {
                    message += " " + batch.summary(!SEND.equals(action));
                }
                String finalMessage = message;
                main.post(() -> finish(this, finalMessage, !stopped));
            }
        }

        private String explain(Exception failure) {
            log(failure.toString());
            if (failure instanceof ConnectException || failure instanceof NoRouteToHostException) {
                return "Can’t reach the TV. Check Wi-Fi, the address and network debugging.";
            }
            String reason = failure.getMessage();
            if (reason == null || reason.trim().isEmpty()) return "Operation failed. Check Logs for details.";
            if (reason.contains("debugging approval") || reason.contains("different TV")
                    || reason.startsWith("App installed, but")) return reason;
            if (!CONNECT.equals(action) && (client == null || client.isClosed()))
                return "Connection interrupted. Send App to TV will reconnect. Check the TV for the result before retrying.";
            return reason.length() > 180 ? reason.substring(0, 177) + "…" : reason;
        }

        private String connect() throws Exception {
            Endpoint target = new Endpoint(intent.getStringExtra("ip"), intent.getStringExtra("port"));
            endpoint = target.toString();
            log("$ adb connect " + endpoint);
            client = new AdbClient(Identity.load());
            checkCancelled();
            client.connect(target.ip, target.port, () -> {
                log("Waiting for approval on the TV");
                progress("Allow debugging on your TV", 0, -1);
            });
            try {
                String modelName = shell("getprop ro.product.model").trim();
                String serial = stableSerial(shell("getprop ro.serialno"));
                checkCancelled();
                // Read the user-visible TV name only after the user has approved ADB.
                String configured = "";
                try {
                    String value = shell("settings get global device_name").trim();
                    String lower = value.toLowerCase(java.util.Locale.ROOT);
                    if (!value.contains("\n") && !lower.startsWith("error")
                            && !lower.startsWith("exception") && !lower.startsWith("permission")
                            && !lower.startsWith("unknown"))
                        configured = DeviceNames.clean(value);
                } catch (IOException optional) {
                    if (client == null || client.isClosed()) throw optional;
                }
                checkCancelled();
                tvName = DeviceNames.first(configured, intent.getStringExtra("discovered_name"), modelName);
                if (tvName.isEmpty()) tvName = "Android TV";
                String deviceId = DeviceNames.adbId(intent.getStringExtra("device_id"));
                android.content.SharedPreferences.Editor prefs = getSharedPreferences("tv", MODE_PRIVATE).edit()
                        .putString("ip", target.ip).putString("port", String.valueOf(target.port))
                        .putString("name", tvName).putString("device_id", deviceId);
                if (!deviceId.isEmpty()) prefs.putString("device_name:" + deviceId, tvName);
                prefs.apply();
                connectedSession = new Session(target, serial, modelName, tvName);
                return "Connected to " + tvName + " at " + endpoint;
            } finally {
                if (tvName.isEmpty()) client.close();
            }
        }

        private String terminal() throws IOException {
            if (selectedSession == null) throw new IOException("Connect to the TV first.");
            String target = selectedSession.name + " (" + selectedSession.target + ")";
            String command = shellInput == null ? TerminalBuffer.normalize(intent.getStringExtra("command")) : "";
            if (shellInput == null) TERMINAL_OUTPUT.start(target, command);
            else TERMINAL_OUTPUT.startSession(target);
            main.post(() -> changed());
            ensureConnection(selectedSession, false, this);
            checkCancelled();
            TerminalText filter = new TerminalText();
            java.util.concurrent.atomic.AtomicBoolean refreshPending = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.function.Consumer<String> receive = output -> {
                checkCancelled();
                TERMINAL_OUTPUT.append(filter.clean(output));
                // Always flush the final chunk, even if the interactive prompt
                // stays idle after a burst of output.
                if (refreshPending.compareAndSet(false, true))
                    main.postDelayed(() -> {
                        refreshPending.set(false);
                        if (active == this) changed();
                    }, 70);
            };
            if (shellInput != null) {
                client.interactiveShell(shellInput, receive, () -> {
                    checkCancelled();
                    progress("Interactive TV shell", 0, -1);
                    main.post(() -> {
                        if (active == this && !cancelled) {
                            online = true;
                            updateNotification();
                            changed();
                        }
                    });
                });
                checkCancelled();
                return "Interactive shell closed";
            }
            progress("Running TV command", 0, -1);
            long start = SystemClock.elapsedRealtime();
            Integer exit = client.shellCommand(command, receive);
            checkCancelled();
            String elapsed = String.format(java.util.Locale.ROOT, "%.2fs", (SystemClock.elapsedRealtime() - start) / 1000.0);
            return exit == null ? "Command finished • " + elapsed + " • exit status unavailable"
                    : "Exit code " + exit + " • " + elapsed;
        }

        private String terminalError(Exception failure) {
            if (client == null || client.isClosed())
                return "Connection interrupted or idle timeout. Command not retried; check TV before retrying.";
            String reason = failure.getMessage();
            return reason == null ? "Command failed." : "Error: " + reason;
        }

        private String transfer() throws IOException {
            if (selectedSession == null) throw new IOException("Connect to the TV first.");
            ensureConnection(selectedSession, false, this);
            ClipData files = intent.getClipData();
            String[] apps = intent.getStringArrayExtra(APPS);
            boolean phone = APPS.equals(action);
            int count = phone ? (apps == null ? 0 : apps.length)
                    : (files == null ? 0 : files.getItemCount());
            batch.run(count, i -> {
                String prefix = (i + 1) + "/" + count + "  ·  ";
                file = prefix + (phone ? apps[i] : "Reading selection");
                previousStage = "";
                progress("Preparing", 0, -1);
                ensureConnection(selectedSession, false, this);
                if (phone) {
                    log("Installing " + file);
                    Installer.installApp(PhoneApps.packages(getPackageManager(), apps[i]),
                            this, this::progress);
                    lastItem = apps[i];
                } else {
                    Documents doc = new Documents(getContentResolver(), files.getItemAt(i).getUri());
                    file = prefix + doc.name;
                    if (SEND.equals(action)) {
                        log("Sending " + file);
                        progress("Sending files", 0, doc.size);
                        try (InputStream in = doc.open()) {
                            lastItem = FileSender.send(this, in, doc.name, doc.size,
                                    n -> progress("Sending files", n, doc.size));
                        }
                        log("Saved to /sdcard/Download/" + lastItem);
                        return;
                    }
                    log("Installing " + file);
                    doc.install(getCacheDir(), this, this::progress);
                    lastItem = doc.name;
                }
                log("Installed " + file);
            }, () -> cancelled, () -> client == null || client.isClosed(),
                    (i, e) -> log("Failed " + file + " • " + e));
            if (count > 1) return batch.summary(!SEND.equals(action));
            return SEND.equals(action) ? lastItem + " sent to Downloads."
                    : "Installed " + lastItem + " on your TV.";
        }

        @Override public String shell(String command) throws IOException {
            if (!command.startsWith("rm -f ") && !command.startsWith("pm install-abandon ")) {
                checkCancelled();
            }
            boolean recovering = !CONNECT.equals(action) && selectedSession != null && !cancelled;
            // Package staging may follow seconds of reading an APK from the phone.
            // Probe immediately before the first real operation, not only when selection begins.
            if (recovering && ConnectionRecovery.preflightCommand(command))
                ensureConnection(selectedSession, false, this);
            log("$ adb shell " + command);
            if (client == null) throw new IOException("TV disconnected.");
            String output = recovering ? ConnectionRecovery.once(command, () -> client.shell(command),
                    () -> client == null || client.isClosed(),
                    () -> ensureConnection(selectedSession, true, this)) : client.shell(command);
            if (!output.trim().isEmpty()) log(output);
            return output;
        }

        @Override public void push(InputStream input, String path, LongConsumer progress) throws IOException {
            checkCancelled();
            log("$ adb push [stream] " + path);
            if (client == null || client.isClosed()) throw new IOException("TV disconnected.");
            client.push(input, path, progress);
        }

        private void log(String text) {
            main.post(() -> {
                LOG.add(text);
                changed();
            });
        }

        private void checkCancelled() {
            if (cancelled) throw new CancellationException();
        }

        private void progress(String title, long sent, long total) {
            checkCancelled();
            long now = SystemClock.elapsedRealtime();
            if (previousStage.equals(title) && now - lastUpdate < 90 && sent != total) return;
            lastUpdate = now;
            previousStage = title;
            int value = total <= 0 ? -1 : (int) Math.min(100, sent * 100.0 / total);
            String info = file.isEmpty() ? endpoint : file;
            boolean notify = now - lastNotification > 500;
            if (notify) lastNotification = now;
            main.post(() -> {
                if (cancelled || active != this || destroyed) return;
                stage = title;
                detail = info;
                percent = value;
                if (notify && notifications.areNotificationsEnabled()) {
                    notifications.notify(NOTIFICATION, notification());
                }
                changed();
            });
        }
    }
}
