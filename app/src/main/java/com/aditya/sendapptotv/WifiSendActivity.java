package com.aditya.sendapptotv;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.*;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One explicit foreground sending session, independent of the ADB connection/service. */
public final class WifiSendActivity extends ThemedActivity {
    private static final int IDLE_TIMEOUT=60000;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Map<String,Peer> peers=new LinkedHashMap<>();
    private WifiLan lan;
    private WifiPeerDiscovery discovery;
    private Peer selected;
    private List<WifiSendProtocol.Source> files=Collections.emptyList();
    private long total;
    private boolean visible, ready, failedPreparation, running, completed;
    private volatile boolean cancelled, timedOut;
    private volatile Socket socket;
    private volatile long lastActivity;
    private TextView count,names,scanStatus,chosen,status,detail,hint;
    private LinearLayout peerList,choosePanel,progressCard;
    private Button scan,manual,action;
    private ProgressBar progress;
    private final Runnable watchdog=new Runnable() {
        public void run() {
            if(!running) return;
            if(SystemClock.elapsedRealtime()-lastActivity>IDLE_TIMEOUT) {
                timedOut=true; closeSocket();
            } else ui.postDelayed(this,1000);
        }
    };
    private static final class Peer {
        final String key,name;
        final Endpoint endpoint;
        Peer(String key,String name,Endpoint endpoint) { this.key=key; this.name=name; this.endpoint=endpoint; }
    }
    private static final class Source implements WifiSendProtocol.Source {
        final Documents doc;
        final WifiSendProtocol.FileTimes times;
        Source(Documents doc) { this.doc=doc; this.times=doc.fileTimes(); }
        public String name() { return doc.name; }
        public long size() { return doc.size; }
        public WifiSendProtocol.FileTimes times() { return times; }
        public InputStream open() throws IOException { return doc.open(); }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.wifi_send);
        View root=findViewById(R.id.wifi_root);
        if(Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets insets=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(insets.left,insets.top,insets.right,insets.bottom);
            return WindowInsets.CONSUMED;
        });
        count=findViewById(R.id.wifi_file_count); names=findViewById(R.id.wifi_filenames);
        scanStatus=findViewById(R.id.wifi_scan_status); chosen=findViewById(R.id.wifi_chosen);
        status=findViewById(R.id.wifi_transfer_status); detail=findViewById(R.id.wifi_transfer_detail);
        hint=findViewById(R.id.wifi_progress_hint);
        peerList=findViewById(R.id.wifi_peers); choosePanel=findViewById(R.id.wifi_choose_panel);
        progressCard=findViewById(R.id.wifi_progress_card);
        scan=findViewById(R.id.wifi_scan); manual=findViewById(R.id.wifi_manual);
        action=findViewById(R.id.wifi_action); progress=findViewById(R.id.wifi_progress);
        findViewById(R.id.wifi_back).setOnClickListener(v->back());
        scan.setOnClickListener(v->scan());
        manual.setOnClickListener(v->manual());
        action.setOnClickListener(v->{
            if(completed||failedPreparation) finish();
            else if(running) cancelTransfer();
            else send();
        });
        if(Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        prepare(getIntent().getClipData());
    }

    private void prepare(ClipData clip) {
        ArrayList<Uri> uris=new ArrayList<>();
        if(clip!=null) {
            LinkedHashSet<Uri> unique=new LinkedHashSet<>();
            for(int i=0;i<clip.getItemCount();i++) {
                Uri uri=clip.getItemAt(i).getUri();
                if(uri!=null&&"content".equals(uri.getScheme())) unique.add(uri);
            }
            uris.addAll(unique);
        }
        worker.execute(()->{
            try {
                ArrayList<WifiSendProtocol.Source> found=new ArrayList<>();
                for(Uri uri:uris) found.add(new Source(new Documents(getContentResolver(),uri)));
                long size=WifiSendProtocol.total(found);
                ui.post(()->{
                    if(isFinishing()||isDestroyed()) return;
                    files=found; total=size; ready=true;
                    count.setText(files.size()+(files.size()==1?" file":" files")+" • "+Formatter.formatFileSize(this,total));
                    StringBuilder list=new StringBuilder();
                    for(int i=0;i<Math.min(files.size(),3);i++) {
                        if(i>0) list.append('\n');
                        list.append(files.get(i).name());
                    }
                    if(files.size()>3) list.append("\n+ ").append(files.size()-3).append(" more");
                    names.setText(list);
                    updateAction();
                });
            } catch(IOException|RuntimeException e) {
                TransferService.LOG.add("Wi-Fi file selection • Error: "+e.toString());
                final String message=FriendlyErrors.describe(e,FriendlyErrors.Area.FILES);
                ui.post(()->{
                    if(isFinishing()||isDestroyed()) return;
                    failedPreparation=true; ready=false;
                    count.setText("Can't read selected files"); names.setText(message);
                    stopDiscovery(); choosePanel.setVisibility(View.GONE); updateAction();
                });
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        visible=true;
        if(!running&&!completed&&!failedPreparation) scan();
    }
    @Override protected void onStop() {
        visible=false; stopDiscovery();
        if(running) cancelTransfer();
        super.onStop();
    }
    private void stopDiscovery() {
        if(discovery!=null) { discovery.close(); discovery=null; }
    }
    private void scan() {
        if(running||completed||failedPreparation) return;
        stopDiscovery(); peers.clear(); selected=null;
        lan=WifiLan.find(this);
        renderPeers();
        if(lan==null) {
            scanStatus.setText("Connect to a local Wi-Fi network first.");
            return;
        }
        scanStatus.setText("Looking for receivers…");
        discovery=new WifiPeerDiscovery(this,lan,new WifiPeerDiscovery.Listener() {
            public void found(String key,String name,Endpoint endpoint) {
                if(!visible||running||completed) return;
                // A service's address is its transfer endpoint, not its raw ADB serial.
                Peer peer=new Peer(key,name,endpoint);
                peers.put(key,peer);
                if(selected!=null&&selected.key.equals(key)) selected=peer;
                scanStatus.setText(peers.size()+(peers.size()==1?" receiver found":" receivers found"));
                renderPeers();
            }
            public void lost(String key) {
                peers.remove(key);
                if(selected!=null&&selected.key.equals(key)) selected=null;
                renderPeers();
            }
            public void finished(String reason) {
                discovery=null;
                scanStatus.setText(peers.isEmpty()?reason:"Scan complete • choose your receiver");
            }
        });
        discovery.start();
    }
    private void renderPeers() {
        peerList.removeAllViews();
        peerList.setVisibility(peers.isEmpty()?View.GONE:View.VISIBLE);
        Set<String> endpoints=new HashSet<>();
        for(Peer peer:peers.values()) {
            if(!endpoints.add(peer.endpoint.toString())) continue;
            boolean checked=selected!=null&&selected.endpoint.toString().equals(peer.endpoint.toString());
            Button row=new Button(new ContextThemeWrapper(this,R.style.DeviceAction));
            row.setText((checked?"✓ ":"")+peer.name+"\n"+peer.endpoint);
            row.setContentDescription(peer.name+", "+peer.endpoint+(checked?", selected":""));
            row.setTextColor(ThemePrefs.color(this, R.color.ink));
            row.setOnClickListener(v->{ selected=peer; renderPeers(); });
            peerList.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        chosen.setText(selected==null?"No receiver selected":"To: "+selected.name+" • "+selected.endpoint);
        updateAction();
    }
    private void manual() {
        if(running||completed) return;
        WifiLan current=WifiLan.find(this);
        if(current==null) { scanStatus.setText("Connect to a local Wi-Fi network first."); return; }
        if(lan==null||!lan.same(current)) {
            stopDiscovery(); peers.clear(); selected=null; lan=current; renderPeers();
        }
        LinearLayout fields=new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        int padding=Math.round(20*getResources().getDisplayMetrics().density);
        fields.setPadding(padding,0,padding,0);
        EditText ip=new EditText(new ContextThemeWrapper(this,R.style.Field));
        ip.setHint("TV IP address (e.g. 192.168.1.50)");
        ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setSingleLine(true);
        EditText port=new EditText(new ContextThemeWrapper(this,R.style.Field));
        port.setHint("Receiver port"); port.setText(String.valueOf(ReceiveProtocol.PORT));
        port.setInputType(InputType.TYPE_CLASS_NUMBER); port.setSingleLine(true);
        fields.addView(ip,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=padding/2;
        fields.addView(port,lp);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Manual Wi-Fi receiver").setView(fields)
                .setNegativeButton("Cancel",null).setPositiveButton("Select",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try {
                Endpoint endpoint=new Endpoint(ip.getText().toString(),port.getText().toString());
                if(lan==null||!lan.allows(endpoint)) throw new IllegalArgumentException("Receiver must be on the same local network.");
                Peer peer=new Peer("manual:"+endpoint,"Manual receiver",endpoint);
                peers.put(peer.key,peer); selected=peer; renderPeers(); dialog.dismiss();
            } catch(IllegalArgumentException e) { ip.setError(e.getMessage()); }
        }));
        dialog.show();
    }
    private void updateAction() {
        if(completed||failedPreparation) { action.setEnabled(true); action.setText("Done"); }
        else if(running) { action.setEnabled(!cancelled); action.setText(cancelled?"Cancelling…":"Cancel transfer"); }
        else {
            action.setEnabled(ready&&selected!=null);
            action.setText(ready?"Send "+files.size()+(files.size()==1?" file":" files"):"Send files");
        }
    }
    private void send() {
        if(!ready||selected==null||running||completed) return;
        final WifiLan current=WifiLan.find(this);
        final Peer target=selected;
        if(lan==null||!lan.same(current)||!current.allows(target.endpoint)) {
            Toast.makeText(this,"Wi-Fi changed. Scan for receivers again.",Toast.LENGTH_LONG).show(); scan(); return;
        }
        stopDiscovery(); running=true; cancelled=false; timedOut=false;
        lastActivity=SystemClock.elapsedRealtime();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        choosePanel.setVisibility(View.GONE); progressCard.setVisibility(View.VISIBLE);
        status.setText("Connecting to "+target.name); detail.setText(target.endpoint.toString());
        hint.setText("Keep this screen open until the receiver confirms the transfer.");
        progress.setIndeterminate(true);
        updateAction(); ui.removeCallbacks(watchdog); ui.postDelayed(watchdog,1000);
        TransferService.LOG.add("Wi-Fi send • "+files.size()+" file(s) → "+target.endpoint);
        worker.execute(()->{
            String failure=null;
            try {
                try(Socket connection=current.socket()) {
                    socket=connection;
                    check(); current.connect(connection,target.endpoint);
                    final long[] lastUi={0};
                    WifiSendProtocol.send(connection.getOutputStream(),connection.getInputStream(),ReceivePanel.deviceName(this),files,
                        new WifiSendProtocol.Observer() {
                            public void checkCancelled() throws IOException { check(); }
                            public void progress(String filename,int index,int count,long sent,long bytes) throws IOException {
                                check();
                                long now=SystemClock.elapsedRealtime(); lastActivity=now;
                                if(now-lastUi[0]<125 && sent!=bytes) return;
                                lastUi[0]=now;
                                int percent=bytes==0?100:(int)Math.min(100,(100.0*sent)/bytes);
                                ui.post(()->{
                                    if(!running||cancelled||isDestroyed()) return;
                                    status.setText("Sending "+index+" of "+count+" • "+percent+"%");
                                    progress.setIndeterminate(false); progress.setProgress(percent);
                                    detail.setText(filename+"\n"+Formatter.formatFileSize(WifiSendActivity.this,sent)+" / "+
                                            Formatter.formatFileSize(WifiSendActivity.this,bytes));
                                });
                            }
                            public void awaitingAck() throws IOException {
                                check(); lastActivity=SystemClock.elapsedRealtime();
                                ui.post(()->{
                                    if(!running||cancelled||isDestroyed()) return;
                                    status.setText("Waiting for receiver…");
                                    detail.setText("All bytes sent. Waiting for confirmation.");
                                    progress.setIndeterminate(true);
                                });
                            }
                        });
                }
            } catch(IOException|RuntimeException e) { TransferService.LOG.add("Wi-Fi send • Error: "+e.toString()); failure=FriendlyErrors.describe(e,FriendlyErrors.Area.WIFI_SEND); }
            finally { socket=null; }
            final String error=failure;
            if(error==null)TransferNotifications.post(this,true,"Wi-Fi transfer complete",files.size()+" file(s) confirmed by "+target.name);
            else if(!cancelled)TransferNotifications.post(this,false,"Wi-Fi transfer not confirmed",error);
            ui.post(()->finished(target,error));
        });
    }
    private void check() throws IOException {
        if(cancelled||Thread.currentThread().isInterrupted()) throw new IOException("Transfer cancelled.");
        if(timedOut) throw new IOException("Receiver stopped responding.");
    }
    private void finished(Peer target,String error) {
        ui.removeCallbacks(watchdog);
        if(isDestroyed()||isFinishing()) return;
        running=false; getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress.setIndeterminate(false);
        if(error==null) {
            completed=true; progress.setProgress(100);
            status.setText("Transfer complete"); detail.setText(files.size()+(files.size()==1?" file":" files")+" sent to "+target.name);
            hint.setText("The receiver confirmed successful delivery.");
            TransferService.LOG.add("Wi-Fi send • Receiver confirmed "+files.size()+" file(s).");
        } else {
            status.setText(cancelled?"Transfer stopped":"Transfer not confirmed");
            detail.setText(cancelled?"Cancelled.":timedOut?"Receiver stopped responding.":error);
            hint.setText("Check the TV for any completed or partial files before sending again.");
            choosePanel.setVisibility(View.VISIBLE);
            TransferService.LOG.add("Wi-Fi send • "+(cancelled?"Cancelled":error));
            if(visible) scan();
        }
        updateAction();
    }
    private void cancelTransfer() {
        if(!running||cancelled) return;
        cancelled=true;
        status.setText("Cancelling…"); updateAction(); closeSocket();
    }
    private void closeSocket() {
        Socket active=socket;
        if(active!=null) try { active.close(); } catch(IOException ignored) {}
    }
    @Override public void onBackPressed() { back(); }
    private void back() {
        if(!running) { finish(); return; }
        new AlertDialog.Builder(this).setTitle("Stop transfer?")
                .setMessage("The receiver may already have saved some files.")
                .setNegativeButton("Keep sending",null).setPositiveButton("Stop",(d,w)->{ cancelTransfer(); finish(); }).show();
    }
    @Override protected void onDestroy() {
        stopDiscovery(); ui.removeCallbacks(watchdog); cancelled=true; closeSocket(); worker.shutdownNow();
        super.onDestroy();
    }
}
