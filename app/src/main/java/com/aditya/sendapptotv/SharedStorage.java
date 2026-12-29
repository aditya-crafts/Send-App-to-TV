package com.aditya.sendapptotv;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Detect actual mounted shared-storage volumes, not private application directories. */
final class SharedStorage {
    static boolean hasAccess(Context context) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED &&
                (Build.VERSION.SDK_INT < 29 || Environment.isExternalStorageLegacy());
    }

    static void requestAccess(android.app.Activity activity, int request) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:" + activity.getPackageName())));
            } catch (RuntimeException e) {
                try { activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
                catch (RuntimeException unavailable) {
                    android.widget.Toast.makeText(activity,"Open Settings → All files access to allow this app.",android.widget.Toast.LENGTH_LONG).show();
                }
            }
        } else activity.requestPermissions(Build.VERSION.SDK_INT < 29
                ? new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}
                : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},request);
    }

    static final class Volume {
        final File root;
        final String label;
        Volume(File root, String label) { this.root = root; this.label = label; }
    }

    static List<Volume> volumes(Context context) {
        List<Volume> result = new ArrayList<>();
        add(result, Environment.getExternalStorageDirectory(), "Internal storage");
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                StorageManager manager = context.getSystemService(StorageManager.class);
                if (manager != null) for (StorageVolume volume : manager.getStorageVolumes())
                    if (!volume.isPrimary() && volume.getDirectory() != null &&
                            (Environment.MEDIA_MOUNTED.equals(volume.getState()) ||
                                    Environment.MEDIA_MOUNTED_READ_ONLY.equals(volume.getState())))
                        add(result, volume.getDirectory(), volume.getDescription(context));
            } else {
                for (File file : context.getExternalFilesDirs(null)) {
                    if (file == null) continue;
                    for (int n = 0; n < 4 && file != null; n++) file = file.getParentFile();
                    if (file != null) add(result, file, "SD card • " + file.getName());
                }
            }
        } catch (RuntimeException ignored) {}
        return result;
    }

    private static void add(List<Volume> volumes, File file, String label) {
        if (file == null) return;
        try {
            File root = file.getCanonicalFile();
            if (!root.isDirectory()) return;
            for (Volume volume : volumes) if (volume.root.equals(root)) return;
            volumes.add(new Volume(root, label));
        } catch (IOException | SecurityException ignored) {}
    }

    static Volume volumeFor(Context context, File file) {
        if (file == null) return null;
        for (Volume volume : volumes(context)) {
            try { if (FileBrowserRules.allowed(volume.root, file)) return volume; }
            catch (IOException | RuntimeException ignored) {}
        }
        return null;
    }

    private SharedStorage() {}
}
