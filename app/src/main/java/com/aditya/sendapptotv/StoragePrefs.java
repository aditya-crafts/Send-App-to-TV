package com.aditya.sendapptotv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import java.io.File;
import java.io.IOException;

final class StoragePrefs {
    static final String RECEIVE="receive_folder", BROWSER="browser_folder", TV="tv_folder", NOTIFY="completion_notifications";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("storage_transfers",Context.MODE_PRIVATE);}
    static File downloads(){return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);}
    static File defaultReceive(){return new File(downloads(),ReceivedFiles.FOLDER);}
    static String tv(Context c){return prefs(c).getString(TV,TransferPaths.DEFAULT_TV);}
    static boolean notifyResults(Context c){return prefs(c).getBoolean(NOTIFY,true);}
    static String custom(Context c,String key){return prefs(c).getString(key,"");}
    static File selected(Context c,String key){String p=custom(c,key);return p.isEmpty()?(RECEIVE.equals(key)?defaultReceive():downloads()):new File(p);}
    static File validate(Context c,File folder,boolean writable)throws IOException {
        if(!SharedStorage.hasAccess(c))throw new IOException("Allow shared-storage access to choose this folder.");
        File resolved=folder.getCanonicalFile();
        if(SharedStorage.volumeFor(c,resolved)==null||!resolved.isDirectory()||!resolved.canRead()||(writable&&!resolved.canWrite()))
            throw new IOException("Folder is unavailable or "+(writable?"not writable.":"not readable."));
        return resolved;
    }
    static File browserStart(Context c){
        try{return validate(c,selected(c,BROWSER),false);}catch(IOException|RuntimeException e){
            File fallback=downloads();
            try{return validate(c,fallback,false);}catch(IOException|RuntimeException ignored){return Environment.getExternalStorageDirectory();}
        }
    }
    static String label(Context c,String key){
        if(TV.equals(key))return tv(c);
        String custom=custom(c,key);
        if(custom.isEmpty())return RECEIVE.equals(key)?ReceivedFiles.LOCATION:"Downloads";
        File folder=new File(custom); SharedStorage.Volume v=SharedStorage.volumeFor(c,folder);
        if(v!=null)try{return v.label+folder.getCanonicalPath().substring(v.root.getCanonicalPath().length());}catch(IOException ignored){}
        return custom;
    }
    private StoragePrefs(){}
}
