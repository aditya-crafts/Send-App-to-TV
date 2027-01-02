package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Native Android Files folder picker; the built-in file manager still uses local paths. */
final class StorageFolderPicker {
    static final int RECEIVE_REQUEST=53, BROWSER_REQUEST=54;
    private static final String AUTHORITY="com.android.externalstorage.documents";

    static void choose(Activity a,String key,Runnable changed){
        if(!SharedStorage.hasAccess(a)){
            new AlertDialog.Builder(a).setTitle("Storage access needed")
                .setMessage("The built-in file manager needs shared-storage access for your chosen folder. Allow access, then choose the folder.")
                .setNegativeButton("Cancel",null).setNeutralButton("Reset to default",(d,w)->reset(a,key,changed))
                .setPositiveButton("Allow",(d,w)->SharedStorage.requestAccess(a,52)).show();
            return;
        }
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        Uri initial=initialUri(a,key);
        if(initial!=null)intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,initial);
        try{a.startActivityForResult(intent,StoragePrefs.RECEIVE.equals(key)?RECEIVE_REQUEST:BROWSER_REQUEST);}
        catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(a,"Android Files folder picker is unavailable.",Toast.LENGTH_LONG).show();
        }
    }
    static void confirmReset(Activity a,String key,Runnable changed){
        new AlertDialog.Builder(a).setTitle("Reset folder?")
            .setMessage("Restore "+(StoragePrefs.RECEIVE.equals(key)?ReceivedFiles.LOCATION:"Downloads")+" as the default?")
            .setNegativeButton("Cancel",null).setPositiveButton("Reset",(d,w)->reset(a,key,changed)).show();
    }
    static boolean handles(int request){return request==RECEIVE_REQUEST||request==BROWSER_REQUEST;}
    static void accept(Activity a,int request,Intent data,Runnable changed){
        Uri tree=data.getData();
        String key=request==RECEIVE_REQUEST?StoragePrefs.RECEIVE:StoragePrefs.BROWSER;
        try{
            if(tree==null||!"content".equals(tree.getScheme())||!AUTHORITY.equals(tree.getAuthority())||!DocumentsContract.isTreeUri(tree))
                throw new IOException("Select a local folder: open Internal storage or SD card from the Files menu, not a cloud or Downloads provider.");
            File chosen=LocalTreePaths.resolve(DocumentsContract.getTreeDocumentId(tree),volumes(a));
            chosen=StoragePrefs.validate(a,chosen,StoragePrefs.RECEIVE.equals(key));
            int modes=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            int required=Intent.FLAG_GRANT_READ_URI_PERMISSION|(StoragePrefs.RECEIVE.equals(key)?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0);
            if((modes&required)!=required)throw new IOException("Android Files did not grant the required folder access.");
            Uri previous=storedUri(a,key);
            if((modes&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=0)a.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);else a.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            StoragePrefs.prefs(a).edit().putString(key,chosen.getAbsolutePath()).putString(key+"_tree",tree.toString()).apply();
            if(previous!=null&&!previous.equals(tree))releaseUnused(a,previous);
            changed.run();
        }catch(IOException|RuntimeException e){
            new AlertDialog.Builder(a).setTitle("Folder not saved")
                .setMessage(e.getMessage()==null?"Choose an accessible local shared-storage folder.":e.getMessage())
                .setNegativeButton("Cancel",null).setPositiveButton("Choose another",(d,w)->choose(a,key,changed)).show();
        }
    }
    private static Map<String,File> volumes(Activity a)throws IOException{
        Map<String,File> result=new LinkedHashMap<>();
        File primary=Environment.getExternalStorageDirectory().getCanonicalFile();
        for(SharedStorage.Volume volume:SharedStorage.volumes(a)){
            String id=volume.root.equals(primary)?"primary":volume.root.getName();
            result.put(id,volume.root);
        }
        return result;
    }
    private static Uri initialUri(Activity a,String key){
        try{
            File folder=StoragePrefs.selected(a,key).getCanonicalFile();
            if(!folder.isDirectory())folder=StoragePrefs.downloads().getCanonicalFile();
            for(Map.Entry<String,File> entry:volumes(a).entrySet()){
                if(!FileBrowserRules.allowed(entry.getValue(),folder))continue;
                String relative=folder.getCanonicalPath().substring(entry.getValue().getCanonicalPath().length());
                if(relative.startsWith("/"))relative=relative.substring(1);
                return DocumentsContract.buildDocumentUri(AUTHORITY,entry.getKey()+":"+relative);
            }
        }catch(IOException|RuntimeException ignored){}
        return null;
    }
    private static void reset(Activity a,String key,Runnable changed){
        Uri previous=storedUri(a,key);
        StoragePrefs.prefs(a).edit().remove(key).remove(key+"_tree").apply();
        if(previous!=null)releaseUnused(a,previous);
        changed.run();
    }
    private static Uri storedUri(Activity a,String key){
        String value=StoragePrefs.prefs(a).getString(key+"_tree","");
        return value.isEmpty()?null:Uri.parse(value);
    }
    private static void releaseUnused(Activity a,Uri uri){
        if(uri.equals(storedUri(a,StoragePrefs.RECEIVE))||uri.equals(storedUri(a,StoragePrefs.BROWSER)))return;
        try{
            for(android.content.UriPermission grant:a.getContentResolver().getPersistedUriPermissions()){
                if(!uri.equals(grant.getUri()))continue;
                int flags=(grant.isReadPermission()?Intent.FLAG_GRANT_READ_URI_PERMISSION:0)|(grant.isWritePermission()?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0);
                if(flags!=0)a.getContentResolver().releasePersistableUriPermission(uri,flags);
            }
        }catch(RuntimeException ignored){}
    }
    private StorageFolderPicker(){}
}
