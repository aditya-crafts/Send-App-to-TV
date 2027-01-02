package com.aditya.sendapptotv.remote;

import android.app.*;
import com.aditya.sendapptotv.R;
import com.aditya.sendapptotv.ThemedActivity;
import com.aditya.sendapptotv.TransferService;
import com.aditya.sendapptotv.MainActivity;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.nsd.*;
import android.text.InputFilter;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class RemoteActivity extends ThemedActivity {
    private int ACCENT,TEXT,MUTED,DANGER;
    static final int PADDING=18,HEADER=62;
    final ExecutorService worker=Executors.newSingleThreadExecutor(),writer=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    long lastHaptic=0;
    volatile TlsLink link;
    volatile TvProtocol.State remoteState=new TvProtocol.State();
    volatile int generation=0;
    volatile boolean ready=false;
    int queued=0;
    String host="",deviceName="",status="Not connected";
    boolean connecting=false;
    SharedPreferences prefs;
    FrameLayout screen;
    LinearLayout root,content;
    static final String PREF_HAPTIC="touch_vibration",PREF_RECONNECT="reconnect_last";
    ScrollView scroll;
    String keyboardDraft="";
    final LiveEditor liveEditor=new LiveEditor();
    EditText keyboardInput;
    TextView keyboardStatus;
    Button keyboardPrimary,pasteButton,clearButton,backspaceButton,spaceButton,enterButton;
    boolean applyingIme=false,resumed=false,pendingEnter=false;
    private boolean manualMode=false, adbBound=false, manualSending=false;
    private TransferService adbService;
    private LinearLayout autoCard,manualCard;
    private Button automaticTab,manualTab,manualSend,manualClear,manualHome;
    private EditText manualInput;
    private TextView manualStatus,manualResult;
    private final ArrayList<Button> manualKeys=new ArrayList<>();
    private final ServiceConnection adbBinding=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder){
            adbService=((TransferService.LocalBinder)binder).get();updateManual();
        }
        public void onServiceDisconnected(ComponentName name){adbService=null;updateManual();}
    };
    private final Runnable adbRefresh=new Runnable(){
        public void run(){if(manualMode)updateManual();if(resumed)handler.postDelayed(this,500);}
    };
    long lastAutoShow=0;
    volatile long keyboardWriteEpoch=0;
    final Runnable liveFlush=()->flushLive();
    TextView statusLabel,nameLabel,detailsLabel;
    Button connectButton,findButton;
    EditText hostField;
    AlertDialog pinDialog,discoverDialog,connectionDialog;
    NsdManager nsd;
    NsdManager.DiscoveryListener discovery;
    final ArrayDeque<NsdServiceInfo> resolveQueue=new ArrayDeque<>();
    final LinkedHashMap<String,String> devices=new LinkedHashMap<>();
    boolean resolving=false;
    ArrayAdapter<String> deviceAdapter;
    TextView scanStatus;
    volatile int discoveryGeneration=0;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        ACCENT=themeColor(R.color.accent);TEXT=themeColor(R.color.ink);
        MUTED=themeColor(R.color.muted);DANGER=themeColor(R.color.danger);
        prefs=getSharedPreferences("remote_tv_service_v2",MODE_PRIVATE);nsd=(NsdManager)getSystemService(NSD_SERVICE);
        screen=new FrameLayout(this);
        screen.setBackgroundResource(R.drawable.glass_canvas);
        root=vertical();root.setFocusableInTouchMode(true);root.setPadding(dp(PADDING),dp(10),dp(PADDING),dp(10));
        FrameLayout.LayoutParams rootParams=new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER);
        int screenWidth=getResources().getConfiguration().screenWidthDp;
        if(screenWidth>500)rootParams.width=dp(500);
        screen.addView(root,rootParams);setContentView(screen);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(dp(PADDING)+bars.left,dp(10)+bars.top,dp(PADDING)+bars.right,dp(10)+Math.max(ime.bottom,bars.bottom));return insets;
        });

        LinearLayout header=horizontal();header.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton exit=new ImageButton(this);exit.setImageResource(com.aditya.sendapptotv.R.drawable.ic_back);
        exit.setColorFilter(TEXT);exit.setBackgroundResource(R.drawable.text_action);exit.setContentDescription("Back to Send App to TV");
        exit.setOnClickListener(v->finish());header.addView(exit,new LinearLayout.LayoutParams(dp(44),dp(48)));
        LinearLayout device=horizontal();device.setGravity(Gravity.CENTER_VERTICAL);device.setPadding(dp(3),dp(5),dp(7),dp(5));
        device.setBackgroundResource(R.drawable.secondary);device.setClickable(true);device.setFocusable(true);
        ImageView tv=new ImageView(this);tv.setImageResource(R.drawable.ic_display);tv.setColorFilter(ACCENT);tv.setPadding(dp(5),dp(9),dp(5),dp(9));tv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        device.addView(tv,new LinearLayout.LayoutParams(dp(35),dp(43)));
        LinearLayout labels=vertical();labels.setGravity(Gravity.CENTER_VERTICAL);labels.setPadding(dp(5),0,dp(4),0);
        nameLabel=text("Connect TV",16,TEXT,true);nameLabel.setSingleLine(true);nameLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusLabel=text("Wi-Fi pairing",12,MUTED,false);statusLabel.setSingleLine(true);statusLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(nameLabel);labels.addView(statusLabel);device.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        ImageView arrow=new ImageView(this);arrow.setImageResource(R.drawable.ic_chevron_right);arrow.setColorFilter(MUTED);arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);device.addView(arrow,new LinearLayout.LayoutParams(dp(22),-1));
        device.setOnClickListener(v->{feedback();if(manualMode)goHome();else showConnection();});header.addView(device,new LinearLayout.LayoutParams(0,dp(HEADER),1));
        root.addView(header);gap(root,14);
        hostField=field("TV IP address",false);hostField.setSingleLine(true);hostField.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);hostField.setText(startHost());

        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        content=vertical();content.setPadding(0,dp(3),0,dp(5));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content.setGravity(Gravity.TOP);
        renderModeSelector();renderKeyboard();renderManual();applyHapticPreference(root);refreshConnection();root.requestFocus();
        final Intent launch=getIntent();root.post(()->handleLaunch(launch,true));
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);handleLaunch(intent,false);
    }
    void showConnection(){
        if(!allowUnlocked())return;
        if(connectionDialog!=null&&connectionDialog.isShowing())return;
        LinearLayout wrap=vertical();wrap.setPadding(dp(20),dp(8),dp(20),dp(15));
        detailsLabel=text("",13,MUTED,false);wrap.addView(detailsLabel);gap(wrap,14);
        if(hostField.getParent() instanceof ViewGroup)((ViewGroup)hostField.getParent()).removeView(hostField);
        wrap.addView(text("TV address",12,MUTED,true));gap(wrap,6);wrap.addView(hostField,new LinearLayout.LayoutParams(-1,dp(54)));gap(wrap,12);
        findButton=button("Find TVs",true);wrap.addView(findButton,new LinearLayout.LayoutParams(-1,dp(51)));findButton.setOnClickListener(v->discover());gap(wrap,8);
        connectButton=button("Connect",false);wrap.addView(connectButton,new LinearLayout.LayoutParams(-1,dp(51)));
        connectButton.setOnClickListener(v->{if(ready||connecting){disconnect("Disconnected");if(connectionDialog!=null)connectionDialog.dismiss();}else connect(false);});
        gap(wrap,10);
        Switch reconnect=new Switch(this);reconnect.setText("Reconnect on launch");reconnect.setTextColor(TEXT);
        reconnect.setMinHeight(dp(48));reconnect.setChecked(prefs.getBoolean(PREF_RECONNECT,false));
        reconnect.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(PREF_RECONNECT,on).apply());
        wrap.addView(reconnect,new LinearLayout.LayoutParams(-1,-2));
        gap(wrap,5);Button pairAgain=button("Pair again",false);pairAgain.setBackgroundResource(R.drawable.text_action);pairAgain.setTextColor(MUTED);wrap.addView(pairAgain,new LinearLayout.LayoutParams(-1,dp(44)));pairAgain.setOnClickListener(v->{if(!ready&&!connecting)connect(true);else toast("Disconnect first.");});
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Your TV").setView(wrap).setNegativeButton("Close",null).create();
        connectionDialog=d;d.setOnDismissListener(v->{connectionDialog=null;maybeOpenIme();});d.show();styleDialog(d);d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);refreshConnection();
    }
    String pinKey(String h){return "peer:v3:"+h.toLowerCase(Locale.ROOT);}
    byte[] savedPin(String h){
        String encoded=prefs.getString(pinKey(h),null);if(encoded==null)return null;
        try{byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.NO_WRAP);return bytes.length==32?bytes:null;}catch(Exception e){return null;}
    }
    boolean validHost(String h){return h!=null&&!h.isEmpty()&&h.length()<=253&&!h.contains("/")&&!h.contains(" ")&&!h.contains("\\")&&!h.contains("\n");}
    void connect(boolean forcePair){
        String h=hostField.getText().toString().trim();if(!validHost(h)){toast("Enter the TV IP address or find TVs first.");return;}
        hideKeyboard();if(connectionDialog!=null&&connectionDialog.isShowing())connectionDialog.dismiss();host=h;prefs.edit().putString("host",h).apply();connecting=true;ready=false;deviceName="";status="Connecting…";refreshConnection();
        resetKeyboardSession();int g=++generation;byte[] pin=forcePair?null:savedPin(h);
        worker.execute(()->{
            try{TlsLink.Identity identity=AndroidIdentity.load(getApplicationContext());if(g!=generation)return;
                if(pin==null)beginPair(g,h,identity);else runRemote(g,h,identity,pin);
            }catch(Exception e){failed(g,e,pin!=null);}
        });
    }
    boolean installLink(int g,TlsLink s){if(g!=generation){s.close();return false;}link=s;if(g!=generation){s.close();return false;}return true;}
    void beginPair(int g,String h,TlsLink.Identity id)throws Exception{
        TlsLink s=new TlsLink(id,h,6467);if(!installLink(g,s))return;
        s.beginPair();
        handler.post(()->{if(g==generation){status="Enter the code shown on TV";refreshConnection();showPin(g,h,s,null);}});
    }
    void showPin(int g,String h,TlsLink s,String error){
        if(g!=generation||isFinishing())return;
        if(pinDialog!=null)pinDialog.dismiss();
        LinearLayout wrap=vertical();wrap.setPadding(dp(20),dp(12),dp(20),dp(8));
        TextView intro=text(error==null?"Enter the six-character pairing code shown on your TV.":error,14,error==null?TEXT:DANGER,false);wrap.addView(intro);gap(wrap,10);
        EditText input=field("e.g. 7FA921",false);input.setTextSize(24);input.setSingleLine(true);input.setFilters(new InputFilter[]{new InputFilter.AllCaps(),new InputFilter.LengthFilter(6)});input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);wrap.addView(input,new LinearLayout.LayoutParams(-1,dp(60)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Pair with TV").setView(wrap).setNegativeButton("Cancel",(d,w)->disconnect("Pairing cancelled")).setPositiveButton("Pair",null).create();
        pinDialog=dialog;dialog.setOnCancelListener(d->disconnect("Pairing cancelled"));dialog.setOnShowListener(d->{input.requestFocus();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String code=input.getText().toString().trim();if(!code.matches("[0-9A-Fa-f]{6}")){input.setError("Enter six characters (0–9, A–F)");return;}
            dialog.dismiss();pinDialog=null;status="Verifying code…";refreshConnection();worker.execute(()->{
                try{
                    byte[] pin=s.finishPair(code);s.close();if(g!=generation)return;
                    prefs.edit().putString(pinKey(h),android.util.Base64.encodeToString(pin,android.util.Base64.NO_WRAP)).apply();
                    handler.post(()->{if(g==generation){status="Paired. Connecting…";refreshConnection();}});
                    runRemote(g,h,s.identity,pin);
                }catch(TvProtocol.InvalidPin e){handler.post(()->{if(g==generation){status="Check the code on TV";refreshConnection();showPin(g,h,s,e.getMessage());}});}
                catch(Exception e){failed(g,e,false);}
            });
        });});
        dialog.show();styleDialog(dialog);dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    void runRemote(int g,String h,TlsLink.Identity id,byte[] pin)throws Exception{
        TlsLink s=new TlsLink(id,h,6466);if(!installLink(g,s))return;
        TvProtocol.State state=new TvProtocol.State();remoteState=state;
        try{
            s.connect(pin,25000);boolean announced=false;
            while(g==generation){
                byte[] message=s.receive();ImeField before=state.ime;byte[] answer=state.handle(message);if(answer!=null)s.send(answer);
                if(state.active&&!announced){announced=true;handler.post(()->{
                    if(g==generation){deviceName=state.name;if(deviceName!=null&&!deviceName.isEmpty())prefs.edit().putString(reportedNameKey(h),deviceName).apply();ready=true;connecting=false;status="Connected";refreshConnection();acceptIme(state.ime);toast("Connected to "+deviceName);}
                });}
                if(state.ime!=before){ImeField snapshot=state.ime;handler.post(()->{if(g==generation&&ready)acceptIme(snapshot);});}
            }
        }finally{s.close();}
    }
    void failed(int g,Exception e,boolean paired){
        if(g!=generation)return;TlsLink old=link;if(old!=null)old.close();
        handler.post(()->{
            if(g!=generation)return;boolean wasReady=ready;ready=false;connecting=false;link=null;resetKeyboardSession();status=wasReady?"Connection lost":"Connection failed";refreshConnection();
            if(manualMode)return;
            if(wasReady){toast("TV disconnected. Tap Connect to reconnect.");return;}
            String reason=ConnectionProblem.describe(e);
            String details=ConnectionProblem.details(e);
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Could not connect").setMessage(reason)
                .setPositiveButton("OK",null)
                .setNegativeButton("Copy error",(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("TV Keyboard connection error",details));toast("Error copied");});
            if(paired||savedPin(host)!=null)dialog.setNeutralButton("Pair again",(d,w)->connect(true));
            AlertDialog errorDialog=dialog.show();styleDialog(errorDialog);
        });
    }
    void disconnect(String reason){
        ++generation;ready=false;connecting=false;resetKeyboardSession();deviceName="";status=reason;TlsLink old=link;link=null;if(old!=null)old.close();if(pinDialog!=null){pinDialog.dismiss();pinDialog=null;}if(nameLabel!=null)refreshConnection();
    }
    void refreshConnection(){
        if(manualMode){updateManual();return;}
        String selected=selectedHost();
        boolean paired=validHost(selected)&&savedPin(selected)!=null;
        nameLabel.setText(ready?displayName(host):connecting?"Connecting…":paired?displayName(selected):"Connect TV");
        statusLabel.setText(ready?"●  Connected":status.equals("Not connected")||status.equals("Disconnected")?(paired?"Tap to connect":"Wi-Fi pairing"):status);
        statusLabel.setTextColor(ready?ACCENT:status.contains("failed")?DANGER:MUTED);
        if(connectButton!=null)connectButton.setText(ready?"Disconnect":connecting?"Cancel":"Connect");
        if(hostField!=null)hostField.setEnabled(!ready&&!connecting);
        if(findButton!=null){findButton.setEnabled(!ready&&!connecting);findButton.setAlpha(!ready&&!connecting?1f:.45f);}
        if(detailsLabel!=null)detailsLabel.setText(ready?(host+"  •  Encrypted connection  •  "+((remoteState.features&TvProtocol.IME)!=0?"Keyboard available":"Keyboard service unavailable")):"Connect your TV on the same Wi-Fi network. No debugging required.");
        updateKeyboardView(false);
    }
    boolean canTypeNow(){
        if(manualMode)return false;
        TvProtocol.State state=remoteState;
        return KeyboardPolicy.canType(ready&&link!=null,liveEditor.field.focused,(state.features&TvProtocol.IME)!=0)
            &&KeyboardPolicy.canSend(ready,(state.features&TvProtocol.IME)!=0,state.ime,liveEditor.field.epoch);
    }
    interface PacketProducer{byte[] produce(TvProtocol.State state,long epoch)throws Exception;}
    void enqueue(PacketProducer producer){
        if(!canTypeNow()||queued>=24)return;
        int g=generation;long gate=keyboardWriteEpoch,epoch=liveEditor.field.epoch;
        TlsLink s=link;TvProtocol.State state=remoteState;queued++;
        writer.execute(()->{
            try{
                synchronized(state){
                    if(g!=generation||gate!=keyboardWriteEpoch||!KeyboardPolicy.canSend(ready,(state.features&TvProtocol.IME)!=0,state.ime,epoch))return;
                    byte[] packet=producer.produce(state,epoch);
                    if(packet!=null&&g==generation&&gate==keyboardWriteEpoch&&ready)s.send(packet);
                }
            }catch(Exception e){handler.post(()->{if(g==generation){toast("Unable to send command.");disconnect("Connection lost");}});}
            finally{handler.post(()->queued=Math.max(0,queued-1));}
        });
    }
    void applyHapticPreference(View view){
        if(view==null||prefs==null)return;
        view.setHapticFeedbackEnabled(prefs.getBoolean(PREF_HAPTIC,true));
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)applyHapticPreference(group.getChildAt(i));}
    }
    void feedback(){
        if(root==null||!root.isAttachedToWindow()||!prefs.getBoolean(PREF_HAPTIC,true))return;
        long now=SystemClock.uptimeMillis();if(now-lastHaptic<75)return;lastHaptic=now;
        // No bypass flags: honor the user's global touch-vibration preference.
        root.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }
    @Override protected void onStart(){super.onStart();if(!adbBound)adbBound=bindService(new Intent(this,TransferService.class),adbBinding,BIND_AUTO_CREATE);}
    @Override protected void onStop(){if(adbBound){unbindService(adbBinding);adbBound=false;}adbService=null;super.onStop();}
    @Override protected void onResume(){super.onResume();resumed=true;handler.removeCallbacks(adbRefresh);handler.post(adbRefresh);maybeOpenIme();}
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(adbRefresh);suspendKeyboard();super.onPause();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)maybeOpenIme();}
    void key(int code){
        if(!KeyboardPolicy.isTextKey(code)||!canTypeNow())return;
        feedback();enqueue((state,epoch)->TvProtocol.key(code,3));
    }
    void sendText(String s){
        if(s.length()>4000){toast("Send up to 4000 characters at a time.");return;}
        if(!canTypeNow()||s.isEmpty())return;
        feedback();enqueue((state,epoch)->state.type(s,epoch));
    }
    void discover(){
        if(!allowUnlocked())return;
        stopDiscovery();devices.clear();resolveQueue.clear();resolving=false;
        LinearLayout wrap=vertical();wrap.setPadding(dp(18),dp(10),dp(18),dp(12));scanStatus=text("Searching for Android TVs…",14,MUTED,false);wrap.addView(scanStatus);gap(wrap,10);
        ListView list=new ListView(this);deviceAdapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(deviceAdapter);wrap.addView(list,new LinearLayout.LayoutParams(-1,dp(240)));
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Find TVs on Wi-Fi").setView(wrap).setNegativeButton("Close",(a,w)->{}).setNeutralButton("Enter IP",(a,w)->hostField.requestFocus()).create();
        discoverDialog=d;d.setOnDismissListener(a->{stopDiscovery();discoverDialog=null;});d.show();styleDialog(d);
        list.setOnItemClickListener((a,v,i,id)->{String label=deviceAdapter.getItem(i);String address=devices.get(label);if(address!=null){hostField.setText(address);d.dismiss();connect(false);}});
        if(nsd==null){scanStatus.setText("Discovery unavailable. Enter the TV's IP.");return;}
        int id=++discoveryGeneration;
        discovery=new NsdManager.DiscoveryListener(){
            @Override public void onDiscoveryStarted(String serviceType){}
            @Override public void onServiceFound(NsdServiceInfo service){
                if(service.getServiceType()!=null&&service.getServiceType().contains("_androidtvremote2._tcp"))handler.post(()->{if(id==discoveryGeneration){resolveQueue.add(service);resolveNext(id);}});
            }
            @Override public void onServiceLost(NsdServiceInfo service){}
            @Override public void onDiscoveryStopped(String serviceType){}
            @Override public void onStartDiscoveryFailed(String serviceType,int error){handler.post(()->{if(id==discoveryGeneration){scanStatus.setText("Discovery failed. Enter an IP manually.");stopDiscovery();}});}
            @Override public void onStopDiscoveryFailed(String serviceType,int error){}
        };
        try{nsd.discoverServices("_androidtvremote2._tcp.",NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(Exception e){scanStatus.setText("Discovery unavailable. Enter IP manually.");stopDiscovery();return;}
        handler.postDelayed(()->{if(id==discoveryGeneration){scanStatus.setText(devices.isEmpty()?"No TVs discovered. Try entering the IP.":"Select a TV to connect.");stopDiscovery();}},9000);
    }
    void resolveNext(int id){
        if(resolving||resolveQueue.isEmpty()||id!=discoveryGeneration)return;
        resolving=true;NsdServiceInfo target=resolveQueue.removeFirst();
        try{nsd.resolveService(target,new NsdManager.ResolveListener(){
            @Override public void onResolveFailed(NsdServiceInfo s,int code){handler.post(()->{if(id==discoveryGeneration){resolving=false;resolveNext(id);}});}
            @Override public void onServiceResolved(NsdServiceInfo s){handler.post(()->{
                if(id!=discoveryGeneration)return;resolving=false;InetAddress address=s.getHost();
                if(address!=null){String ip=address.getHostAddress();String label=s.getServiceName()+"\n"+ip;devices.put(label,ip);deviceAdapter.clear();deviceAdapter.addAll(devices.keySet());scanStatus.setText("Choose your TV");}
                resolveNext(id);
            });}
        });}catch(Exception e){resolving=false;resolveNext(id);}
    }
    void stopDiscovery(){
        ++discoveryGeneration;NsdManager.DiscoveryListener listener=discovery;discovery=null;resolveQueue.clear();resolving=false;
        if(nsd!=null&&listener!=null)try{nsd.stopServiceDiscovery(listener);}catch(Exception ignored){}
    }
    boolean isPhoneLocked(){
        KeyguardManager kg=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        return kg!=null&&kg.isKeyguardLocked();
    }
    boolean allowUnlocked(){
        if(!isPhoneLocked())return true;
        toast("Unlock your phone to use this option.");return false;
    }
    String selectedHost(){
        if((ready||connecting)&&validHost(host))return host;
        return hostField==null?prefs.getString("host",""):hostField.getText().toString().trim();
    }
    String startHost(){String hint=getIntent().getStringExtra("suggested_host");return prefs.getString("host",hint==null?"":hint);}
    String reportedNameKey(String h){return "tv_reported:"+h.toLowerCase(Locale.ROOT);}
    String aliasKey(String h){return "tv_label:"+h.toLowerCase(Locale.ROOT);}
    String displayName(String h){
        String alias=prefs.getString(aliasKey(h),"");
        if(!alias.isEmpty())return alias;
        if(h.equalsIgnoreCase(host)&&!deviceName.isEmpty())return deviceName;
        String reported=prefs.getString(reportedNameKey(h),"");
        return !reported.isEmpty()?reported:h.isEmpty()?"TV Keyboard":h;
    }
    void handleLaunch(Intent intent,boolean initial){
        if(intent==null||prefs==null||isPhoneLocked()||manualMode)return;
        boolean shortcut=false;
        String address=shortcut?intent.getStringExtra("shortcut_host"):startHost();
        if(address==null||!validHost(address)||savedPin(address)==null){
            if(shortcut)toast("This TV needs to be paired again.");
            return;
        }
        if((ready||connecting)&&shortcut&&!address.equalsIgnoreCase(host))toast("Disconnect first to switch TVs.");
        if(!KeyboardPolicy.launchConnection(shortcut,initial,prefs.getBoolean(PREF_RECONNECT,false),true,isPhoneLocked(),ready||connecting))return;
        hostField.setText(address);connect(false);
    }
    void resetKeyboardSession(){
        keyboardWriteEpoch++;handler.removeCallbacks(liveFlush);pendingEnter=false;lastAutoShow=0;
        liveEditor.reset();keyboardDraft="";updateKeyboardView(true);
    }
    void suspendKeyboard(){
        keyboardWriteEpoch++;handler.removeCallbacks(liveFlush);pendingEnter=false;
        liveEditor.suspend();updateKeyboardView(true);
    }
    void acceptIme(ImeField snapshot){
        if(snapshot.revision<=liveEditor.field.revision)return;
        ImeField previous=liveEditor.field;long oldEpoch=previous.epoch;
        boolean oldLive=liveEditor.live(),oldFocus=previous.focused,wasBusy=liveEditor.busy();
        liveEditor.accept(snapshot);
        if(snapshot.epoch!=oldEpoch){keyboardWriteEpoch++;handler.removeCallbacks(liveFlush);pendingEnter=false;keyboardDraft="";}
        boolean modeChanged=oldLive!=liveEditor.live()||snapshot.epoch!=oldEpoch;
        if(!liveEditor.live()){handler.removeCallbacks(liveFlush);pendingEnter=false;}
        boolean externalUpdate=oldLive&&!wasBusy&&snapshot.usable&&(!snapshot.value.equals(previous.value)||snapshot.start!=previous.start||snapshot.end!=previous.end);
        updateKeyboardView(modeChanged||externalUpdate);
        if(!manualMode&&oldFocus&&!snapshot.focused)hideKeyboard();
        maybeOpenIme();
        if(liveEditor.live()){
            if(liveEditor.pending==null&&liveEditor.busy())scheduleLive();
            else if(!liveEditor.busy()&&pendingEnter){pendingEnter=false;key(66);}
        }
    }
    void maybeOpenIme(){
        if(prefs==null||isPhoneLocked()||!canTypeNow()||!resumed||!hasWindowFocus()||liveEditor.field.show<=lastAutoShow
            ||(connectionDialog!=null&&connectionDialog.isShowing())||(pinDialog!=null&&pinDialog.isShowing())||(discoverDialog!=null&&discoverDialog.isShowing()))return;
        lastAutoShow=liveEditor.field.show;
        showPhoneKeyboard();
    }
    void showPhoneKeyboard(){
        EditText input=keyboardInput;if(input==null||!input.isEnabled()||!resumed||isPhoneLocked()||!canTypeNow())return;
        final long epoch=liveEditor.field.epoch;
        input.requestFocus();
        input.postDelayed(()->{
            if(input==keyboardInput&&input.isEnabled()&&canTypeNow()&&liveEditor.field.epoch==epoch&&resumed&&hasWindowFocus()&&!isPhoneLocked()){
                input.requestFocus();
                ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);
                if(Build.VERSION.SDK_INT>=30&&input.getWindowInsetsController()!=null)
                    input.getWindowInsetsController().show(WindowInsets.Type.ime());
            }
        },120);
    }
    void scheduleLive(){
        handler.removeCallbacks(liveFlush);
        if(liveEditor.live()&&resumed&&canTypeNow()&&!isPhoneLocked())handler.postDelayed(liveFlush,65);
    }
    void flushLive(){
        if(!canTypeNow()||!resumed||!liveEditor.live()||isPhoneLocked())return;
        LiveEditor.Edit edit=liveEditor.next();if(edit==null)return;
        updateKeyboardView(false);
        int g=generation;long gate=keyboardWriteEpoch;TlsLink socket=link;TvProtocol.State state=remoteState;
        writer.execute(()->{
            try{
                byte[] packet;
                synchronized(state){
                    if(g!=generation||gate!=keyboardWriteEpoch||!KeyboardPolicy.canSend(ready,(state.features&TvProtocol.IME)!=0,state.ime,edit.epoch))return;
                    packet=state.liveEdit(edit);
                    if(packet!=null){
                        // Serialize with known focus changes and reject stale writes.
                        if(g!=generation||gate!=keyboardWriteEpoch||!ready)return;
                        socket.send(packet);
                    }
                }
                if(packet==null){handler.post(()->{
                    if(g==generation&&gate==keyboardWriteEpoch){acceptIme(state.ime);if(liveEditor.pending==edit){liveEditor.timeout(edit);updateKeyboardView(true);}}
                });return;}
                handler.postDelayed(()->{
                    if(g==generation&&gate==keyboardWriteEpoch&&liveEditor.pending==edit){
                        liveEditor.timeout(edit);pendingEnter=false;updateKeyboardView(true);
                        toast("Live typing paused. Check the TV text, then reopen its field.");
                    }
                },1800);
            }catch(Exception e){handler.post(()->{if(g==generation)disconnect("Connection lost");});}
        });
    }
    void enterLive(){
        if(!canTypeNow())return;
        if(liveEditor.live()&&liveEditor.busy()){pendingEnter=true;handler.removeCallbacks(liveFlush);flushLive();}
        else key(66);
    }
    void updateKeyboardView(boolean force){
        if(keyboardInput==null||keyboardStatus==null)return;
        boolean textAvailable=canTypeNow();
        boolean live=textAvailable&&liveEditor.live();
        String value=textAvailable?(live?liveEditor.desired:keyboardDraft):"";
        if(!textAvailable){
            keyboardDraft="";pendingEnter=false;handler.removeCallbacks(liveFlush);
            if(keyboardInput.hasFocus()){hideKeyboard();root.requestFocus();}
        }
        // Matching echoes must not reset IME composing spans or the phone cursor.
        if(force||!keyboardInput.getText().toString().equals(value)){
            applyingIme=true;
            if(!keyboardInput.getText().toString().equals(value))keyboardInput.setText(value);
            if(force){
                int a=live?Math.min(value.length(),liveEditor.field.start):value.length();
                int b=live?Math.min(value.length(),liveEditor.field.end):value.length();
                keyboardInput.setSelection(Math.min(a,b),Math.max(a,b));
            }
            applyingIme=false;
        }
        boolean ime=(remoteState.features&TvProtocol.IME)!=0;
        keyboardStatus.setText(!ready?"Connect to your TV to start typing":
            !ime?"This TV does not offer remote text input":
            !textAvailable?"Open a text field on your TV":
            live?(liveEditor.busy()?"Syncing text…":"Live typing · Synced with your TV"):
            liveEditor.blocked?"Live typing paused · Reopen the TV text field":"Text field open · Send text manually");
        keyboardStatus.setTextColor(live?ACCENT:MUTED);
        String action=live?"Hide":"Send text";
        if(force||!action.contentEquals(keyboardPrimary.getText())||keyboardPrimary.isEnabled()!=textAvailable){
            keyboardPrimary.setText(action);
            styleButton(keyboardPrimary,textAvailable&&!live);
        }
        keyboardInput.setEnabled(textAvailable);
        keyboardInput.setFocusableInTouchMode(textAvailable);
        keyboardInput.setFocusable(textAvailable);
        keyboardInput.setAlpha(textAvailable?1f:.55f);
        keyboardInput.setHint(textAvailable?"Type here…":ready?(ime?"Waiting for TV text field…":"Keyboard unavailable"):"Connect a compatible TV");
        for(Button b:new Button[]{pasteButton,clearButton,keyboardPrimary,backspaceButton,spaceButton,enterButton})setControlEnabled(b,textAvailable);
    }
    void setControlEnabled(Button button,boolean enabled){
        if(button!=null){button.setEnabled(enabled);button.setAlpha(enabled?1f:.46f);}
    }

    void renderKeyboard(){
        LinearLayout keyboardCard=vertical();autoCard=keyboardCard;keyboardCard.setBackgroundResource(R.drawable.card);keyboardCard.setPadding(dp(16),dp(16),dp(16),dp(16));
        content.addView(keyboardCard,new LinearLayout.LayoutParams(-1,-2));
        keyboardCard.addView(text("Keyboard",22,TEXT,true));gap(keyboardCard,5);
        keyboardStatus=text("",13,MUTED,false);keyboardCard.addView(keyboardStatus);gap(keyboardCard,10);
        EditText input=field("Type here…",true);keyboardInput=input;
        input.setSaveEnabled(false);
        if(Build.VERSION.SDK_INT>=26)input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
        input.setGravity(Gravity.TOP|Gravity.START);input.setMinLines(3);input.setMaxLines(5);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ImeField.MAX_TEXT)});
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence a,int b,int c,int d){}
            public void onTextChanged(CharSequence a,int b,int c,int d){
                if(applyingIme)return;
                if(!canTypeNow()){handler.post(()->updateKeyboardView(true));return;}
                if(liveEditor.live()){
                    liveEditor.change(a.toString());scheduleLive();
                }else keyboardDraft=a.toString();
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        input.setOnEditorActionListener((v,action,event)->{
            if(action==EditorInfo.IME_ACTION_DONE||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_DOWN)){
                if(!canTypeNow())return true;
                if(liveEditor.live())enterLive();else if(!keyboardDraft.isEmpty())sendText(keyboardDraft);return true;
            }return false;
        });
        keyboardCard.addView(input,new LinearLayout.LayoutParams(-1,dp(132)));gap(keyboardCard,10);
        LinearLayout actions=horizontal();pasteButton=button("Paste",false);clearButton=button("Clear",false);keyboardPrimary=button("Send text",true);
        addWeighted(actions,pasteButton,52);addWeighted(actions,clearButton,52);addWeighted(actions,keyboardPrimary,52);keyboardCard.addView(actions);
        pasteButton.setOnClickListener(v->pasteClipboard(input));clearButton.setOnClickListener(v->{if(!canTypeNow())return;feedback();input.setText("");});
        keyboardPrimary.setOnClickListener(v->{
            if(!canTypeNow())return;
            if(liveEditor.live()){feedback();hideKeyboard();return;}
            String value=input.getText().toString();if(value.isEmpty())toast("Enter text to send.");
            else if(!ready)toast("Connect to your TV first.");
            else if((remoteState.features&TvProtocol.IME)==0)toast("This TV does not offer remote keyboard support.");
            else{sendText(value);hideKeyboard();}
        });
        gap(keyboardCard,12);
        LinearLayout edit=horizontal();
        backspaceButton=button("Backspace",false);spaceButton=button("Space",false);enterButton=button("Enter",false);
        addWeighted(edit,backspaceButton,51);addWeighted(edit,spaceButton,51);addWeighted(edit,enterButton,51);keyboardCard.addView(edit);
        backspaceButton.setOnClickListener(v->{
            if(!canTypeNow())return;
            if(!liveEditor.live()){key(67);return;}feedback();
            int a=Math.min(input.getSelectionStart(),input.getSelectionEnd()),b=Math.max(input.getSelectionStart(),input.getSelectionEnd());
            if(a<0)return;
            if(a==b&&a>0)a=input.getText().toString().offsetByCodePoints(a,-1);
            if(a<b)input.getText().delete(a,b);
        });
        spaceButton.setOnClickListener(v->{if(!canTypeNow())return;if(!liveEditor.live()){key(62);return;}feedback();int a=Math.max(0,input.getSelectionStart()),b=Math.max(0,input.getSelectionEnd());input.getText().replace(Math.min(a,b),Math.max(a,b)," ");});
        enterButton.setOnClickListener(v->enterLive());
        updateKeyboardView(true);
    }
    private void renderModeSelector(){
        LinearLayout tabs=horizontal();
        automaticTab=button("Automatic",true);manualTab=button("Manual ADB",false);
        addWeighted(tabs,automaticTab,48);addWeighted(tabs,manualTab,48);content.addView(tabs);gap(content,16);
        automaticTab.setOnClickListener(v->switchMode(false));manualTab.setOnClickListener(v->switchMode(true));
    }
    private void switchMode(boolean manual){
        if(manualMode==manual)return;
        feedback();hideKeyboard();suspendKeyboard();manualMode=manual;
        if(manual&&connecting)disconnect("Disconnected");
        autoCard.setVisibility(manual?View.GONE:View.VISIBLE);manualCard.setVisibility(manual?View.VISIBLE:View.GONE);
        styleButton(automaticTab,!manual);styleButton(manualTab,manual);
        automaticTab.setSelected(!manual);manualTab.setSelected(manual);
        root.requestFocus();
        updateKeyboardView(true);refreshConnection();
    }
    private void goHome(){
        hideKeyboard();
        Intent i=new Intent(this,MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("keyboard_connect_home",true);
        startActivity(i);finish();
    }
    private void renderManual(){
        manualCard=vertical();manualCard.setBackgroundResource(R.drawable.card);
        manualCard.setPadding(dp(16),dp(16),dp(16),dp(16));content.addView(manualCard);
        manualCard.addView(text("Manual keyboard",20,TEXT,true));gap(manualCard,8);
        manualStatus=text("",16,MUTED,false);manualCard.addView(manualStatus);gap(manualCard,8);
        manualCard.addView(text("Select a text field on your TV, then send text. If it doesn't accept typing, use the arrows and OK to select keys on its screen.",16,MUTED,false));
        gap(manualCard,16);
        manualHome=button("Connect via Home",true);manualCard.addView(manualHome,new LinearLayout.LayoutParams(-1,dp(48)));manualHome.setOnClickListener(v->goHome());
        manualInput=field("Type text to send…",true);manualInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        manualInput.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        manualInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});manualInput.setSaveEnabled(false);
        manualInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);manualInput.setGravity(Gravity.TOP|Gravity.START);manualInput.setMinLines(2);
        gap(manualCard,8);manualCard.addView(manualInput,new LinearLayout.LayoutParams(-1,dp(112)));
        manualInput.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEND){sendManualText();return true;}return false;});
        gap(manualCard,8);LinearLayout send=horizontal();manualClear=button("Clear draft",false);manualSend=button("Send text",true);
        addWeighted(send,manualClear,48);addWeighted(send,manualSend,48);manualCard.addView(send);
        manualClear.setOnClickListener(v->manualInput.setText(""));manualSend.setOnClickListener(v->sendManualText());
        gap(manualCard,8);manualResult=text("",12,MUTED,false);manualResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);manualCard.addView(manualResult);
        gap(manualCard,24);manualCard.addView(text("TV navigation",20,TEXT,true));gap(manualCard,8);
        LinearLayout top=horizontal();addWeighted(top,new View(this),48);navKey(top,"↑","Up",19);addWeighted(top,new View(this),48);manualCard.addView(top);gap(manualCard,8);
        LinearLayout mid=horizontal();navKey(mid,"←","Left",21);navKey(mid,"OK","Select",23);navKey(mid,"→","Right",22);manualCard.addView(mid);gap(manualCard,8);
        LinearLayout bottom=horizontal();addWeighted(bottom,new View(this),48);navKey(bottom,"↓","Down",20);addWeighted(bottom,new View(this),48);manualCard.addView(bottom);gap(manualCard,8);
        LinearLayout keys=horizontal();navKey(keys,"Back","Back",4);navKey(keys,"Delete","Backspace",67);navKey(keys,"Enter","Enter",66);manualCard.addView(keys);gap(manualCard,8);
        manualCard.addView(text("Uses ADB debugging. Basic English letters, numbers and symbols only; delivery does not guarantee that the TV accepts the text.",12,MUTED,false));
        manualCard.setVisibility(View.GONE);
    }
    private void navKey(LinearLayout row,String label,String description,int code){
        Button b=button(label,false);b.setContentDescription(description);manualKeys.add(b);addWeighted(row,b,48);
        b.setOnClickListener(v->manualCommand(false,code));
    }
    private void sendManualText(){manualCommand(true,0);}
    private void manualCommand(boolean text,int code){
        TransferService service=adbService;
        if(!manualMode||manualSending||service==null||!service.keyboardConnected()||isPhoneLocked())return;
        if(service.keyboardBusy()){toast("Wait for the current TV operation.");return;}
        String value=manualInput.getText().toString();
        try{
            manualSending=true;manualResult.setText("Sending…");feedback();
            TransferService.KeyboardResult result=error->{
                if(isDestroyed()||isFinishing())return;
                manualSending=false;
                if(error==null){
                    if(text&&value.contentEquals(manualInput.getText()))manualInput.setText("");
                    manualResult.setText(text?"Sent. Check the TV to confirm the text.":"Command sent.");
                }else manualResult.setText(error);
                updateManual();
            };
            if(text){service.keyboardText(value,result);hideKeyboard();}else service.keyboardKey(code,result);
        }catch(IllegalArgumentException e){manualSending=false;manualResult.setText(e.getMessage());}
        updateManual();
    }
    private void updateManual(){
        if(manualCard==null||!manualMode)return;
        TransferService service=adbService;
        boolean connected=service!=null&&service.keyboardConnected(),busy=service!=null&&service.keyboardBusy();
        boolean enabled=connected&&!busy&&!manualSending&&!isPhoneLocked();
        nameLabel.setText(connected?service.keyboardTvName():"Connect TV");
        statusLabel.setText(connected?"ADB connected":"ADB connection needed");
        statusLabel.setTextColor(connected?ACCENT:MUTED);
        manualStatus.setText(!connected?"Connect the TV using ADB from Home.":busy||manualSending?"Sending or waiting for TV…":"Connected · Ready for manual input");
        manualHome.setVisibility(connected?View.GONE:View.VISIBLE);
        manualInput.setEnabled(enabled);manualInput.setAlpha(enabled?1f:.55f);
        setControlEnabled(manualSend,enabled);setControlEnabled(manualClear,enabled);
        for(Button b:manualKeys)setControlEnabled(b,enabled);
    }
    void pasteClipboard(EditText input){
        if(!canTypeNow())return;
        ClipboardManager clipboard=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        try{
            ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
            if(clip==null||clip.getItemCount()==0){toast("Clipboard is empty.");return;}
            CharSequence copied=clip.getItemAt(0).getText();
            if(copied==null||copied.length()==0){toast("No copied text on the clipboard.");return;}
            int length=input.length(),a=input.getSelectionStart(),b=input.getSelectionEnd();
            if(a<0||b<0){a=b=length;}
            int start=Math.max(0,Math.min(a,b)),end=Math.min(length,Math.max(a,b));
            if(length-(end-start)+copied.length()>4000){toast("Paste up to 4000 characters at a time.");return;}
            input.getText().replace(start,end,copied.toString());
            input.setSelection(start+copied.length());
            feedback();toast("Text pasted");
        }catch(Exception e){toast("Unable to access clipboard text.");}
    }
    void styleDialog(AlertDialog dialog){
        Window w=dialog.getWindow();if(w==null)return;applyHapticPreference(w.getDecorView());
        w.setDimAmount(.55f);
        for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){
            Button b=dialog.getButton(which);if(b!=null){b.setTextColor(which==AlertDialog.BUTTON_POSITIVE?ACCENT:TEXT);b.setAllCaps(false);}
        }
    }
    void styleButton(Button b,boolean active){
        b.setBackgroundResource(active?R.drawable.primary:R.drawable.secondary);
        b.setBackgroundTintList(null);b.setTextColor(getColorStateList(active?R.color.button_primary_text:R.color.button_secondary_text));
    }
    Button button(String name,boolean active){
        Button b=new Button(this);b.setText(name);b.setTextSize(16);b.setAllCaps(false);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(6),0,dp(6),dp(2));
        b.setStateListAnimator(null);styleButton(b,active);return b;
    }
    void addWeighted(LinearLayout row,View b,int height){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(height),1);if(row.getChildCount()>0)p.leftMargin=dp(8);row.addView(b,p);}
    EditText field(String hint,boolean large){EditText e=new EditText(this);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setHint(hint);e.setTextSize(16);e.setPadding(dp(16),dp(16),dp(16),dp(16));e.setBackgroundResource(R.drawable.field);e.setBackgroundTintList(null);return e;}
    TextView text(String value,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(value);v.setTextSize(com.aditya.sendapptotv.VisualTokens.textSize(size));v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    void gap(LinearLayout parent,int amount){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(amount)));}
    int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    void toast(String value){Toast.makeText(this,value,Toast.LENGTH_SHORT).show();}
    void hideKeyboard(){View view=getCurrentFocus();if(view!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(view.getWindowToken(),0);}
    @Override protected void onDestroy(){stopDiscovery();if(connectionDialog!=null)connectionDialog.dismiss();if(discoverDialog!=null)discoverDialog.dismiss();disconnect("Disconnected");worker.shutdownNow();writer.shutdownNow();handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
