package com.aditya.sendapptotv;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
public final class MainActivity extends ThemedActivity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private TransferService service;
    private boolean bound;
    private LinearLayout root,content,nearby;
    private TextView connection,scanStatus,logs;
    private TerminalPanel terminal;
    private TvDiscovery discovery;
    private int page=0;
    private static final int PICK_ADB=20,PICK_INSTALL=21,PICK_WIFI=22,STORAGE=23,EXPORT_LOG=24;
    private final Map<String,String> names=new LinkedHashMap<>();
    private final Map<String,Endpoint> devices=new LinkedHashMap<>();
    private String priorState="";
    private final ServiceConnection binding=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){service=((TransferService.LocalBinder)b).get();refresh();}
        public void onServiceDisconnected(ComponentName n){service=null;refresh();}
    };
    private final Runnable update=new Runnable(){public void run(){refresh();ui.postDelayed(this,350);}};
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);page=state==null?0:state.getInt("page");makePage(page);
        if(!getPreferences(0).getBoolean("asked_storage",false)){
            getPreferences(0).edit().putBoolean("asked_storage",true).apply();
            if(!SharedStorage.hasAccess(this))new AlertDialog.Builder(this).setTitle("File access").setMessage("Allow storage access to browse and send files using the built-in file manager. You can also grant this later.").setPositiveButton("Allow",(d,w)->SharedStorage.requestAccess(this,STORAGE)).setNegativeButton("Later",null).show();
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!getPreferences(0).getBoolean("asked_notifications",false)){
            getPreferences(0).edit().putBoolean("asked_notifications",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},48);
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("page",page);super.onSaveInstanceState(state);}
    @Override protected void onStart(){super.onStart();if(!bound)bound=bindService(new Intent(this,TransferService.class),binding,BIND_AUTO_CREATE);ui.post(update);if(page==0&&devices.isEmpty())scan();}
    @Override protected void onStop(){ui.removeCallbacks(update);if(discovery!=null){discovery.stop();discovery=null;}super.onStop();}
    @Override protected void onDestroy(){if(bound){unbindService(binding);bound=false;}super.onDestroy();}
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String label,int size,int color){TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(ThemePrefs.color(this,color));return t;}
    private void add(LinearLayout parent,View child,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);parent.addView(child,p);}
    private Button action(String label,Runnable call){Button v=new Button(this);v.setText(label);v.setAllCaps(false);v.setTextColor(ThemePrefs.color(this,R.color.accent));v.setBackgroundResource(R.drawable.bg_soft);v.setMinHeight(dp(48));v.setOnClickListener(x->guard(call));return v;}
    private void guard(Runnable run){try{run.run();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}
    private LinearLayout card(LinearLayout parent){LinearLayout c=column();c.setPadding(dp(16),dp(16),dp(16),dp(16));c.setBackgroundResource(R.drawable.card);add(parent,c,12);return c;}
    private void makePage(int p){
        page=p;priorState="";terminal=null;logs=null;nearby=null;connection=null;scanStatus=null;
        root=column();root.setBackgroundResource(R.drawable.glass_canvas);
        root.setOnApplyWindowInsetsListener((v,inset)->{v.setPadding(0,inset.getSystemWindowInsetTop(),0,inset.getSystemWindowInsetBottom());return inset;});
        setContentView(root);content=column();root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        if(p==0)home();else if(p==1){getLayoutInflater().inflate(R.layout.terminal,content,true);terminal=new TerminalPanel(this,cmd->needService().execute(cmd),()->needService().openShell(),()->needService().cancel());}
        else logPage();
        LinearLayout nav=row();nav.setBackgroundResource(R.drawable.nav_bar);nav.setPadding(dp(8),dp(6),dp(8),dp(6));
        String[] labels={"Home","Terminal","Logs"};for(int i=0;i<3;i++){final int tab=i;Button b=action(labels[i],()->makePage(tab));if(i==p)b.setTypeface(null,Typeface.BOLD);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(3),0,dp(3),0);nav.addView(b,lp);}root.addView(nav);refresh();
    }
    private TransferService needService(){if(service==null)throw new IllegalArgumentException("Connection service is starting.");return service;}
    private void home(){
        ScrollView scroll=new ScrollView(this);content.addView(scroll,new LinearLayout.LayoutParams(-1,-1));LinearLayout body=column();body.setPadding(dp(18),dp(12),dp(18),dp(24));scroll.addView(body);
        LinearLayout heading=row();TextView title=text("Send App to TV",24,R.color.ink);title.setTypeface(null,Typeface.BOLD);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));Button help=action("?",()->ConnectionHelp.show(this));heading.addView(help,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(heading);
        LinearLayout panel=card(body);connection=text("Find your TV",20,R.color.ink);connection.setTypeface(null,Typeface.BOLD);panel.addView(connection);
        add(panel,action("Disconnect / cancel",()->needService().disconnect()),8);
        scanStatus=text("Connect both devices to the same Wi-Fi.",14,R.color.muted);add(panel,scanStatus,10);
        add(panel,action("Scan nearby TVs",this::scan),10);nearby=column();add(panel,nearby,4);renderDevices();
        add(panel,action("Manual connection",this::manual),8);
        add(body,text("Transfer",18,R.color.ink),20);LinearLayout transfer=card(body);
        add(transfer,action("Install apps • ADB",()->pick(PICK_INSTALL)),0);
        add(transfer,action("Send files • ADB",()->pick(PICK_ADB)),8);
        add(transfer,action("Send files • Wi-Fi",()->pick(PICK_WIFI)),8);
        add(transfer,action("Receive files • Wi-Fi",()->new ReceivePanel(this)),8);
        add(body,action("Appearance",()->startActivity(new Intent(this,AppearanceActivity.class))),18);
    }
    private void logPage(){
        content.setPadding(dp(18),dp(12),dp(18),dp(12));content.addView(text("Logs",24,R.color.ink));
        LinearLayout tools=row();for(String s:new String[]{"Copy","Clear output","Export"}){Button b=action(s,()->{
            if(s.equals("Clear output"))TransferService.LOG.clear();
            else if(s.equals("Copy"))((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Transfer log",TransferService.LOG.text()));
            else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"send-app-to-tv-log.txt"),EXPORT_LOG);
        });tools.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));}add(content,tools,10);
        ScrollView sc=new ScrollView(this);logs=text("",13,R.color.ink);logs.setTypeface(Typeface.MONOSPACE);logs.setTextIsSelectable(true);logs.setPadding(dp(10),dp(10),dp(10),dp(10));sc.setBackgroundResource(R.drawable.console_surface);sc.addView(logs);content.addView(sc,new LinearLayout.LayoutParams(-1,0,1));}
    private void scan(){
        if(discovery!=null)discovery.stop();devices.clear();names.clear();renderDevices();if(scanStatus!=null)scanStatus.setText("Scanning local Wi-Fi…");
        discovery=new TvDiscovery(this,new TvDiscovery.Listener(){
            public void found(Endpoint e,String n,String identity){devices.put(e.toString(),e);names.put(e.toString(),n);renderDevices();}
            public void finished(String status){if(scanStatus!=null)scanStatus.setText(status);}
        });discovery.start();
    }
    private void renderDevices(){if(nearby==null)return;nearby.removeAllViews();for(Map.Entry<String,Endpoint> item:devices.entrySet()){
        String name=names.get(item.getKey());add(nearby,action(name+"\n"+item.getKey(),()->connect(item.getValue(),name)),6);}}
    private void connect(Endpoint e,String name){TransferService t=needService();startForegroundService(new Intent(this,TransferService.class));t.connect(e,name);}
    private void manual(){
        LinearLayout body=column();body.setPadding(dp(20),dp(8),dp(20),dp(8));EditText ip=new EditText(this),port=new EditText(this);ip.setHint("TV IP address");port.setHint("ADB port");port.setText("5555");port.setInputType(2);body.addView(ip);body.addView(port);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Manual connection").setView(body).setNegativeButton("Cancel",null).setPositiveButton("Connect",null).create();dialog.show();dialog.getButton(-1).setOnClickListener(v->guard(()->{Endpoint e=new Endpoint(ip.getText().toString(),port.getText().toString());connect(e,"Android TV");dialog.dismiss();}));
    }
    private void pick(int request){if(request!=PICK_WIFI&&!needService().connected())throw new IllegalArgumentException("Connect to a TV first.");startActivityForResult(new Intent(this,FileBrowserActivity.class).putExtra(FileBrowserActivity.PACKAGES_ONLY,request==PICK_INSTALL),request);}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null)return;
        if(req==TerminalPanel.EXPORT&&terminal!=null){terminal.export(data.getData());return;}
        if(req==EXPORT_LOG){try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(AdbLink.bytes(TransferService.LOG.text()));}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}return;}
        if(req!=PICK_ADB&&req!=PICK_INSTALL&&req!=PICK_WIFI)return;
        List<Uri> uris=new ArrayList<>();ClipData clip=data.getClipData();if(clip!=null)for(int i=0;i<clip.getItemCount();i++)uris.add(clip.getItemAt(i).getUri());else if(data.getData()!=null)uris.add(data.getData());
        String[] apps=data.getStringArrayExtra(TransferService.APPS);
        if(req==PICK_WIFI){Intent i=new Intent(this,WifiSendActivity.class);if(clip!=null)i.setClipData(clip);else if(!uris.isEmpty())i.setClipData(ClipData.newRawUri("File",uris.get(0)));startActivity(i);return;}
        int count=uris.size()+(apps==null?0:apps.length);
        if(count>0)new AlertDialog.Builder(this).setTitle(req==PICK_INSTALL?"Install selected apps?":"Send selected files?").setMessage(count+" item(s) → "+(service==null?"TV":service.model)).setNegativeButton("Cancel",null).setPositiveButton("Proceed",(d,w)->guard(()->needService().send(uris,req==PICK_INSTALL,apps))).show();
    }
    private void refresh(){
        if(terminal!=null)terminal.render(service);
        if(logs!=null){String text=TransferService.LOG.text();if(!logs.getText().toString().equals(text))logs.setText(text);}
        if(connection!=null){String state=service==null?"Find your TV":service.connected()?service.model+"\n"+service.address+"\n"+service.stage:service.stage.isEmpty()?"Find your TV":service.stage;if(!state.equals(priorState)){priorState=state;connection.setText(state);}}
    }
}
