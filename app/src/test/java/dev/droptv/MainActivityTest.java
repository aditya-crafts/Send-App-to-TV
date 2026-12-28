package dev.droptv;

import android.app.Application;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import org.robolectric.shadows.ShadowAlertDialog;
import org.json.JSONObject;
import org.json.JSONArray;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w390dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainActivityTest {
    private ActivityController<MainActivity> activity;
    private ServiceController<TransferService> service;
    private MainActivity screen;

    @Before public void showScreen() {
        Application app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("startup_permissions",0).edit().putBoolean("storage_asked",true)
                .putBoolean("notifications_asked",true).apply();
        service = Robolectric.buildService(TransferService.class).create();
        shadowOf(app).setComponentNameAndServiceForBindService(
                new ComponentName(app, TransferService.class), service.get().onBind(new Intent()));
        activity = Robolectric.buildActivity(MainActivity.class).setup();
        screen = activity.get();
        idle();
    }

    @After public void close() {
        if (activity != null) activity.pause().stop().destroy();
        if (service != null) service.destroy();
        TransferService.LOG.clear();
        TransferService.TERMINAL_OUTPUT.clear();
    }

    @Test public void homeValidatesIpAndPassesAddressToService() throws Exception {
        capture("home");
        screen.findViewById(R.id.manual_toggle).performClick();
        assertTrue(screen.findViewById(R.id.fields).isShown());
        // Robolectric queues the initial service binding alongside start requests.
        shadowOf(screen).clearStartedServices();
        EditText ip = screen.findViewById(R.id.ip);
        EditText port = screen.findViewById(R.id.port);
        assertEquals("5555", port.getText().toString());
        screen.findViewById(R.id.connect).performClick();
        assertTrue(text(R.id.result).contains("IP address"));
        ip.setText("192.168.1.56");
        screen.findViewById(R.id.connect).performClick();
        Intent request = shadowOf(screen).getNextStartedService();
        assertNotNull(request);
        assertEquals(TransferService.CONNECT, request.getAction());
        assertEquals("192.168.1.56", request.getStringExtra("ip"));
    }

    @Test public void commandsCanBeCopiedAndExported() throws Exception {
        screen.findViewById(R.id.logs_tab).performClick();
        idle();
        assertTrue(screen.findViewById(R.id.empty).isShown());
        assertFalse(screen.findViewById(R.id.copy).isEnabled());
        TransferService.LOG.add("$ adb connect 192.168.1.56:5555");
        TransferService.LOG.add("Waiting for approval on the TV");
        TransferService.LOG.add("$ adb shell getprop ro.product.model");
        TransferService.LOG.add("Living room TV");
        TransferService.LOG.add("Connected to Living room TV at 192.168.1.56:5555");
        service.get().listener.run();
        idle();
        assertTrue(text(R.id.log_text).contains("adb connect"));
        screen.findViewById(R.id.copy).performClick();
        assertEquals(TransferService.LOG.snapshot(), screen.getSystemService(ClipboardManager.class)
                .getPrimaryClip().getItemAt(0).getText().toString());
        capture("logs");
        screen.findViewById(R.id.export).performClick();
        Intent intent = shadowOf(screen).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.getAction());
        assertEquals("text/plain", intent.getType());
        Uri uri = Uri.parse("content://local.test/logs.txt");
        CountDownLatch closed = new CountDownLatch(1);
        ByteArrayOutputStream sink = new ByteArrayOutputStream() {
            @Override public void close() { closed.countDown(); }
        };
        shadowOf(screen.getContentResolver()).registerOutputStream(uri, sink);
        screen.onActivityResult(LogPanel.EXPORT, android.app.Activity.RESULT_OK, new Intent().setData(uri));
        assertTrue(closed.await(3, TimeUnit.SECONDS));
        assertEquals(TransferService.LOG.snapshot(), sink.toString("UTF-8"));
        screen.findViewById(R.id.home_tab).performClick();
        assertTrue(screen.findViewById(R.id.home).isShown());
    }

    @Test public void terminalRequiresConnectionAndSubmitsShellCommand() throws Exception {
        screen.findViewById(R.id.terminal_tab).performClick();
        idle();
        assertTrue(screen.findViewById(R.id.terminal).isShown());
        assertFalse(screen.findViewById(R.id.terminal_run).isEnabled());
        service.get().model = "Airtel IPTV";
        service.get().address = "192.168.1.56:5555";
        service.get().online = true;
        service.get().listener.run();
        idle();
        assertTrue(text(R.id.terminal_target).contains("Airtel IPTV"));
        assertTrue(screen.findViewById(R.id.terminal_run).isEnabled());
        shadowOf(screen).clearStartedServices();
        EditText input = screen.findViewById(R.id.terminal_command);
        input.setText("adb shell getprop ro.product.model");
        screen.findViewById(R.id.terminal_run).performClick();
        Intent request = shadowOf(screen).getNextStartedService();
        assertNotNull(request);
        assertEquals(TransferService.TERMINAL, request.getAction());
        assertEquals("getprop ro.product.model", request.getStringExtra("command"));
        TransferService.TERMINAL_OUTPUT.start("Airtel IPTV", "getprop ro.product.model");
        TransferService.TERMINAL_OUTPUT.append("Xstream IPTV\n");
        service.get().listener.run();
        idle();
        assertTrue(text(R.id.terminal_output).contains("Xstream IPTV"));
        assertTrue(text(R.id.terminal_output).contains("PHONE COMMAND\n$ getprop ro.product.model\nTV OUTPUT"));
        CharSequence displayed = ((TextView) screen.findViewById(R.id.terminal_output)).getText();
        assertTrue(displayed instanceof android.text.Spanned);
        assertTrue(((android.text.Spanned) displayed).getSpans(0, displayed.length(),
                android.text.style.LineBackgroundSpan.class).length >= 2);
        assertFalse(TransferService.LOG.snapshot().contains("Xstream IPTV"));
        screen.findViewById(R.id.terminal_copy).performClick();
        assertEquals(TransferService.TERMINAL_OUTPUT.snapshot(), screen.getSystemService(ClipboardManager.class)
                .getPrimaryClip().getItemAt(0).getText().toString());
        capture("terminal");
    }

    @Test public void terminalClearButtonIsVisibleAndOnlyClearsOutput() throws Exception {
        screen.findViewById(R.id.terminal_tab).performClick();
        idle();
        View clear = screen.findViewById(R.id.terminal_clear);
        assertTrue(clear.isShown());
        assertEquals("Clear output", clear.getContentDescription().toString());
        assertFalse(clear.isEnabled());
        assertTrue(screen.findViewById(R.id.terminal_options).isShown());

        TransferService.TERMINAL_OUTPUT.start("Airtel IPTV", "pwd");
        TransferService.TERMINAL_OUTPUT.append("/sdcard\n");
        service.get().listener.run();
        idle();
        assertTrue(clear.isEnabled());
        EditText input = screen.findViewById(R.id.terminal_command);
        input.setText("ls");
        clear.performClick();
        assertFalse(TransferService.TERMINAL_OUTPUT.hasOutput());
        assertEquals("pwd", TransferService.TERMINAL_OUTPUT.history().get(0));
        assertEquals("ls", input.getText().toString());
        assertEquals("", text(R.id.terminal_output));
        assertFalse(clear.isEnabled());
    }

    @Test public void terminalOffersInteractiveModeAndHistoryRecall() throws Exception {
        service.get().model = "TV";
        service.get().address = "192.168.1.56:5555";
        service.get().online = true;
        service.get().listener.run();
        screen.findViewById(R.id.terminal_tab).performClick();
        idle();
        TransferService.TERMINAL_OUTPUT.remember("pwd");
        TransferService.TERMINAL_OUTPUT.remember("cd /sdcard");
        service.get().listener.run();
        idle();
        EditText input = screen.findViewById(R.id.terminal_command);
        screen.findViewById(R.id.terminal_prev).performClick();
        assertEquals("cd /sdcard", input.getText().toString());
        screen.findViewById(R.id.terminal_prev).performClick();
        assertEquals("pwd", input.getText().toString());
        screen.findViewById(R.id.terminal_next).performClick();
        assertEquals("cd /sdcard", input.getText().toString());
        shadowOf(screen).clearStartedServices();
        screen.findViewById(R.id.terminal_shell).performClick();
        Intent request = shadowOf(screen).getNextStartedService();
        assertNotNull(request);
        assertEquals(TransferService.TERMINAL, request.getAction());
        assertTrue(request.getBooleanExtra("interactive", false));
    }

    @Test public void commandPickerSeparatesLabelsAndInsertsOnlyTheCommand() throws Exception {
        service.get().model = "TV";
        service.get().address = "192.168.1.56:5555";
        service.get().listener.run();
        screen.findViewById(R.id.terminal_tab).performClick();
        idle();
        screen.findViewById(R.id.terminal_shortcuts).performClick();
        idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        View row = dialog.getListView().getAdapter().getView(0, null, dialog.getListView());
        assertEquals("TV model", ((TextView)row.findViewById(R.id.command_heading)).getText().toString());
        assertEquals("$", ((TextView)row.findViewById(R.id.command_prompt)).getText().toString());
        assertEquals("getprop ro.product.model", ((TextView)row.findViewById(R.id.command_code)).getText().toString());
        shadowOf(screen).clearStartedServices();
        dialog.getListView().performItemClick(row, 0, 0);
        assertEquals("getprop ro.product.model", ((EditText)screen.findViewById(R.id.terminal_command)).getText().toString());
        assertNull(shadowOf(screen).getNextStartedService());
    }

    @Test public void standardConnectionGuideUsesSeparateCardAndBackNavigation() throws Exception {
        screen.findViewById(R.id.help).performClick();
        idle();
        AlertDialog help = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(help.findViewById(R.id.standard_guide_card));
        assertNotNull(help.findViewById(R.id.airtel_guide_card));
        assertNull(help.findViewById(R.id.connection_instructions));
        help.findViewById(R.id.standard_guide_card).performClick();
        idle();
        AlertDialog standard = ShadowAlertDialog.getLatestAlertDialog();
        TextView instructions = standard.findViewById(R.id.connection_instructions);
        assertNotNull(instructions);
        assertTrue(instructions.getText().toString().contains("Developer options"));
        standard.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        idle();
        AlertDialog reopened = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(reopened.findViewById(R.id.standard_guide_card));
        reopened.dismiss();
    }

    @Test public void airtelGuideIsAvailableBeforeConnectingAndCopiesCommands() throws Exception {
        assertFalse(service.get().connected());
        assertNull(screen.findViewById(R.id.airtel_guide_card));
        screen.findViewById(R.id.help).performClick();
        idle();
        AlertDialog help = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(help);
        assertNotNull(help.findViewById(R.id.standard_guide_card));
        assertNull(help.findViewById(R.id.connection_instructions));
        help.findViewById(R.id.airtel_guide_card).performClick();
        idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(((TextView)dialog.findViewById(R.id.airtel_model)).getText().toString().contains("UIW4078ATL"));
        assertEquals(AirtelSetup.METHOD_A, ((TextView)dialog.findViewById(R.id.airtel_code_a)).getText().toString());
        assertEquals(AirtelSetup.METHOD_B, ((TextView)dialog.findViewById(R.id.airtel_code_b)).getText().toString());
        shadowOf(screen).clearStartedServices();
        dialog.findViewById(R.id.airtel_copy_b).performClick();
        assertEquals(AirtelSetup.METHOD_B, screen.getSystemService(ClipboardManager.class)
                .getPrimaryClip().getItemAt(0).getText().toString());
        assertNull(shadowOf(screen).getNextStartedService());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        idle();
        AlertDialog reopened = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(reopened.findViewById(R.id.airtel_guide_card));
        reopened.dismiss();
    }

    @Test public void foregroundWorkerReportsFailureAndRestoresControls() throws Exception {
        TransferService relay = service.get();
        Intent request = new Intent(screen, TransferService.class).setAction(TransferService.CONNECT)
                .putExtra("ip", "invalid").putExtra("port", "5555");
        relay.onStartCommand(request, 0, 1);
        assertTrue(relay.busy());
        assertEquals("Cancel", text(R.id.connect));
        assertFalse(screen.findViewById(R.id.send).isEnabled());
        for (int i = 0; relay.busy() && i < 100; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertFalse(relay.busy());
        assertTrue(relay.error);
        assertTrue(TransferService.LOG.snapshot().contains("IP address"));
        assertEquals("Connect", text(R.id.connect));
        assertTrue(screen.findViewById(R.id.send).isEnabled());
    }

    @Test public void wifiSendOpensFileBrowserWithoutAdb() {
        assertTrue(screen.findViewById(R.id.wifi_send).isEnabled());
        screen.findViewById(R.id.wifi_send).performClick();
        Intent browser = shadowOf(screen).getNextStartedActivityForResult().intent;
        assertEquals(FileBrowserActivity.class.getName(), browser.getComponent().getClassName());
        assertFalse(browser.getBooleanExtra(FileBrowserActivity.PACKAGES_ONLY, true));
    }

    @Test public void connectedActionsOpenTheRightPickers() throws Exception {
        TransferService relay = service.get();
        relay.address = "192.168.1.56:5555";
        relay.model = "Living room TV";
        relay.listener.run();
        idle();
        capture("connected");
        assertEquals(View.GONE, screen.findViewById(R.id.fields).getVisibility());
        screen.findViewById(R.id.send).performClick();
        Intent files = shadowOf(screen).getNextStartedActivityForResult().intent;
        assertEquals(FileBrowserActivity.class.getName(), files.getComponent().getClassName());
        assertFalse(files.getBooleanExtra(FileBrowserActivity.PACKAGES_ONLY, true));
        screen.findViewById(R.id.install).performClick();
        Intent app = shadowOf(screen).getNextStartedActivityForResult().intent;
        assertEquals(FileBrowserActivity.class.getName(), app.getComponent().getClassName());
        assertTrue(app.getBooleanExtra(FileBrowserActivity.PACKAGES_ONLY, false));
        screen.findViewById(R.id.connect).performClick();
        assertFalse(relay.connected());
    }

    @Test public void browserUsesFullWidthAndShowsControlsOnlyWhenNeeded() {
        ActivityController<FileBrowserActivity> controller =
                Robolectric.buildActivity(FileBrowserActivity.class).create();
        try {
            FileBrowserActivity browser = controller.get();
            View content = browser.findViewById(R.id.browser_content);
            android.widget.LinearLayout.LayoutParams fill =
                    (android.widget.LinearLayout.LayoutParams) content.getLayoutParams();
            assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, fill.width);
            assertEquals(1f, fill.weight, 0f);
            assertEquals(0, fill.leftMargin);
            assertEquals(0, fill.rightMargin);
            assertEquals(View.GONE, browser.findViewById(R.id.browser_selection_bar).getVisibility());
            assertEquals(View.GONE, browser.findViewById(R.id.browser_search_panel).getVisibility());
            browser.findViewById(R.id.browser_search_toggle).performClick();
            assertEquals(View.VISIBLE, browser.findViewById(R.id.browser_search_panel).getVisibility());
            EditText query = browser.findViewById(R.id.browser_search);
            query.setText("movie");
            browser.findViewById(R.id.browser_search_toggle).performClick();
            assertEquals(View.GONE, browser.findViewById(R.id.browser_search_panel).getVisibility());
            assertEquals("", query.getText().toString());
        } finally { controller.destroy(); }

        android.os.Bundle saved = new android.os.Bundle();
        java.util.ArrayList<String> uris = new java.util.ArrayList<>();
        uris.add("content://test/one.apk");
        saved.putStringArrayList("selected", uris);
        ActivityController<FileBrowserActivity> restored =
                Robolectric.buildActivity(FileBrowserActivity.class).create(saved);
        try {
            FileBrowserActivity browser = restored.get();
            assertEquals(View.VISIBLE, browser.findViewById(R.id.browser_selection_bar).getVisibility());
            assertEquals("Review (1)", ((TextView)browser.findViewById(R.id.browser_done)).getText().toString());
            browser.findViewById(R.id.browser_clear).performClick();
            assertEquals(View.GONE, browser.findViewById(R.id.browser_selection_bar).getVisibility());
        } finally { restored.destroy(); }
    }

    private AlertDialog review() throws Exception {
        for (int i = 0; i < 150; i++) {
            idle();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            if (dialog != null && dialog.isShowing() && dialog.getListView() != null) return dialog;
            Thread.sleep(10);
        }
        throw new AssertionError("Selection did not load");
    }

    @Test public void fileAndApkSelectionsWaitForSendAndPreserveOrder() throws Exception {
        service.get().model = "TV";
        service.get().listener.run();
        for (int request : new int[]{101, 102}) {
            shadowOf(screen).clearStartedServices();
            Uri first = Uri.parse("content://test/one.apk");
            Uri second = Uri.parse("content://test/two.apk");
            ClipData items = ClipData.newRawUri("files", first);
            items.addItem(new ClipData.Item(second));
            items.addItem(new ClipData.Item(first));
            Intent data = new Intent();
            data.setClipData(items);
            screen.onActivityResult(request, android.app.Activity.RESULT_OK, data);
            AlertDialog dialog = review();
            assertNull(shadowOf(screen).getNextStartedService());
            assertEquals("Send (2)", dialog.getButton(-1).getText().toString());
            dialog.getButton(-1).performClick();
            idle();
            Intent task = shadowOf(screen).getNextStartedService();
            assertEquals(request == 101 ? "send" : "install", task.getAction());
            assertEquals(2, task.getClipData().getItemCount());
            assertEquals(first, task.getClipData().getItemAt(0).getUri());
            assertEquals(second, task.getClipData().getItemAt(1).getUri());
            assertTrue((task.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        }
    }

    @Test public void phoneAppsAreOptInAndSendOnlySelectedPackages() throws Exception {
        service.get().model = "TV";
        service.get().listener.run();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (String name : new String[]{"org.test.beta", "org.test.alpha", "org.test.gamma"}) {
            ResolveInfo r = new ResolveInfo();
            r.activityInfo = new ActivityInfo();
            r.activityInfo.name = name + ".Main";
            r.activityInfo.packageName = name;
            r.activityInfo.applicationInfo = new ApplicationInfo();
            r.activityInfo.applicationInfo.packageName = name;
            r.activityInfo.applicationInfo.nonLocalizedLabel = name;
            shadowOf(screen.getPackageManager()).addResolveInfoForIntent(launcher, r);
        }
        shadowOf(screen).clearStartedServices();
        screen.findViewById(R.id.install).performClick();
        Intent browser = shadowOf(screen).getNextStartedActivityForResult().intent;
        assertEquals(FileBrowserActivity.class.getName(), browser.getComponent().getClassName());
        assertTrue(browser.getBooleanExtra(FileBrowserActivity.PACKAGES_ONLY,false));
        screen.onActivityResult(102, android.app.Activity.RESULT_OK, new Intent()
                .putExtra(TransferService.APPS, new String[]{"org.test.alpha","org.test.gamma"}));
        AlertDialog dialog = review();
        assertTrue(dialog.getButton(-1).isEnabled());
        assertEquals(2, dialog.getListView().getCount());
        assertEquals("Send (2)", dialog.getButton(-1).getText().toString());
        assertNull(shadowOf(screen).getNextStartedService());
        dialog.getButton(-1).performClick();
        idle();
        Intent task = shadowOf(screen).getNextStartedService();
        assertEquals("apps", task.getAction());
        assertArrayEquals(new String[]{"org.test.alpha", "org.test.gamma"},
                task.getStringArrayExtra("apps"));
    }

    @Test public void updateNeedsNewerStableVersionAndMatchingApk() throws Exception {
        JSONObject release = new JSONObject().put("tag_name", "v1.10.0")
                .put("assets", new JSONArray());
        assertNull(Updates.available(release, "1.9.0"));
        release.getJSONArray("assets").put(new JSONObject().put("name", "DropTV-v1.10.0.apk")
                .put("state", "uploaded"));
        assertEquals("v1.10.0", Updates.available(release, "1.9.0"));
        assertNull(Updates.available(release, "1.10.0"));
        assertNull(Updates.available(release, "2.0.0"));
        assertNull(Updates.available(release.put("prerelease", true), "1.1.0"));
    }

    @Test @Config(qualifiers = "w320dp-h620dp-night-xhdpi")
    public void smallScreen() throws Exception {
        capture("compact");
        screen.findViewById(R.id.install).performClick();
        assertTrue(text(R.id.result).contains("Connect"));
        screen.findViewById(R.id.manual_toggle).performClick();
        assertTrue(screen.findViewById(R.id.fields).isShown());
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
    }

    private String text(int id) {
        return ((TextView) screen.findViewById(id)).getText().toString();
    }

    private void capture(String name) throws Exception {
        String directory = System.getProperty("droptv.screenshots");
        if (directory == null) return;
        View view = screen.findViewById(R.id.root);
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(screen.getColor(R.color.canvas));
        view.draw(canvas);
        try (FileOutputStream file = new FileOutputStream(new File(directory, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
        bitmap.recycle();
    }
}
