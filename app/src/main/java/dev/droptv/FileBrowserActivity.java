package dev.droptv;

import android.Manifest;
import android.app.Activity;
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
import android.provider.Settings;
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
public final class FileBrowserActivity extends Activity {
    static final String PACKAGES_ONLY = "packages_only";
    private static final int STORAGE = 741;
    private boolean packages, access, receivedOnly, firstResume = true, loading;
    private int sort = FileBrowserRules.NAME, generation;
    private File directory;
    private String error;
    private final LinkedHashSet<Uri> selected = new LinkedHashSet<>();
    private final ArrayList<Entry> entries = new ArrayList<>(), filtered = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView path, summary, empty;
    private EditText search;
    private Button done, clear;
    private ImageButton searchToggle;
    private View permission, up, spinner, searchPanel, selectionBar;
    private ListView list;
    private Rows rows;

    private static final class Entry {
        final String name;
        final File folder;
        final Uri uri;
        final long size, modified;
        Entry(String name, File folder, Uri uri, long size, long modified) {
            this.name = name; this.folder = folder; this.uri = uri;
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
        rows = new Rows();
        list.setAdapter(rows);
        if (saved != null) {
            String location = saved.getString("directory");
            if (location != null) directory = new File(location);
            receivedOnly = saved.getBoolean("received");
            sort = saved.getInt("sort", FileBrowserRules.NAME);
            ArrayList<String> old = saved.getStringArrayList("selected");
            if (old != null) for (String uri : old) selected.add(Uri.parse(uri));
            search.setText(saved.getString("search", ""));
            setSearchOpen(saved.getBoolean("search_open", !search.getText().toString().isEmpty()), false);
        }
        findViewById(R.id.browser_close).setOnClickListener(v -> finish());
        findViewById(R.id.browser_locations).setOnClickListener(v -> locations());
        path.setOnClickListener(v -> locations());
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
                if (!selected.remove(row.uri)) {
                    if (selected.size() >= FileBrowserRules.MAX_SELECTION) {
                        Toast.makeText(this, "Select up to " + FileBrowserRules.MAX_SELECTION + " files at a time.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    selected.add(row.uri);
                }
                rows.notifyDataSetChanged();
                updateSelection();
            }
        });
        clear.setOnClickListener(v -> { selected.clear(); rows.notifyDataSetChanged(); updateSelection(); });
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
            directory = downloads();
        } else if (firstResume && directory == null && receivedOnly) {
            // A permission grant may have recreated this activity.
            receivedOnly = false;
            directory = downloads();
        }
        access = granted;
        firstResume = false;
        permission.setVisibility(access ? View.GONE : View.VISIBLE);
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

    private void grant() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
                catch (RuntimeException unavailable) { Toast.makeText(this, "Open Settings → All files access to allow this app.", Toast.LENGTH_LONG).show(); }
            }
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, STORAGE);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == STORAGE) {
            access = SharedStorage.hasAccess(this);
            if (access) { permission.setVisibility(View.GONE); navigate(downloads(), false); }
            else Toast.makeText(this, "Storage access was not granted.", Toast.LENGTH_SHORT).show();
        }
    }

    private void locations() {
        List<String> labels = new ArrayList<>();
        List<File> paths = new ArrayList<>();
        if (access) {
            labels.add("Downloads"); paths.add(downloads());
            labels.add("Received files"); paths.add(new File(downloads(), ReceivedFiles.FOLDER));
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
        if (receivedOnly || directory == null) return false;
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

    // Scoped-storage fallback: only list the completed files created by this app.
    private void readReceived(ArrayList<Entry> result) {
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
        for (Entry entry : entries) if (FileBrowserRules.matches(entry.name, query)) filtered.add(entry);
        filtered.sort((a,b) -> FileBrowserRules.compare(a.name,a.isFolder(),a.size,a.modified,
                b.name,b.isFolder(),b.size,b.modified,sort));
        rows.notifyDataSetChanged();
        summary.setText(loading ? "Loading…" : filtered.size() + (filtered.size() == 1 ? " item" : " items") +
                (packages ? "  •  APK, APKM, XAPK" : "") + (sort == FileBrowserRules.NEWEST ?
                "  •  Newest" : sort == FileBrowserRules.SIZE ? "  •  Largest" : "  •  Name"));
        spinner.setVisibility(loading ? View.VISIBLE : View.GONE);
        empty.setVisibility(!loading && filtered.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(error != null ? error : !query.trim().isEmpty() ? "No matching files" :
                receivedOnly ? "No received files yet" : packages ? "No apps or folders here" : "This folder is empty");
    }

    private void updateSelection() {
        int count = selected.size();
        selectionBar.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        done.setEnabled(count > 0);
        clear.setEnabled(count > 0);
        done.setText(count == 0 ? "Review selection" : "Review (" + count + ")");
        done.setContentDescription("Review " + count + (count == 1 ? " selected file" : " selected files"));
    }

    private void finishSelection() {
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
        String label = open ? "Close search" : "Search this folder";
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
            boolean folder = entry.isFolder(), checked = !folder && selected.contains(entry.uri);
            ImageView icon = row.findViewById(R.id.browser_row_icon);
            icon.setImageResource(folder ? R.drawable.ic_browse_folder :
                    FileBrowserRules.isPackage(entry.name) ? R.drawable.ic_package : R.drawable.ic_file);
            ((TextView)row.findViewById(R.id.browser_row_name)).setText(entry.name);
            TextView info = row.findViewById(R.id.browser_row_info);
            info.setVisibility(folder ? View.GONE : View.VISIBLE);
            info.setText(folder ? "" :
                    (entry.size < 0 ? "Unknown size" : Formatter.formatFileSize(FileBrowserActivity.this, entry.size)) +
                            (entry.modified > 0 ? "  •  " + android.text.format.DateFormat.getDateFormat(FileBrowserActivity.this)
                                    .format(new Date(entry.modified)) : ""));
            CheckBox box = row.findViewById(R.id.browser_row_checked);
            box.setVisibility(folder ? View.GONE : View.VISIBLE);
            box.setChecked(checked);
            row.findViewById(R.id.browser_row_arrow).setVisibility(folder ? View.VISIBLE : View.GONE);
            row.setBackgroundColor(checked ? getColor(R.color.soft) : android.graphics.Color.TRANSPARENT);
            row.setContentDescription(entry.name + (folder ? ", folder" : checked ? ", selected" : ", not selected"));
            return row;
        }
    }
}
