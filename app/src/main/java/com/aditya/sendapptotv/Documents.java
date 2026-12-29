package com.aditya.sendapptotv;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
final class Documents {
    final Uri uri; final ContentResolver resolver; final String name; final long size;
    private final WifiSendProtocol.FileTimes times;
    Documents(ContentResolver resolver,Uri uri) throws IOException {
        this.resolver=resolver;this.uri=uri;
        String n=null;long s=-1,m=0,c=0,a=0;
        try(Cursor row=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE,"last_modified","created","last_read"},null,null,null)) {
            if(row!=null&&row.moveToFirst()){
                int i=row.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(i>=0)n=row.getString(i);
                s=number(row,OpenableColumns.SIZE,-1);
                m=number(row,"last_modified",0);c=number(row,"created",0);a=number(row,"last_read",0);
            }
        }
        if(n==null||n.isEmpty()||s<0)throw new IOException("Unable to read selected file metadata.");
        name=n;size=s;times=WifiSendProtocol.FileTimes.resolve(m,c,a,System.currentTimeMillis());
    }
    private static long number(Cursor c,String key,long fallback){int i=c.getColumnIndex(key);return i<0||c.isNull(i)?fallback:c.getLong(i);}
    WifiSendProtocol.FileTimes fileTimes(){return times;}
    InputStream open()throws IOException{InputStream s=resolver.openInputStream(uri);if(s==null)throw new IOException("Cannot open "+name);return s;}
}
