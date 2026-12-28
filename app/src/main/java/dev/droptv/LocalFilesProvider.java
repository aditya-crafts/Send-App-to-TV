package dev.droptv;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/** Private same-app adapter so the existing transfer service can stream local files as content URIs. */
public final class LocalFilesProvider extends ContentProvider {
    static Uri uri(Context context, File file) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".localfiles")
                .appendPath("file").appendPath(file.getAbsolutePath()).build();
    }

    @Override public boolean onCreate() { return true; }

    private File checked(Uri uri) throws FileNotFoundException {
        if (getContext() == null || !SharedStorage.hasAccess(getContext()) || uri == null ||
                uri.getPathSegments().size() != 2 || !"file".equals(uri.getPathSegments().get(0)))
            throw new FileNotFoundException("Storage access is unavailable.");
        try {
            File file = new File(uri.getPathSegments().get(1)).getCanonicalFile();
            if (SharedStorage.volumeFor(getContext(), file) == null || !file.isFile() || !file.canRead())
                throw new FileNotFoundException("Selected file is no longer available.");
            return file;
        } catch (IOException | RuntimeException e) {
            throw new FileNotFoundException("Selected file is no longer available.");
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        try {
            File file = checked(uri);
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String col : columns) row.add(OpenableColumns.DISPLAY_NAME.equals(col) ? file.getName() :
                    OpenableColumns.SIZE.equals(col) ? Long.valueOf(file.length()) : null);
        } catch (FileNotFoundException ignored) {}
        return cursor;
    }

    @Override public String getType(Uri uri) {
        try {
            String name = checked(uri).getName();
            int dot = name.lastIndexOf('.');
            String type = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                    name.substring(dot + 1).toLowerCase(Locale.ROOT));
            return type == null ? "application/octet-stream" : type;
        } catch (FileNotFoundException e) { return null; }
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only provider");
        return ParcelFileDescriptor.open(checked(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
