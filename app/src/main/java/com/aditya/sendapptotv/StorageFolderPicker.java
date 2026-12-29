package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/** Folder-only picker using the same shared-storage restrictions as the file browser. */
final class StorageFolderPicker {
    static void choose(Activity a,String key,Runnable changed){
        if(!SharedStorage.hasAccess(a)){
            new AlertDialog.Builder(a).setTitle("Storage access needed")
                .setMessage("Allow access to browse and choose a custom folder. You can keep the default without changing permissions.")
                .setNegativeButton("Cancel",null).setNeutralButton("Reset to default",(d,w)->reset(a,key,changed))
                .setPositiveButton("Allow",(d,w)->SharedStorage.requestAccess(a,52)).show();
            return;
        }
        File folder=StoragePrefs.selected(a,key);
        try{folder=StoragePrefs.validate(a,folder,false);}catch(Exception e){folder=StoragePrefs.browserStart(a);}
        show(a,key,folder,changed);
    }
    private static void reset(Activity a,String key,Runnable changed){StoragePrefs.prefs(a).edit().remove(key).apply();changed.run();}
    private static void show(Activity a,String key,File folder,Runnable changed){
        if(a.isFinishing()||a.isDestroyed())return;
        ArrayList<String> names=new ArrayList<>();ArrayList<File> locations=new ArrayList<>();
        SharedStorage.Volume volume=SharedStorage.volumeFor(a,folder);
        if(volume!=null&&!volume.root.equals(folder)){
            names.add("↑ Parent folder");locations.add(folder.getParentFile());
        }
        for(SharedStorage.Volume v:SharedStorage.volumes(a))if(!v.root.equals(folder)){
            names.add(v.label);locations.add(v.root);
        }
        File[] children=folder.listFiles(File::isDirectory);
        if(children!=null&&volume!=null){
            Arrays.sort(children,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
            for(File child:children)try{
                if(FileBrowserRules.visible(volume.root,child,false)&&child.canRead()){
                    names.add("📁 "+child.getName());locations.add(child.getCanonicalFile());
                }
            }catch(Exception ignored){}
        }
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(StoragePrefs.RECEIVE.equals(key)?"Phone receive folder":"File manager start folder")
            .setMessage(folder.getAbsolutePath()).setItems(names.toArray(new String[0]),(d,i)->show(a,key,locations.get(i),changed))
            .setNegativeButton("Cancel",null).setNeutralButton("Reset",(d,w)->reset(a,key,changed))
            .setPositiveButton("Use this folder",null).create();
        // A list dialog's message and list cannot both be reliably shown by every OEM.
        dialog.setTitle((StoragePrefs.RECEIVE.equals(key)?"Receive files in":"Open file manager in")+"\n"+folder.getAbsolutePath());
        dialog.setMessage(null);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                File chosen=StoragePrefs.validate(a,folder,StoragePrefs.RECEIVE.equals(key));
                StoragePrefs.prefs(a).edit().putString(key,chosen.getAbsolutePath()).apply();changed.run();dialog.dismiss();
            }catch(Exception e){Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show();}
        });
    }
    private StorageFolderPicker(){}
}
