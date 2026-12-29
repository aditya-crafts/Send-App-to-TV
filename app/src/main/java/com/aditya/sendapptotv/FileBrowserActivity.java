package com.aditya.sendapptotv;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private, read-only native browser for selecting phone files and app packages. */
public final class FileBrowserActivity extends ThemedActivity {
    static final String PACKAGES_ONLY = "packages_only";
    private static final int STORAGE = 741;
    private boolean packages, access, receivedOnly, appsMode, firstResume = true, loading;
    private int sort = FileBrowserRules.NAME, generation;
    private File directory;
    private String error;
    private final LinkedHashSet<Uri> selected = new LinkedHashSet<>();
    private final LinkedHashSet<String> selectedApps = new LinkedHashSet<>();
    private BrowserThumbnails thumbnails;
    private final ArrayList<Entry> entries = new ArrayList<>(), filtered = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView path, summary, empty;
    private EditText search;
    private Button done, clear, filesTab, appsTab;
    private ImageButton searchToggle;
    private View permission, up, spinner, searchPanel, selectionBar;
    private ListView list;
    private Rows rows;

    private static final class Entry {
        final String name, appId;
        final File folder;
        final Uri uri;
        final long size, modified;
        Entry(String name, File folder, Uri uri, long size, long modified) {
            this(name,folder,uri,size,modified,null);
        }
        Entry(String name, File folder, Uri uri, long size, long modified, String appId) {
            this.name = name; this.folder = folder; this.uri = uri; this.appId = appId;
            this.size = size; this.modified = modified;
        }
        boolean isFolder() { return folder != null; }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.file_browser);
        View root = findViewById(R.id.browser_root);
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets pad = insets.getInsets(WindowInsets.Type.systemBars() |
                    WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(pad.left, pad.top, pad.right, pad.bottom);
            return WindowInsets.CONSUMED;
        });
        packages = getIntent().getBooleanExtra(PACKAGES_ONLY, false);
        thumbnails = new BrowserThumbnails(this);
        ((TextView)findViewById(R.id.browser_title)).setText(packages ? "Select apps" : "Select files");
        path = findViewById(R.id.browser_path);
        summary = findViewById(R.id.browser_summary);
        search = findViewById(R.id.browser_search);
        list = findViewById(R.id.browser_list);
        empty = findViewById(R.id.browser_empty);
        spinner = findViewById(R.id.browser_loading);
        permission = findViewById(R.id.browser_permission);
        up = findViewById(R.id.browser_up);
        done = findViewById(R.id.browser_done);
        clear = findViewById(R.id.browser_clear);
        searchToggle = findViewById(R.id.browser_search_toggle);
        searchPanel = findViewById(R.id.browser_search_panel);
        selectionBar = findViewById(R.id.browser_selection_bar);
        filesTab = findViewById(R.id.browser_files_tab);
        appsTab = findViewById(R.id.browser_apps_tab);
        findViewById(R.id.browser_sources).setVisibility(packages ? View.VISIBLE : View.GONE);
        filesTab.setOnClickListener(v -> switchSource(false));
        appsTab.setOnClickListener(v -> switchSource(true));
        rows = new Rows();
        list.setAdapter(rows);
        if (saved != null) {
            String location = saved.getString("directory");
            if (location != null) directory = new File(location);
            receivedOnly = saved.getBoolean("received");
            appsMode = packages && saved.getBoolean("apps_mode");
            ArrayList<String> appIds = saved.getStringArrayList("selected_apps");
            if (appIds != null) selectedApps.addAll(appIds);
            sort = saved.getInt("sort", FileBrowserRules.NAME);
            ArrayList<String> old = saved.getStringArrayList("selected");
            if (old != null) for (String uri : old) selected.add(Uri.parse(uri));
            search.setText(saved.getString("search", ""));
            setSearchOpen(saved.getBoolean("search_open", !search.getText().toString().isEmpty()), false);
        }
        findViewById(R.id.browser_close).setOnClickListener(v -> finish());
        findViewById(R.id.browser_locations).setOnClickListener(v -> { if (appsMode) switchSource(false); locations(); });
        path.setOnClickListener(v -> { if (!appsMode) locations(); });
        searchToggle.setOnClickListener(v -> setSearchOpen(searchPanel.getVisibility() != View.VISIBLE, true));
        findViewById(R.id.browser_refresh).setOnClickListener(v -> refresh());
        findViewById(R.id.browser_grant).setOnClickListener(v -> grant());
        up.setOnClickListener(v -> goUp());
        findViewById(R.id.browser_sort).setOnClickListener(v -> {
            String[] options = {"Name (A–Z)", "Newest first", "Largest first"};
            new AlertDialog.Builder(this).setTitle("Sort files").setSingleChoiceItems(options, sort, (d, i) -> {
                sort = i; d.dismiss(); filter();
            }).setNegativeButton("Cancel", null).show();
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        search.setOnEditorActionListener((v, action, event) -> { hideKeyboard(); return true; });
        list.setOnItemClickListener((parent, view, position, id) -> {
            Entry row = filtered.get(position);
            if (row.isFolder()) navigate(row.folder, false);
            else {
                if (appsMode) {
                    if (!selectedApps.remove(row.appId)) {
                        if (selectedApps.size() >= FileBrowserRules.MAX_SELECTION) { limit(); return; }
                        selectedApps.add(row.appId);
                    }
                } else if (!selected.remove(row.uri)) {
                    if (selected.size() >= FileBrowserRules.MAX_SELECTION) { limit(); return; }
                    selected.add(row.uri);
                }
                rows.notifyDataSetChanged();
                updateSelection();
            }
        });
        clear.setOnClickListener(v -> { if (appsMode) selectedApps.clear(); else selected.clear(); rows.notifyDataSetChanged(); updateSelection(); });
        done.setOnClickListener(v -> finishSelection());
        updateSelection();
        root.requestFocus();
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
    }

    @Override protected void onResume() {
        super.onResume();
        boolean granted = SharedStorage.hasAccess(this);
        if (!granted) {
            receivedOnly = true;
            selected.removeIf(uri -> (getPackageName() + ".localfiles").equals(uri.getAuthority()));
        } else if ((!firstResume && !access) || directory == null && !receivedOnly) {
            receivedOnly = false;
            directory = StoragePrefs.browserStart(this);
        } else if (firstResume && directory == null && receivedOnly) {
            // A permission grant may have recreated this activity.
            receivedOnly = false;
            directory = StoragePrefs.browserStart(this);
        }
        access = granted;
        firstResume = false;
        permission.setVisibility(access || appsMode ? View.GONE : View.VISIBLE);
        if (Build.VERSION.SDK_INT == 29 && !Environment.isExternalStorageLegacy()) {
            ((TextView)findViewById(R.id.browser_permission_text)).setText(
                    "This Android 10 device limits access to other apps’ files. Received files are available below.");
            findViewById(R.id.browser_grant).setVisibility(View.GONE);
        }
        updateSelection();
        refresh();
    }

    private File downloads() {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    }

    private void grant() { SharedStorage.requestAccess(this, STORAGE); }

    private void limit() {
        Toast.makeText(this, "Select up to " + FileBrowserRules.MAX_SELECTION + " items at a time.", Toast.LENGTH_SHORT).show();
    }

    private void switchSource(boolean installed) {
        if (!packages || appsMode == installed) return;
        appsMode = installed;
        setSearchOpen(false,false);
        permission.setVisibility(access || appsMode ? View.GONE : View.VISIBLE);
        updateSelection();
        refresh();
    }

    private void updateTabs() {
        filesTab.setText(selected.isEmpty() ? "Package files" : "Files (" + selected.size() + ")");
        appsTab.setText(selectedApps.isEmpty() ? "Installed apps" : "Apps (" + selectedApps.size() + ")");
        filesTab.setBackgroundResource(appsMode ? R.drawable.secondary : R.drawable.primary);
        appsTab.setBackgroundResource(appsMode ? R.drawable.primary : R.drawable.secondary);
        filesTab.setTextColor(getColorStateList(appsMode ? R.color.button_secondary_text : R.color.button_primary_text));
        appsTab.setTextColor(getColorStateList(appsMode ? R.color.button_primary_text : R.color.button_secondary_text));
        filesTab.setSelected(!appsMode); appsTab.setSelected(appsMode);
        String hint = appsMode ? "Search installed apps" : "Search this folder";
        search.setHint(hint);
        if (searchPanel.getVisibility() != View.VISIBLE) {
            searchToggle.setContentDescription(hint); searchToggle.setTooltipText(hint);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == STORAGE) {
            access = SharedStorage.hasAccess(this);
            if (access) { permission.setVisibility(View.GONE); navigate(StoragePrefs.browserStart(this), false); }
            else Toast.makeText(this, "Storage access was not granted.", Toast.LENGTH_SHORT).show();
        }
    }

    private void locations() {
        List<String> labels = new ArrayList<>();
        List<File> paths = new ArrayList<>();
        if (access) {
            labels.add("Downloads"); paths.add(downloads());
            labels.add("Received files"); paths.add(StoragePrefs.selected(this,StoragePrefs.RECEIVE));
            for (SharedStorage.Volume volume : SharedStorage.volumes(this)) {
                labels.add(volume.label); paths.add(volume.root);
            }
            File documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
            if (documents.isDirectory()) { labels.add("Documents"); paths.add(documents); }
        } else {
            labels.add("Received files"); paths.add(null);
        }
        new AlertDialog.Builder(this).setTitle("Locations").setItems(labels.toArray(new String[0]), (d, i) -> {
            File folder = paths.get(i);
            navigate(folder, folder == null);
        }).setNegativeButton("Cancel", null).show();
    }

    private void navigate(File folder, boolean own) {
        directory = folder; receivedOnly = own;
        setSearchOpen(false, false);
        refresh();
    }

    private boolean goUp() {
        if (appsMode || receivedOnly || directory == null) return false;
        SharedStorage.Volume volume = SharedStorage.volumeFor(this, directory);
        if (volume == null || volume.root.equals(directory)) return false;
        File next = directory.getParentFile();
        if (next == null) return false;
        navigate(next, false);
        return true;
    }

    @Override public void onBackPressed() { handleBack(); }

    private void handleBack() {
        if (searchPanel.getVisibility() == View.VISIBLE) setSearchOpen(false, false);
        else if (!goUp()) finish();
    }

    private void refresh() {
        if (isDestroyed() || isFinishing()) return;
        if (!access) receivedOnly = true;
        if (appsMode) { refreshApps(); return; }
        if (!receivedOnly) {
            if (directory == null) directory = downloads();
            try { directory = directory.getCanonicalFile(); } catch (IOException ignored) {}
        }
        SharedStorage.Volume volume = receivedOnly ? null : SharedStorage.volumeFor(this, directory);
        if (receivedOnly) path.setText("Downloads / " + ReceivedFiles.FOLDER);
        else if (volume != null) {
            String relative = directory.getAbsolutePath().substring(volume.root.getAbsolutePath().length());
            path.setText(volume.label + relative.replace(File.separator, " / "));
        } else path.setText("Storage unavailable");
        path.setEnabled(true);
        path.setTooltipText(path.getText());
        path.setContentDescription(path.getText() + ", change location");
        up.setEnabled(!receivedOnly && volume != null && !volume.root.equals(directory));
        up.setAlpha(up.isEnabled() ? 1f : .38f);
        final File target = directory;
        final boolean own = receivedOnly;
        final int ticket = ++generation;
        loading = true; error = null; entries.clear(); filter();
        worker.execute(() -> {
            ArrayList<Entry> result = new ArrayList<>();
            String failure = null;
            try {
                if (own) {
                    if (Build.VERSION.SDK_INT >= 29) readReceived(result);
                    else failure = "Allow storage access to browse received files.";
                } else if (volume == null) {
                    failure = "This location is not accessible. Choose another location.";
                } else if (!target.exists()) {
                    failure = "This folder does not exist yet.";
                } else {
                    File[] files = target.listFiles();
                    if (files == null) throw new IOException("This folder could not be read.");
                    for (File file : files) {
                        if (Thread.currentThread().isInterrupted()) return;
                        try {
                            if (!FileBrowserRules.visible(volume.root, file, packages)) continue;
                            if (file.isDirectory()) result.add(new Entry(file.getName(), file.getCanonicalFile(), null, 0, 0));
                            else if (file.canRead()) result.add(new Entry(file.getName(), null,
                                    LocalFilesProvider.uri(this, file.getCanonicalFile()), file.length(), file.lastModified()));
                        } catch (IOException | RuntimeException ignored) {}
                    }
                }
            } catch (IOException | RuntimeException e) {
                failure = "Unable to read this folder. Check access and try again.";
            }
            final String reason = failure;
            runOnUiThread(() -> {
                if (ticket != generation || isFinishing() || isDestroyed()) return;
                loading = false; error = reason; entries.clear(); entries.addAll(result); filter();
                list.setSelection(0);
            });
        });
    }

    private void refreshApps() {
        path.setText("Installed apps"); path.setEnabled(false);
        path.setContentDescription("Installed apps");
        up.setEnabled(false); up.setAlpha(.38f);
        final int ticket = ++generation;
        loading = true; error = null; entries.clear(); filter();
        worker.execute(() -> {
            ArrayList<Entry> result = new ArrayList<>();
            String reason = null;
            try {
                android.content.pm.PackageManager pm = getPackageManager();
                for (PhoneApps app : PhoneApps.available(this)) {
                    if (Thread.currentThread().isInterrupted()) return;
                    String name = app.title.contains("\n") ? app.title.substring(0,app.title.indexOf('\n')) : app.title;
                    long size = -1, date = 0;
                    try {
                        android.content.pm.PackageInfo info = pm.getPackageInfo(app.id,0);
                        date = info.lastUpdateTime;
                        size = 0;
                        for (File file : PhoneApps.packages(pm, app.id)) size += file.length();
                    } catch (Exception ignored) {}
                    result.add(new Entry(name,null,null,size,date,app.id));
                }
            } catch (RuntimeException e) { reason = "Could not load installed apps."; }
            final String failure = reason;
            runOnUiThread(() -> {
                if (ticket != generation || isFinishing() || isDestroyed()) return;
                loading = false; error = failure; entries.clear(); entries.addAll(result); filter();
                list.setSelection(0);
            });
        });
    }

    // Scoped-storage fallback: only list the completed files created by this app.
    private void readReceived(ArrayList<Entry> result) {
        if (Build.VERSION.SDK_INT < 29) return;
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String[] columns = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED};
        String where = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " +
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=? AND " + MediaStore.MediaColumns.IS_PENDING + "=0";
        try (Cursor cursor = getContentResolver().query(collection, columns, where,
                new String[]{Environment.DIRECTORY_DOWNLOADS + "/" + ReceivedFiles.FOLDER + "/", getPackageName()}, null)) {
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                String name = cursor.getString(1);
                if (name == null || name.startsWith(".") || (packages && !FileBrowserRules.isPackage(name))) continue;
                result.add(new Entry(name, null, ContentUris.withAppendedId(collection, cursor.getLong(0)),
                        cursor.isNull(2) ? -1 : cursor.getLong(2), cursor.getLong(3) * 1000L));
            }
        }
    }

    private void filter() {
        filtered.clear();
        String query = search.getText().toString();
        for (Entry entry : entries) if (FileBrowserRules.matches(entry.name, query) || (entry.appId != null && FileBrowserRules.matches(entry.appId,query))) filtered.add(entry);
        filtered.sort((a,b) -> FileBrowserRules.compare(a.name,a.isFolder(),a.size,a.modified,
                b.name,b.isFolder(),b.size,b.modified,sort));
        rows.notifyDataSetChanged();
        summary.setText(loading ? "Loading…" : filtered.size() + (filtered.size() == 1 ? " item" : " items") +
                (packages && !appsMode ? "  •  APK, APKM, XAPK" : "") + (sort == FileBrowserRules.NEWEST ?
                "  •  Newest" : sort == FileBrowserRules.SIZE ? "  •  Largest" : "  •  Name"));
        spinner.setVisibility(loading ? View.VISIBLE : View.GONE);
        empty.setVisibility(!loading && filtered.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(error != null ? error : !query.trim().isEmpty() ? "No matching files" :
                appsMode ? "No launchable apps found" : receivedOnly ? "No received files yet" : packages ? "No apps or folders here" : "This folder is empty");
    }

    private void updateSelection() {
        int count = appsMode ? selectedApps.size() : selected.size();
        updateTabs();
        selectionBar.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        done.setEnabled(count > 0);
        clear.setEnabled(count > 0);
        done.setText(count == 0 ? "Review selection" : "Review (" + count + ")");
        done.setContentDescription("Review " + count + (appsMode ? " selected apps" : " selected files"));
    }

    private void finishSelection() {
        if (appsMode) {
            if (selectedApps.isEmpty()) return;
            Intent result = new Intent().putExtra(TransferService.APPS, selectedApps.toArray(new String[0]));
            setResult(RESULT_OK,result); finish(); return;
        }
        if (selected.isEmpty()) return;
        ClipData files = null;
        for (Uri uri : selected) {
            if (files == null) files = ClipData.newRawUri("Selected files", uri);
            else files.addItem(new ClipData.Item(uri));
        }
        Intent result = new Intent();
        result.setClipData(files);
        setResult(RESULT_OK, result);
        finish();
    }

    private void setSearchOpen(boolean open, boolean focus) {
        searchPanel.setVisibility(open ? View.VISIBLE : View.GONE);
        searchToggle.setImageResource(open ? R.drawable.ic_close : R.drawable.ic_search);
        String label = open ? "Close search" : appsMode ? "Search installed apps" : "Search this folder";
        searchToggle.setContentDescription(label);
        searchToggle.setTooltipText(label);
        if (open && focus) {
            search.requestFocus();
            InputMethodManager keyboard = (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) search.post(() -> {
                if (searchPanel.getVisibility() == View.VISIBLE && search.hasFocus())
                    keyboard.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            });
        } else if (!open) {
            search.setText("");
            hideKeyboard();
        }
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null && search.getWindowToken() != null)
            keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("directory", directory == null ? null : directory.getAbsolutePath());
        out.putBoolean("received", receivedOnly);
        out.putBoolean("apps_mode", appsMode);
        out.putStringArrayList("selected_apps",new ArrayList<>(selectedApps));
        out.putString("search", search.getText().toString());
        out.putBoolean("search_open", searchPanel.getVisibility() == View.VISIBLE);
        out.putInt("sort", sort);
        ArrayList<String> uris = new ArrayList<>();
        for (Uri uri : selected) uris.add(uri.toString());
        out.putStringArrayList("selected", uris);
    }

    @Override protected void onDestroy() {
        ++generation;
        worker.shutdownNow();
        if (thumbnails != null) thumbnails.close();
        super.onDestroy();
    }

    private final class Rows extends BaseAdapter {
        public int getCount() { return filtered.size(); }
        public Entry getItem(int position) { return filtered.get(position); }
        public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            View row = convert == null ? LayoutInflater.from(FileBrowserActivity.this)
                    .inflate(R.layout.file_browser_row, parent, false) : convert;
            Entry entry = getItem(position);
            boolean folder = entry.isFolder(), checked = !folder && (entry.appId != null ? selectedApps.contains(entry.appId) : selected.contains(entry.uri));
            ImageView icon = row.findViewById(R.id.browser_row_icon);
            thumbnails.bind(icon,entry.name,folder,entry.uri,entry.appId,entry.modified,entry.size);
            ((TextView)row.findViewById(R.id.browser_row_name)).setText(entry.name);
            TextView info = row.findViewById(R.id.browser_row_info);
            info.setVisibility(folder ? View.GONE : View.VISIBLE);
            info.setText(folder ? "" : entry.appId != null ? entry.appId + (entry.size >= 0 ? "  •  "+Formatter.formatFileSize(FileBrowserActivity.this,entry.size) : "") :
                    (entry.size < 0 ? "Unknown size" : Formatter.formatFileSize(FileBrowserActivity.this, entry.size)) +
                            (entry.modified > 0 ? "  •  " + android.text.format.DateFormat.getDateFormat(FileBrowserActivity.this)
                                    .format(new Date(entry.modified)) : ""));
            CheckBox box = row.findViewById(R.id.browser_row_checked);
            box.setVisibility(folder ? View.GONE : View.VISIBLE);
            box.setChecked(checked);
            row.findViewById(R.id.browser_row_arrow).setVisibility(folder ? View.VISIBLE : View.GONE);
            row.setBackgroundColor(checked ? ThemePrefs.color(FileBrowserActivity.this, R.color.soft) : android.graphics.Color.TRANSPARENT);
            row.setContentDescription(entry.name + (folder ? ", folder" : checked ? ", selected" : ", not selected"));
            return row;
        }
    }
}
