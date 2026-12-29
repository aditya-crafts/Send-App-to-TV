package com.aditya.sendapptotv;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.Locale;

/** Publish complete files only; Android 10+ needs no storage permission. */
final class ReceivedFiles implements ReceiveProtocol.Destination {
    static final String FOLDER = "Send App to TV";
    static final String LOCATION = "Downloads/" + FOLDER;
    private final Context context;
    private final File customFolder;
    ReceivedFiles(Context context) throws IOException {
        this.context = context.getApplicationContext();
        customFolder=StoragePrefs.custom(context,StoragePrefs.RECEIVE).isEmpty()?null:
            StoragePrefs.validate(context,StoragePrefs.selected(context,StoragePrefs.RECEIVE),true);
    }
    String location(){return customFolder==null?LOCATION:customFolder.getAbsolutePath();}

    @Override public long available() throws IOException {
        try {
            return Math.max(0, new StatFs(customFolder==null?Environment.getExternalStorageDirectory().getAbsolutePath():StoragePrefs.validate(context,customFolder,true).getAbsolutePath())
                    .getAvailableBytes() - 16L * 1024 * 1024);
        } catch (RuntimeException e) { throw new IOException("Phone storage not available", e); }
    }

    @Override public ReceiveProtocol.FileTarget open(String filename) throws IOException {
        if (customFolder==null && Build.VERSION.SDK_INT >= 29) return media(filename);
        File folder = customFolder==null?StoragePrefs.defaultReceive():StoragePrefs.validate(context,customFolder,true);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create download folder");
        File pending = File.createTempFile(".receiving-", ".part", folder);
        final FileOutputStream output;
        try { output = new FileOutputStream(pending); }
        catch (IOException e) { pending.delete(); throw e; }
        return new ReceiveProtocol.FileTarget() {
            boolean done;
            public OutputStream stream() { return output; }
            public void commit() throws IOException {
                output.close();
                File result = new File(folder, filename);
                for (int i = 1; !result.createNewFile(); i++) {
                    if (i > 10000) throw new IOException("Too many files with this name");
                    int dot = filename.lastIndexOf('.');
                    String stem = dot > 0 ? filename.substring(0, dot) : filename;
                    String ext = dot > 0 ? filename.substring(dot) : "";
                    result = new File(folder, stem + " (" + i + ")" + ext);
                }
                if (!pending.renameTo(result)) {
                    result.delete();
                    throw new IOException("Could not save file");
                }
                done = true;
                try { android.media.MediaScannerConnection.scanFile(context,new String[]{result.getAbsolutePath()},null,null); } catch(RuntimeException ignored) {}
            }
            public void close() throws IOException {
                try { output.close(); } finally { if (!done) pending.delete(); }
            }
        };
    }

    private ReceiveProtocol.FileTarget media(String filename) throws IOException {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("MediaStore Downloads requires Android 10 or newer");
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
        int dot = filename.lastIndexOf('.');
        String mime = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                filename.substring(dot + 1).toLowerCase(Locale.ROOT));
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime == null ? "application/octet-stream" : mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Could not create download");
        final OutputStream output;
        try {
            output = resolver.openOutputStream(uri, "w");
            if (output == null) throw new IOException("Could not open download");
        } catch (IOException | RuntimeException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        return new ReceiveProtocol.FileTarget() {
            boolean done;
            public OutputStream stream() { return output; }
            public void commit() throws IOException {
                output.close();
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(uri, ready, null, null) != 1)
                    throw new IOException("Could not publish download");
                done = true;
            }
            public void close() throws IOException {
                try { output.close(); } finally { if (!done) resolver.delete(uri, null, null); }
            }
        };
    }
}
