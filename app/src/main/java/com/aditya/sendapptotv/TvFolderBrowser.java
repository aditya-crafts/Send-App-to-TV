package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Browse public shared storage on the currently connected TV; no writes during navigation. */
final class TvFolderBrowser {
    private final Activity activity;
    private final TransferService service;
    private final Runnable changed,manual;
    private AlertDialog dialog;
    private TextView pathLabel,status;
    private Button up,home;
    private ListView list;
    private ArrayAdapter<String> adapter;
    private String path;
    private boolean loading;
    TvFolderBrowser(Activity activity,TransferService service,Runnable changed,Runnable manual){
        this.activity=activity;this.service=service;this.changed=changed;this.manual=manual;
    }
    void show(){
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(8),dp(20),dp(8));
        pathLabel=new TextView(activity);pathLabel.setTextIsSelectable(true);content.addView(pathLabel);
        LinearLayout bar=new LinearLayout(activity);
        up=new Button(activity);up.setText("Up");bar.addView(up,new LinearLayout.LayoutParams(0,-2,1));
        home=new Button(activity);home.setText("TV storage");bar.addView(home,new LinearLayout.LayoutParams(0,-2,1));content.addView(bar);
        status=new TextView(activity);status.setTextSize(12);content.addView(status);
        list=new ListView(activity);adapter=new ArrayAdapter<>(activity,android.R.layout.simple_list_item_1,new ArrayList<>());
        list.setAdapter(adapter);content.addView(list,new LinearLayout.LayoutParams(-1,dp(240)));
        dialog=new AlertDialog.Builder(activity).setTitle("Choose TV folder (ADB)").setView(content)
            .setNegativeButton("Cancel",null).setNeutralButton("Manual / reset",(d,w)->manual.run())
            .setPositiveButton("Use this folder",null).create();
        dialog.show();
        up.setOnClickListener(v->{String parent=RemoteFolders.parent(path);if(parent!=null)load(parent);});
        home.setOnClickListener(v->load(RemoteFolders.ROOT));
        list.setOnItemClickListener((p,v,i,id)->{if(!loading){String name=adapter.getItem(i);if(name!=null)load(RemoteFolders.child(path,name));}});
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                String chosen=TransferPaths.tvPath(path);
                StoragePrefs.prefs(activity).edit().putString(StoragePrefs.TV,chosen).apply();changed.run();dialog.dismiss();
            }catch(IllegalArgumentException e){status.setText(e.getMessage());}
        });
        String initial=StoragePrefs.tv(activity);
        try{initial=RemoteFolders.browsePath(initial);}catch(IllegalArgumentException e){initial=RemoteFolders.ROOT;}
        load(initial);
    }
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private void load(String destination){
        if(loading)return;
        path=destination;pathLabel.setText(path);status.setText("Loading folders…");adapter.clear();loading=true;
        updateButtons(false);
        try{service.browseTvFolder(path,(data,error)->{
            if(!dialog.isShowing()||activity.isFinishing()||activity.isDestroyed())return;
            loading=false;
            if(data==null){status.setText(error==null?"Could not read folder.":error);updateButtons(false);return;}
            adapter.addAll(data.names);
            boolean writable=data.writable&&!path.equals(RemoteFolders.root(path));
            status.setText(!data.writable?"Folder is read-only":path.equals(RemoteFolders.root(path))?"Choose a subfolder":data.names.isEmpty()?"No subfolders":"Choose a folder or open a subfolder");
            updateButtons(writable);
        });}catch(RuntimeException e){loading=false;status.setText(e.getMessage());updateButtons(false);}
    }
    private void updateButtons(boolean canSelect){
        up.setEnabled(!loading&&RemoteFolders.parent(path)!=null);
        home.setEnabled(!loading);
        list.setEnabled(!loading);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!loading);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!loading&&canSelect);
    }
}
