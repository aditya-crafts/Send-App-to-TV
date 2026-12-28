package dev.droptv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import java.util.LinkedHashMap;
import java.util.Map;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends ThemedActivity {
    private static final int SEND = 101, INSTALL = 102, RECEIVE_STORAGE = 103, INITIAL_STORAGE = 105, WIFI_SEND = 106;
    private boolean permissionDialog;
    private ReceivePanel receiver;
    private EditText ip, port;
    private TextView title, subtitle, result, percent;
    private ProgressBar progress;
    private Button connect;
    private ImageView heroIcon;
    private ScrollView home;
    private View logs, terminal, send, install;
    private LogPanel panel;
    private TerminalPanel terminalPanel;
    private static final int HOME_TAB = 0, TERMINAL_TAB = 1, LOGS_TAB = 2;
    private Link link;
    private AlertDialog picker;
    private int activeTab = HOME_TAB;
    private int lastMode = -1;
    private Button scan, manualToggle, lastDevice;
    private TextView discoveryStatus;
    private LinearLayout deviceList;
    private ProgressBar scanProgress;
    private TvDiscovery discovery;
    private boolean manual, autoScanned;
    private final Map<String, Button> found = new LinkedHashMap<>();
    private final Map<String, String> discoveredNames = new LinkedHashMap<>();
    private final Map<String, String> discoveredIds = new LinkedHashMap<>();

    // Keep the same bound service across a rotation, without retaining the old Activity.
    private static final class Link implements ServiceConnection {
        TransferService service;
        Selection selection;
        String terminalDraft;
        Runnable render;

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((TransferService.LocalBinder) binder).service();
            service.listener = render;
            if (render != null) render.run();
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            if (render != null) render.run();
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        fitWindow();
        home = findViewById(R.id.home);
        logs = findViewById(R.id.logs);
        terminal = findViewById(R.id.terminal);
        ip = findViewById(R.id.ip);
        port = findViewById(R.id.port);
        title = findViewById(R.id.heading);
        subtitle = findViewById(R.id.subtitle);
        result = findViewById(R.id.result);
        progress = findViewById(R.id.progress);
        percent = findViewById(R.id.percent);
        connect = findViewById(R.id.connect);
        heroIcon = findViewById(R.id.hero_icon);
        send = findViewById(R.id.send);
        install = findViewById(R.id.install);
        panel = new LogPanel(this);
        terminalPanel = new TerminalPanel(this, this::runTerminal, () -> startTerminal(null, true), () -> {
            if (link.service != null && link.service.terminalBusy()) link.service.cancel();
        });
        scan = findViewById(R.id.scan);
        manualToggle = findViewById(R.id.manual_toggle);
        lastDevice = findViewById(R.id.last_device);
        discoveryStatus = findViewById(R.id.discovery_status);
        scanProgress = findViewById(R.id.scan_progress);
        deviceList = findViewById(R.id.device_list);
        manual = state != null && state.getBoolean("manual");
        autoScanned = false;
        scan.setOnClickListener(v -> {
            if (discovery != null) {
                stopDiscovery();
                discoveryStatus.setText(found.isEmpty() ? "Scan stopped." : "Scan stopped. Tap a device to connect.");
            } else startDiscovery();
        });
        manualToggle.setOnClickListener(v -> {
            manual = !manual;
            applyManualVisibility();
            if (manual) ip.requestFocus();
            else hideKeyboard();
        });

        SharedPreferences prefs = getSharedPreferences("tv", MODE_PRIVATE);
        ip.setText(prefs.getString("ip", ""));
        port.setText(prefs.getString("port", "5555"));
        port.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            connect.performClick();
            return true;
        });
        findViewById(R.id.help).setOnClickListener(v -> ConnectionHelp.show(this));
        findViewById(R.id.appearance).setOnClickListener(v -> startActivity(new Intent(this, AppearanceActivity.class)));
        findViewById(R.id.home_tab).setOnClickListener(v -> tab(HOME_TAB, true));
        findViewById(R.id.terminal_tab).setOnClickListener(v -> tab(TERMINAL_TAB, true));
        findViewById(R.id.logs_tab).setOnClickListener(v -> tab(LOGS_TAB, true));
        connect.setOnClickListener(v -> connectionAction());
        send.setOnClickListener(v -> choose(SEND));
        findViewById(R.id.wifi_send).setOnClickListener(v -> pickFiles(WIFI_SEND));
        install.setOnClickListener(v -> choose(INSTALL));
        findViewById(R.id.receive).setOnClickListener(v -> receiveFiles());

        link = (Link) getLastNonConfigurationInstance();
        if (link == null) {
            link = new Link();
            getApplicationContext().bindService(new Intent(this, TransferService.class),
                    link, Context.BIND_AUTO_CREATE);
        }
        link.render = this::render;
        if (link.service != null) link.service.listener = link.render;
        terminalPanel.restoreDraft(link.terminalDraft);
        link.terminalDraft = null;
        tab(state == null ? HOME_TAB : state.getInt("tab", state.getBoolean("logs") ? LOGS_TAB : HOME_TAB), false);
        render();
        if (link.selection != null) review(link.selection);
    }

    private void fitWindow() {
        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets padding = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(padding.left, padding.top, padding.right, 0);
                // Give the terminal transcript more space when typing on Android 15+.
                findViewById(R.id.navigation).setVisibility(
                        activeTab == TERMINAL_TAB && insets.isVisible(WindowInsets.Type.ime())
                                ? View.GONE : View.VISIBLE);
                View bottom = findViewById(R.id.bottom_inset);
                ViewGroup.LayoutParams params = bottom.getLayoutParams();
                if (params.height != padding.bottom) {
                    params.height = padding.bottom;
                    bottom.setLayoutParams(params);
                }
                return WindowInsets.CONSUMED;
            });
        }
        if (getResources().getConfiguration().screenWidthDp > 560) {
            float density = getResources().getDisplayMetrics().density;
            findViewById(R.id.pages).getLayoutParams().width = Math.round(560 * density);
            findViewById(R.id.navigation).getLayoutParams().width = Math.round(520 * density);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", activeTab);
        state.putBoolean("manual", manual);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        link.terminalDraft = terminalPanel.draft();
        return link;
    }

    @Override protected void onStart() {
        super.onStart();
        if (!autoScanned && activeTab == HOME_TAB &&
                (link.service == null || (!link.service.connected() && !link.service.busy()))) {
            startDiscovery();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (findViewById(R.id.root) != null) findViewById(R.id.root).post(this::initialPermissions);
    }

    private void initialPermissions() {
        if (isFinishing() || isDestroyed() || isChangingConfigurations() || permissionDialog || !hasWindowFocus()) return;
        SharedPreferences prefs = getSharedPreferences("startup_permissions", MODE_PRIVATE);
        boolean requestable = Build.VERSION.SDK_INT != 29 || android.os.Environment.isExternalStorageLegacy();
        if (!SharedStorage.hasAccess(this) && requestable && !prefs.getBoolean("storage_asked", false)) {
            permissionDialog = true;
            new AlertDialog.Builder(this).setTitle("Allow file access")
                    .setMessage("Send App to TV needs access to shared phone storage to browse APKs and files. Only files you select are sent. You can continue without access and grant it later in the file browser.")
                    .setPositiveButton("Allow", (d,w) -> {
                        prefs.edit().putBoolean("storage_asked",true).apply();
                        permissionDialog = false;
                        SharedStorage.requestAccess(this, INITIAL_STORAGE);
                    }).setNegativeButton("Later", (d,w) -> {
                        prefs.edit().putBoolean("storage_asked",true).apply();
                        permissionDialog = false;
                        findViewById(R.id.root).post(this::initialPermissions);
                    }).setOnCancelListener(d -> {
                        prefs.edit().putBoolean("storage_asked",true).apply();
                        permissionDialog = false;
                    }).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !prefs.getBoolean("notifications_asked", false)) {
            prefs.edit().putBoolean("notifications_asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},104);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && findViewById(R.id.root)!=null) findViewById(R.id.root).post(this::initialPermissions);
    }

    @Override protected void onStop() {
        if (receiver != null) { receiver.close(); receiver = null; }
        if (discovery != null) autoScanned = false;
        stopDiscovery();
        super.onStop();
    }

    @Override protected void onDestroy() {
        stopDiscovery();
        if (picker != null) {
            picker.setOnDismissListener(null);
            picker.dismiss();
        }
        link.render = null;
        if (link.service != null) link.service.listener = null;
        if (!isChangingConfigurations()) getApplicationContext().unbindService(link);
        super.onDestroy();
    }

    private void tab(int page, boolean animate) {
        if (page < HOME_TAB || page > LOGS_TAB) page = HOME_TAB;
        if (animate && activeTab == page) return;
        if (animate) hideKeyboard();
        activeTab = page;
        View selected = page == LOGS_TAB ? logs : page == TERMINAL_TAB ? terminal : home;
        for (View view : new View[]{home, terminal, logs}) {
            view.animate().cancel();
            view.setVisibility(view == selected ? View.VISIBLE : View.GONE);
            view.setAlpha(1f);
            view.setTranslationY(0);
        }
        if (animate) {
            selected.setAlpha(0.5f);
            selected.setTranslationY(8 * getResources().getDisplayMetrics().density);
            selected.animate().translationY(0).alpha(1).setDuration(190).start();
        }
        findViewById(R.id.home_tab).setSelected(page == HOME_TAB);
        findViewById(R.id.terminal_tab).setSelected(page == TERMINAL_TAB);
        findViewById(R.id.logs_tab).setSelected(page == LOGS_TAB);
        if (page != HOME_TAB) {
            if (page == LOGS_TAB) panel.render();
            else {
                terminalPanel.render(link.service);
                terminalPanel.renderOutput();
            }
            if (discovery != null) autoScanned = false;
            stopDiscovery();
        } else if (animate && !autoScanned && (link.service == null ||
                (!link.service.connected() && !link.service.busy()))) startDiscovery();
    }

    private void runTerminal(String command) {
        if (link.service != null && link.service.shellSession()) {
            link.service.shellLine(command);
            return;
        }
        startTerminal(command, false);
    }

    private void startTerminal(String command, boolean interactive) {
        if (link.service == null || !link.service.connected() || link.service.busy())
            throw new IllegalArgumentException("Connect to a TV and wait for the current operation.");
        if (!interactive) hideKeyboard();
        try {
            startForegroundService(new Intent(this, TransferService.class)
                    .setAction(TransferService.TERMINAL).putExtra("command", command)
                    .putExtra("interactive", interactive));
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Could not start the TV command.", error);
        }
    }

    private void applyManualVisibility() {
        boolean disconnected = lastMode == 0 || lastMode == -1;
        findViewById(R.id.fields).setVisibility(disconnected && manual ? View.VISIBLE : View.GONE);
        connect.setVisibility(!disconnected || manual ? View.VISIBLE : View.GONE);
        manualToggle.setText(manual ? "Hide manual connection" : "Manual connection");
    }

    private void showLastDevice() {
        SharedPreferences prefs = getSharedPreferences("tv", MODE_PRIVATE);
        try {
            Endpoint endpoint = new Endpoint(prefs.getString("ip", ""), prefs.getString("port", "5555"));
            Button existing = found.get(endpoint.toString());
            if (existing != null) {
                String name = DeviceNames.first(discoveredNames.get(endpoint.toString()),
                        prefs.getString("name", ""));
                if (!name.isEmpty()) {
                    discoveredNames.put(endpoint.toString(), name);
                    labelDevice(existing, name, endpoint.toString());
                }
                lastDevice.setVisibility(View.GONE);
                return;
            }
            labelDevice(lastDevice, "Reconnect to " + prefs.getString("name", "last device"), endpoint.toString());
            lastDevice.setVisibility(View.VISIBLE);
            lastDevice.setOnClickListener(v -> connectTo(endpoint));
        } catch (IllegalArgumentException e) {
            lastDevice.setVisibility(View.GONE);
        }
    }

    private void startDiscovery() {
        if (discovery != null || isFinishing() || isDestroyed()) return;
        if (link.service != null && (link.service.connected() || link.service.busy())) return;
        autoScanned = true;
        found.clear();
        discoveredNames.clear();
        discoveredIds.clear();
        deviceList.removeAllViews();
        discoveryStatus.setText("Searching your local network…");
        scanProgress.setVisibility(View.VISIBLE);
        scan.setText("Stop scan");
        showLastDevice();
        discovery = new TvDiscovery(this, new TvDiscovery.Listener() {
            @Override public void found(Endpoint endpoint, String name, String identity) {
                addDevice(endpoint, name, identity);
            }
            @Override public void finished(String status) {
                discovery = null;
                scanProgress.setVisibility(View.GONE);
                scan.setText("Scan again");
                discoveryStatus.setText(found.isEmpty()
                        ? status + " No devices found. Enable ADB debugging or connect manually."
                        : status + " Tap a device to connect.");
            }
        });
        discovery.start();
    }

    private void stopDiscovery() {
        if (discovery != null) {
            discovery.stop();
            discovery = null;
            scanProgress.setVisibility(View.GONE);
            scan.setText("Scan again");
        }
    }

    private void addDevice(Endpoint endpoint, String name, String identity) {
        String key = endpoint.toString();
        SharedPreferences prefs = getSharedPreferences("tv", MODE_PRIVATE);
        String id = DeviceNames.adbId(identity);
        if (!id.isEmpty()) discoveredIds.put(key, id);
        String cached = id.isEmpty() ? "" : prefs.getString("device_name:" + id, "");
        boolean last = endpoint.ip.equals(prefs.getString("ip", ""))
                && String.valueOf(endpoint.port).equals(prefs.getString("port", "5555"));
        String previousId = prefs.getString("device_id", "");
        if (last) {
            if (id.isEmpty() || previousId.isEmpty() || id.equals(previousId))
                cached = DeviceNames.first(cached, prefs.getString("name", ""));
            lastDevice.setVisibility(View.GONE);
        }
        String safeName = DeviceNames.first(name, cached);
        if (safeName.isEmpty()) safeName = "ADB device";
        discoveredNames.put(key, safeName);
        Button row = found.get(key);
        if (row == null) {
            row = new Button(this, null, 0, R.style.DeviceAction);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = 0;
            row.setLayoutParams(params);
            row.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            row.setCompoundDrawableTintList(ColorStateList.valueOf(ThemePrefs.color(this, R.color.accent)));
            row.setOnClickListener(v -> connectTo(endpoint));
            deviceList.addView(row);
            found.put(key, row);
        }
        labelDevice(row, safeName, endpoint.toString());
        discoveryStatus.setText(found.size() + (found.size() == 1 ? " device found" : " devices found")
                + ". Tap to connect.");
    }

    private void labelDevice(Button row, String name, String address) {
        SpannableString label = new SpannableString(name + "\n" + address);
        int start = name.length() + 1;
        label.setSpan(new RelativeSizeSpan(0.82f), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new ForegroundColorSpan(ThemePrefs.color(this, R.color.muted)), start, label.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.setText(label);
        row.setContentDescription("Connect: " + name + ", " + address);
    }

    private void connectTo(Endpoint endpoint) {
        TransferService service = link.service;
        if (service == null || service.busy() || service.connected()) return;
        ip.setText(endpoint.ip);
        port.setText(String.valueOf(endpoint.port));
        stopDiscovery();
        hideKeyboard();
        SharedPreferences prefs = getSharedPreferences("tv", MODE_PRIVATE);
        String id = discoveredIds.get(endpoint.toString());
        if (id == null && endpoint.ip.equals(prefs.getString("ip", "")) &&
                String.valueOf(endpoint.port).equals(prefs.getString("port", "5555")))
            id = prefs.getString("device_id", "");
        begin(new Intent(this, TransferService.class).setAction(TransferService.CONNECT)
                .putExtra("ip", endpoint.ip).putExtra("port", String.valueOf(endpoint.port))
                .putExtra("device_id", id)
                .putExtra("discovered_name", discoveredNames.get(endpoint.toString())));
    }

    private void connectionAction() {
        TransferService service = link.service;
        if (service == null) return;
        if (service.busy()) {
            service.cancel();
        } else if (service.connected()) {
            service.disconnect();
        } else {
            try {
                Endpoint endpoint = new Endpoint(ip.getText().toString(), port.getText().toString());
                connectTo(endpoint);
            } catch (IllegalArgumentException e) {
                message(e.getMessage(), true);
            }
        }
    }

    private void choose(int request) {
        if (link.service == null || !link.service.connected()) {
            home.smoothScrollTo(0, 0);
            message("Connect to your TV first.", true);
            if (!autoScanned && discovery == null) startDiscovery();
            return;
        }
        if (link.service.busy()) return;
        pickFiles(request);
    }

    private void receiveFiles() {
        if (Build.VERSION.SDK_INT < 29 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, RECEIVE_STORAGE);
            return;
        }
        if (receiver != null) receiver.close();
        receiver = new ReceivePanel(this);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == INITIAL_STORAGE) { findViewById(R.id.root).post(this::initialPermissions); return; }
        if (request == RECEIVE_STORAGE && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED)
            receiveFiles();
        else if (request == RECEIVE_STORAGE) message("Storage permission is needed to save received files.", true);
    }

    private void pickFiles(int request) {
        Intent intent = new Intent(this, FileBrowserActivity.class)
                .putExtra(FileBrowserActivity.PACKAGES_ONLY, request == INSTALL);
        startActivityForResult(intent, request);
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (code != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (request == LogPanel.EXPORT) {
            if (uri != null) panel.export(uri);
            return;
        }
        if (request == TerminalPanel.EXPORT) {
            if (uri != null) terminalPanel.export(uri);
            return;
        }
        if (request == WIFI_SEND) {
            ClipData chosen = data.getClipData();
            if (chosen == null && uri != null) chosen = ClipData.newRawUri("Wi-Fi files",uri);
            if(chosen != null && chosen.getItemCount()>0) {
                Intent sender = new Intent(this, WifiSendActivity.class);
                sender.setClipData(chosen);
                startActivity(sender);
            }
            return;
        }
        if (request != SEND && request != INSTALL) return;
        String[] apps = data.getStringArrayExtra(TransferService.APPS);
        if (request == INSTALL && apps != null && apps.length > 0) {
            review(new Selection(apps));
            return;
        }
        ClipData files = data.getClipData();
        if (files == null && uri != null) files = ClipData.newRawUri("selection", uri);
        if (files == null || files.getItemCount() == 0) return;
        review(new Selection(request == INSTALL ? TransferService.INSTALL : TransferService.SEND, files));
    }

    private void review(Selection selection) {
        link.selection = selection;
        AlertDialog loading = new AlertDialog.Builder(this).setMessage("Loading selection…")
                .setNegativeButton(R.string.cancel, null).show();
        picker = loading;
        loading.setOnDismissListener(d -> {
            if (picker == loading) link.selection = null;
        });
        new Thread(() -> {
            try {
                selection.load(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !loading.isShowing()) return;
                    loading.setOnDismissListener(null);
                    loading.dismiss();
                    picker = selection.review(this, this::sendSelection);
                    picker.setOnDismissListener(d -> {
                        if (link.selection == selection) link.selection = null;
                    });
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !loading.isShowing()) return;
                    loading.dismiss();
                    message("Couldn’t read the selection. Open the file browser again.", true);
                });
            }
        }, "droptv-picker").start();
    }

    private void sendSelection(Intent task) {
        link.selection = null;
        if (link.service == null || !link.service.connected() || link.service.busy()) {
            message("Connect to your TV and try again.", true);
            return;
        }
        begin(task);
    }

    private void begin(Intent request) {
        try {
            startForegroundService(request);
            home.smoothScrollTo(0, 0);

        } catch (RuntimeException e) {
            TransferService.LOG.add("Error • " + e);
            message("Couldn’t start the task. See Logs for details.", true);
        }
    }

    private void render() {
        if (activeTab == LOGS_TAB) panel.scheduleRefresh();
        if (activeTab == TERMINAL_TAB) terminalPanel.render(link.service);
        TransferService service = link.service;
        connect.setEnabled(service != null);
        boolean busy = service != null && service.busy();
        boolean ready = service != null && service.connected();
        int mode = busy ? 2 : ready ? 1 : 0;
        if (mode != lastMode) {
            if (lastMode != -1 && home.isShown() && home.isLaidOut()) {
                TransitionManager.beginDelayedTransition((ViewGroup) home.getChildAt(0),
                        new ChangeBounds().setDuration(210));
            }
            lastMode = mode;
            heroIcon.setImageResource(ready && !busy ? R.drawable.ic_check : busy ? R.drawable.ic_relay : R.drawable.ic_radar);
            heroIcon.setBackgroundResource(ready && !busy ? R.drawable.bg_mint : R.drawable.bg_soft);
            heroIcon.setImageTintList(ColorStateList.valueOf(ThemePrefs.color(this, ready && !busy ? R.color.teal : R.color.accent)));
            findViewById(R.id.discovery_area).setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
            if (mode != 0) stopDiscovery();
            applyManualVisibility();
            if (mode == 0) {
                discoveryStatus.setText(found.isEmpty() ? "Scan for ADB devices or enter an address manually."
                        : "Tap a device to connect or scan again.");
                showLastDevice();
            }
            findViewById(R.id.progress_area).setVisibility(busy ? View.VISIBLE : View.GONE);
            connect.setText(busy ? R.string.cancel : ready ? R.string.disconnect : R.string.connect);
            connect.setBackgroundResource(mode == 0 ? R.drawable.primary : R.drawable.secondary);
            connect.setTextColor(getColorStateList(mode == 0 ? R.color.button_primary_text : R.color.button_secondary_text));
            for (View tile : new View[]{send, install}) {
                tile.setEnabled(!busy);
                tile.animate().alpha(busy ? 0.5f : 1f).setDuration(170).start();
            }
        }
        if (busy) {
            subtitle.setTextColor(ThemePrefs.color(this, R.color.muted));
            if (!service.stage.contentEquals(title.getText())) title.setText(service.stage);
            String info = service.detail.isEmpty() ? service.address : service.detail;
            if (!info.contentEquals(subtitle.getText())) subtitle.setText(info);
            subtitle.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);
            progress.setIndeterminate(service.percent < 0);
            if (service.percent >= 0) progress.setProgress(service.percent, true);
            percent.setText(service.percent < 0 ? "" : service.percent + "%");
        } else {
            title.setText(ready ? service.model : getString(R.string.connect_heading));
            subtitle.setText(ready ? (service.online ? "Connected • " : "Connection paused • ") + service.address
                    : getString(R.string.network_hint));
            subtitle.setTextColor(ThemePrefs.color(this, ready && service.online ? R.color.teal : R.color.muted));
            subtitle.setVisibility(View.VISIBLE);
        }
        if (service != null) message(service.result, service.error);
    }

    private void message(String value, boolean error) {
        if (value.isEmpty() && result.getVisibility() == View.GONE) return;
        result.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
        result.setTextColor(ThemePrefs.color(this, error ? R.color.danger : R.color.teal));
        result.setText(value);
    }

    private void hideKeyboard() {
        findViewById(R.id.root).requestFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(ip.getWindowToken(), 0);
    }
}
