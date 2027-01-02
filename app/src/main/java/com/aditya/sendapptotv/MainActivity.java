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
    private LinearLayout root,content,nearby,discoveryArea,manualFields,nav;
    private FrameLayout pages;
    private final View[] panels=new View[5];
    private final ImageView[] tabIcons=new ImageView[3];
    private final TextView[] tabLabels=new TextView[3];
    private TextView subtitle,operation;
    private LinearLayout transferStatus;
    private TextView transferTitle,transferName,transferPhase,transferBytes;
    private ProgressBar transferBar;
    private Button dismissTransfer;
    private String lastTransferState="";
    private LinearLayout emptyLogs;
    private ImageView hero;
    private Button disconnect,scanButton,manualButton,recent,scanHelp;
    private EditText manualIp,manualPort;
    private ProgressBar scanProgress;
    private View installRow,adbRow,phoneFolderRow,tvFolderRow,browserFolderRow;
    private TextView notificationHint;
    private String scanMessage="Looking for ADB-enabled TVs on Wi-Fi…";
    private boolean scanning,showManual;
    private String lastLog="";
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
        super.onCreate(state);page=getIntent().getBooleanExtra("keyboard_connect_home",false)?0:state==null?0:state.getInt("page");createPages();makePage(page);
        if(!getPreferences(0).getBoolean("asked_storage",false)){
            getPreferences(0).edit().putBoolean("asked_storage",true).apply();
            if(!SharedStorage.hasAccess(this))new AlertDialog.Builder(this).setTitle("File access").setMessage("Allow storage access to browse and send files using the built-in file manager. You can also grant this later.").setPositiveButton("Allow",(d,w)->SharedStorage.requestAccess(this,STORAGE)).setNegativeButton("Later",null).show();
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!getPreferences(0).getBoolean("asked_notifications",false)){
            getPreferences(0).edit().putBoolean("asked_notifications",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},48);
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("page",page);super.onSaveInstanceState(state);}
    @Override protected void onResume(){super.onResume();refreshStorageLabels();}
    @Override protected void onStart(){super.onStart();if(!bound)bound=bindService(new Intent(this,TransferService.class),binding,BIND_AUTO_CREATE);ui.post(update);if(page==0&&devices.isEmpty()&&(service==null||!service.connected()))scan();}
    @Override protected void onStop(){ui.removeCallbacks(update);if(discovery!=null){discovery.stop();discovery=null;}if(scanning){scanning=false;scanMessage="Scan paused. Tap Scan again.";}updateScan();super.onStop();}
    @Override protected void onDestroy(){if(bound){unbindService(binding);bound=false;}super.onDestroy();}
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String label,int size,int color){TextView t=new TextView(this);t.setText(label);t.setTextSize(VisualTokens.textSize(size));t.setTextColor(ThemePrefs.color(this,color));return t;}
    private TextView title(String label,int size){TextView t=text(label,size,R.color.ink);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    private void add(LinearLayout parent,View child,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);parent.addView(child,p);}
    private Button action(String label,Runnable call,boolean flat){Button v=new Button(this);v.setText(label);v.setAllCaps(false);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));v.setTextSize(16);v.setLetterSpacing(0);v.setTextColor(getColorStateList(R.color.button_secondary_text));v.setBackgroundResource(flat?R.drawable.text_action:R.drawable.secondary);v.setBackgroundTintList(null);v.setStateListAnimator(null);v.setMinimumWidth(0);v.setMinWidth(0);v.setMinimumHeight(dp(48));v.setPadding(dp(16),dp(8),dp(16),dp(8));v.setOnClickListener(x->guard(call));return v;}
    private ImageView icon(int drawable,int color){ImageView v=new ImageView(this);v.setImageResource(drawable);v.setColorFilter(ThemePrefs.color(this,color));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    private ImageButton iconAction(int drawable,String label,int color,Runnable action){ImageButton b=new ImageButton(this);b.setImageResource(drawable);b.setColorFilter(ThemePrefs.color(this,color));b.setBackgroundResource(R.drawable.text_action);b.setContentDescription(label);b.setTooltipText(label);b.setOnClickListener(v->guard(action));return b;}
    private void guard(Runnable run){try{run.run();}catch(Exception e){TransferService.LOG.add("Error: "+e.toString());Toast.makeText(this,e instanceof IllegalArgumentException?e.getMessage():FriendlyErrors.describe(e,FriendlyErrors.Area.GENERAL),Toast.LENGTH_LONG).show();}}
    private LinearLayout card(LinearLayout parent,int padding){LinearLayout c=column();c.setPadding(dp(padding),dp(padding),dp(padding),dp(padding));c.setBackgroundResource(R.drawable.card);add(parent,c,0);return c;}
    private void createPages(){
        root=column();root.setBackgroundResource(R.drawable.glass_canvas);root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v,inset)->{v.setPadding(inset.getSystemWindowInsetLeft(),inset.getSystemWindowInsetTop(),inset.getSystemWindowInsetRight(),0);return inset;});
        setContentView(root);pages=new FrameLayout(this);root.addView(pages,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<panels.length;i++){
            content=column();panels[i]=content;pages.addView(content,new FrameLayout.LayoutParams(-1,-1));
            if(i==0)home();else if(i==1){View terminalView=getLayoutInflater().inflate(R.layout.terminal,content,false);terminalView.setVisibility(View.VISIBLE);content.addView(terminalView,new LinearLayout.LayoutParams(-1,-1));terminal=new TerminalPanel(this,cmd->needService().execute(cmd),()->needService().openShell(),()->needService().cancel());}
            else if(i==2)logPage();else if(i==3)settingsPage();else developerPage();
        }
        nav=row();nav.setBackgroundResource(R.drawable.nav_bar);nav.setPadding(dp(8),dp(4),dp(8),dp(4));
        String[] labels={"Home","Keyboard","Terminal"};int[] icons={R.drawable.ic_home,R.drawable.ic_remote,R.drawable.ic_terminal};
        for(int i=0;i<labels.length;i++){final int tab=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setMinimumHeight(dp(64));item.setBackgroundResource(R.drawable.text_action);item.setClickable(true);item.setFocusable(true);item.setContentDescription(labels[i]);item.setOnClickListener(v->{if(tab==1)openRemote();else makePage(tab==0?0:1);});
            ImageView image=icon(icons[i],R.color.muted);image.setPadding(dp(4),dp(4),dp(4),dp(4));tabIcons[i]=image;item.addView(image,new LinearLayout.LayoutParams(dp(56),dp(30)));
            TextView label=text(labels[i],12,R.color.muted);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));tabLabels[i]=label;LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.topMargin=dp(3);item.addView(label,lp);
            nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(nav);
        View bottom=new View(this);bottom.setBackgroundColor(ThemePrefs.color(this,R.color.nav_surface));root.addView(bottom,new LinearLayout.LayoutParams(-1,0));
        root.setOnApplyWindowInsetsListener((v,inset)->{v.setPadding(inset.getSystemWindowInsetLeft(),inset.getSystemWindowInsetTop(),inset.getSystemWindowInsetRight(),0);bottom.getLayoutParams().height=inset.getSystemWindowInsetBottom();bottom.requestLayout();return inset;});
        root.requestApplyInsets();
    }
    private void makePage(int p){
        if(p<0||p>=panels.length)p=0;
        boolean returningHome=page!=0&&p==0;
        page=p;for(int i=0;i<panels.length;i++)panels[i].setVisibility(i==p?View.VISIBLE:View.GONE);
        nav.setVisibility(p<2?View.VISIBLE:View.GONE);
        for(int i=0;i<tabIcons.length;i++){boolean selected=(p==0&&i==0)||(p==1&&i==2);tabIcons[i].setBackgroundResource(selected?R.drawable.tab_indicator:0);tabIcons[i].setColorFilter(ThemePrefs.color(this,selected?R.color.accent:R.color.muted));tabLabels[i].setTextColor(ThemePrefs.color(this,selected?R.color.accent:R.color.muted));((View)tabIcons[i].getParent()).setSelected(selected);}
        refresh();
        if(returningHome&&devices.isEmpty()&&!scanning&&(scanMessage.startsWith("Scan paused")||scanMessage.startsWith("Looking for"))&&(service==null||!service.connected()))scan();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(intent.getBooleanExtra("keyboard_connect_home",false))makePage(0);}
    @Override public void onBackPressed(){
        if(page==2||page==4)makePage(3);
        else if(page==3||page==1)makePage(0);
        else super.onBackPressed();
    }
    private void openRemote(){
        Intent intent=new Intent(this,com.aditya.sendapptotv.remote.RemoteActivity.class);
        String last=getPreferences(0).getString("last_ip","");
        if(!last.isEmpty())intent.putExtra("suggested_host",last);
        startActivity(intent);
    }
    private TransferService needService(){if(service==null)throw new IllegalArgumentException("Connection service is starting.");return service;}
    private void home(){
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);content.addView(scroll,new LinearLayout.LayoutParams(-1,-1));LinearLayout body=column();body.setPadding(dp(16),0,dp(16),dp(16));scroll.addView(body);
        LinearLayout heading=row();heading.setMinimumHeight(dp(56));TextView appName=title("Send App to TV",24);heading.addView(appName,new LinearLayout.LayoutParams(0,-2,1));
        heading.addView(iconAction(R.drawable.ic_settings,"Settings",R.color.accent,()->makePage(3)),new LinearLayout.LayoutParams(dp(48),dp(48)));
        body.addView(heading);
        LinearLayout panel=card(body,16);LinearLayout heroRow=row();hero=icon(R.drawable.ic_radar,R.color.accent);hero.setBackgroundResource(R.drawable.bg_soft);hero.setPadding(dp(8),dp(8),dp(8),dp(8));heroRow.addView(hero,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout info=column();LinearLayout.LayoutParams inf=new LinearLayout.LayoutParams(0,-2,1);inf.leftMargin=dp(16);heroRow.addView(info,inf);connection=title("Find your TV",20);info.addView(connection);subtitle=text("Connect both devices to the same Wi-Fi.",14,R.color.muted);add(info,subtitle,8);panel.addView(heroRow);
        discoveryArea=column();add(panel,discoveryArea,16);LinearLayout scanRow=row();TextView nearbyTitle=title("Nearby devices",16);scanRow.addView(nearbyTitle,new LinearLayout.LayoutParams(0,-2,1));scanButton=action("Scan again",this::scan,true);scanRow.addView(scanButton,new LinearLayout.LayoutParams(-2,-2));discoveryArea.addView(scanRow);
        scanStatus=text(scanMessage,14,R.color.muted);discoveryArea.addView(scanStatus);scanProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);scanProgress.setIndeterminate(true);scanProgress.setVisibility(View.GONE);LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(-1,dp(8));progressParams.topMargin=dp(8);discoveryArea.addView(scanProgress,progressParams);
        nearby=column();discoveryArea.addView(nearby);
        scanHelp=action("Open Settings → Help",()->{makePage(3);ConnectionHelp.show(this);},true);scanHelp.setVisibility(View.GONE);add(discoveryArea,scanHelp,4);
        recent=action("",()->{String ip=getPreferences(0).getString("last_ip","");String port=getPreferences(0).getString("last_port","5555");connect(new Endpoint(ip,port),getPreferences(0).getString("last_name","Android TV"));},false);recent.setVisibility(View.GONE);add(discoveryArea,recent,6);
        manualButton=action("Manual connection",()->{showManual=!showManual;manualFields.setVisibility(showManual?View.VISIBLE:View.GONE);manualButton.setText(showManual?"Hide manual connection":"Manual connection");},true);add(discoveryArea,manualButton,4);
        manualFields=column();add(discoveryArea,manualFields,8);manualFields.setVisibility(View.GONE);
        LinearLayout form=row();LinearLayout ipBox=column(),portBox=column();form.addView(ipBox,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams portParams=new LinearLayout.LayoutParams(dp(91),-2);portParams.leftMargin=dp(12);form.addView(portBox,portParams);
        ipBox.addView(text("IP address",13,R.color.ink));portBox.addView(text("Port",13,R.color.ink));manualIp=new EditText(this);manualIp.setSingleLine();manualIp.setInputType(android.text.InputType.TYPE_CLASS_PHONE);manualIp.setHint("192.168.1.10");manualIp.setText(getPreferences(0).getString("last_ip",""));manualPort=new EditText(this);manualPort.setInputType(2);manualPort.setSingleLine();manualPort.setText(getPreferences(0).getString("last_port","5555"));for(EditText field:new EditText[]{manualIp,manualPort}){field.setBackgroundResource(R.drawable.field);field.setPadding(dp(12),0,dp(12),0);field.setMinHeight(dp(50));field.setTextSize(16);}add(ipBox,manualIp,5);add(portBox,manualPort,5);manualFields.addView(form);
        Button manualConnect=action("Connect",()->connect(new Endpoint(manualIp.getText().toString(),manualPort.getText().toString()),"Android TV"),false);manualConnect.setBackgroundResource(R.drawable.primary);manualConnect.setTextColor(getColorStateList(R.color.button_primary_text));add(manualFields,manualConnect,12);
        operation=text("",14,R.color.muted);operation.setGravity(Gravity.CENTER);operation.setVisibility(View.GONE);add(panel,operation,8);createTransferStatus(panel);disconnect=action("Disconnect",()->{TransferService t=needService();if(t.busy())t.cancel();else t.disconnect();},false);disconnect.setVisibility(View.GONE);add(panel,disconnect,16);
        TextView section=title("Transfer",20);section.setTextColor(ThemePrefs.color(this,R.color.muted));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(24);sp.bottomMargin=dp(8);body.addView(section,sp);
        LinearLayout transfer=card(body,0);installRow=transferRow(transfer,R.drawable.ic_package,"Install apps","Phone apps · APK, APKM, XAPK",()->pick(PICK_INSTALL));divider(transfer);adbRow=transferRow(transfer,R.drawable.ic_folder,"Send via ADB",StoragePrefs.tv(this)+" · ADB connection",()->pick(PICK_ADB));divider(transfer);transferRow(transfer,R.drawable.ic_wifi_send,"Send via Wi-Fi","To a file receiver · no ADB",()->pick(PICK_WIFI));divider(transfer);transferRow(transfer,R.drawable.ic_receive,"Receive files","From TV via Wi-Fi · no ADB",()->new ReceivePanel(this));
    }
    private void createTransferStatus(LinearLayout panel){
        transferStatus=column();transferStatus.setVisibility(View.GONE);add(panel,transferStatus,14);
        transferTitle=title("",16);transferTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);transferStatus.addView(transferTitle);
        transferName=text("",13,R.color.ink);transferName.setMaxLines(2);transferName.setEllipsize(android.text.TextUtils.TruncateAt.END);add(transferStatus,transferName,6);
        transferPhase=text("",13,R.color.muted);add(transferStatus,transferPhase,8);
        transferBar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        transferBar.setMax(100);transferBar.setIndeterminate(true);
        android.content.res.ColorStateList accent=android.content.res.ColorStateList.valueOf(ThemePrefs.color(this,R.color.accent));
        transferBar.setProgressTintList(accent);transferBar.setIndeterminateTintList(accent);
        LinearLayout.LayoutParams progress=new LinearLayout.LayoutParams(-1,dp(10));progress.topMargin=dp(9);transferStatus.addView(transferBar,progress);
        transferBytes=text("",12,R.color.muted);transferBytes.setGravity(Gravity.END);add(transferStatus,transferBytes,4);
        dismissTransfer=action("Dismiss message",()->{needService().clearTransferResult();refresh();},true);add(transferStatus,dismissTransfer,5);
    }
    private void renderTransfer(TransferProgress.Snapshot t,boolean cancelling){
        if(t==null){transferStatus.setVisibility(View.GONE);lastTransferState="";return;}
        transferStatus.setVisibility(View.VISIBLE);
        String state=t.result+"|"+t.item+"|"+t.completed+"|"+t.name+"|"+t.phase+"|"+t.bytes+"|"+t.total+"|"+cancelling;
        if(state.equals(lastTransferState))return;
        lastTransferState=state;
        boolean active=t.active();
        transferTitle.setText(active?(t.install?"Installing":"Sending")+" "+Math.max(1,t.item)+"/"+t.count:t.resultTitle());
        transferTitle.setTextColor(ThemePrefs.color(this,active?R.color.ink:t.result==TransferProgress.Result.SUCCESS?R.color.teal:t.result==TransferProgress.Result.CANCELLED?R.color.muted:R.color.danger));
        transferName.setVisibility(t.name.isEmpty()?View.GONE:View.VISIBLE);transferName.setText(t.name);
        String details=cancelling&&active?"Cancelling…":t.phase;
        if(!active&&t.result!=TransferProgress.Result.SUCCESS)details=t.completed+"/"+t.count+" item(s) confirmed. "+details+(t.install?" Check the TV if installation was interrupted.":"");
        transferPhase.setText(details);
        transferBar.setVisibility(active||t.result==TransferProgress.Result.SUCCESS?View.VISIBLE:View.GONE);
        boolean measurable=t.measurable()&&!cancelling;
        boolean indeterminate=active&&!measurable;
        if(transferBar.isIndeterminate()!=indeterminate)transferBar.setIndeterminate(indeterminate);
        if(!indeterminate)transferBar.setProgress(t.result==TransferProgress.Result.SUCCESS?100:t.percent());
        transferBytes.setVisibility(measurable?View.VISIBLE:View.GONE);
        transferBytes.setText(measurable?android.text.format.Formatter.formatShortFileSize(this,t.bytes)+" / "+android.text.format.Formatter.formatShortFileSize(this,t.total)+"  ·  "+t.percent()+"%":"");
        dismissTransfer.setVisibility(active?View.GONE:View.VISIBLE);
    }
    private View transferRow(LinearLayout parent,int drawable,String heading,String body,Runnable callback){
        LinearLayout r=row();r.setMinimumHeight(dp(72));r.setPadding(dp(16),dp(16),dp(16),dp(16));r.setBackgroundResource(R.drawable.text_action);r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->guard(callback));
        r.addView(icon(drawable,R.color.accent),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout labels=column();LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.leftMargin=dp(16);r.addView(labels,params);labels.addView(title(heading,16));TextView summary=text(body,13,R.color.muted);r.setTag(summary);add(labels,summary,4);r.addView(icon(R.drawable.ic_chevron_right,R.color.hint),new LinearLayout.LayoutParams(dp(20),dp(20)));parent.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;
    }
    private void divider(LinearLayout container){View v=new View(this);v.setBackgroundColor(ThemePrefs.color(this,R.color.divider));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.leftMargin=dp(56);lp.rightMargin=dp(16);container.addView(v,lp);}
    private String appVersion(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException e){return "Unknown";}
    }
    private void settingsPage(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        content.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout body=column();body.setPadding(dp(16),0,dp(16),dp(20));scroll.addView(body);
        LinearLayout heading=row();heading.setMinimumHeight(dp(56));
        heading.addView(iconAction(R.drawable.ic_back,"Back to Home",R.color.ink,()->makePage(0)),new LinearLayout.LayoutParams(dp(48),dp(48)));
        heading.addView(title("Settings",22),new LinearLayout.LayoutParams(0,-2,1));body.addView(heading);
        LinearLayout appearance=card(body,0);
        transferRow(appearance,R.drawable.ic_appearance,"Appearance","Theme, colors and app icon",()->startActivity(new Intent(this,AppearanceActivity.class)));
        sectionHeading(body,"Connection");
        LinearLayout connectionHelp=card(body,0);
        transferRow(connectionHelp,R.drawable.ic_help,"Help","ADB setup, troubleshooting and TV Keyboard",()->ConnectionHelp.show(this));
        sectionHeading(body,"Storage & transfers");
        LinearLayout storage=card(body,0);
        phoneFolderRow=transferRow(storage,R.drawable.ic_receive,"Phone receive folder",StoragePrefs.label(this,StoragePrefs.RECEIVE),()->StorageFolderPicker.choose(this,StoragePrefs.RECEIVE,this::refreshStorageLabels));phoneFolderRow.setOnLongClickListener(v->{StorageFolderPicker.confirmReset(this,StoragePrefs.RECEIVE,this::refreshStorageLabels);return true;});divider(storage);
        tvFolderRow=transferRow(storage,R.drawable.ic_folder,"TV transfer folder (ADB)",StoragePrefs.tv(this),this::editTvFolder);divider(storage);
        browserFolderRow=transferRow(storage,R.drawable.ic_browse_folder,"File manager start folder",StoragePrefs.label(this,StoragePrefs.BROWSER),()->StorageFolderPicker.choose(this,StoragePrefs.BROWSER,this::refreshStorageLabels));browserFolderRow.setOnLongClickListener(v->{StorageFolderPicker.confirmReset(this,StoragePrefs.BROWSER,this::refreshStorageLabels);return true;});divider(storage);
        LinearLayout notificationBox=column();notificationBox.setPadding(dp(16),dp(12),dp(16),dp(12));storage.addView(notificationBox);
        Switch notifications=new Switch(this);notifications.setText("Transfer notifications");notifications.setTextSize(16);notifications.setTextColor(ThemePrefs.color(this,R.color.ink));notifications.setMinHeight(dp(48));
        notifications.setChecked(StoragePrefs.notifyResults(this));notificationBox.addView(notifications,new LinearLayout.LayoutParams(-1,-2));
        notificationHint=text("",13,R.color.muted);notificationHint.setPadding(0,0,0,dp(4));notificationBox.addView(notificationHint);
        notificationHint.setOnClickListener(v->notificationSettings());
        notifications.setOnCheckedChangeListener((v,checked)->{
            StoragePrefs.prefs(this).edit().putBoolean(StoragePrefs.NOTIFY,checked).apply();refreshStorageLabels();
            if(checked&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},49);
        });
        TransferNotifications.channel(this);refreshStorageLabels();
        sectionHeading(body,"Support");
        LinearLayout support=card(body,0);
        transferRow(support,R.drawable.ic_report,"Report a problem","Send a bug report",()->showFeedback(true));
        divider(support);
        transferRow(support,R.drawable.ic_feature,"Suggest a feature","Send an idea for a future update",()->showFeedback(false));
        divider(support);
        transferRow(support,R.drawable.ic_logs,"Logs","View, copy or export activity logs",()->makePage(2));
        LinearLayout developer=card(body,0);((LinearLayout.LayoutParams)developer.getLayoutParams()).topMargin=dp(20);
        transferRow(developer,R.drawable.ic_person,"About Developer","Aditya Raj",()->makePage(4));
        TextView version=text("Version "+appVersion(),12,R.color.muted);version.setGravity(Gravity.CENTER);add(body,version,16);
    }
    private void rowSummary(View row,String label){if(row!=null&&row.getTag() instanceof TextView)((TextView)row.getTag()).setText(label);}
    private void refreshStorageLabels(){
        rowSummary(phoneFolderRow,StoragePrefs.label(this,StoragePrefs.RECEIVE)+(StoragePrefs.custom(this,StoragePrefs.RECEIVE).isEmpty()?"":" · Hold to reset"));
        rowSummary(tvFolderRow,StoragePrefs.tv(this));rowSummary(browserFolderRow,StoragePrefs.label(this,StoragePrefs.BROWSER)+(StoragePrefs.custom(this,StoragePrefs.BROWSER).isEmpty()?"":" · Hold to reset"));
        rowSummary(adbRow,StoragePrefs.tv(this)+" · ADB connection");
        if(notificationHint!=null){
            NotificationManager nm=getSystemService(NotificationManager.class);
            boolean allowed=nm!=null&&nm.areNotificationsEnabled()&&(nm.getNotificationChannel(TransferNotifications.CHANNEL)==null||nm.getNotificationChannel(TransferNotifications.CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE);
            notificationHint.setText(!StoragePrefs.notifyResults(this)?"Off":allowed?"Notify when a transfer or installation finishes":"Blocked by Android. Tap to enable.");
            notificationHint.setClickable(StoragePrefs.notifyResults(this)&&!allowed);
        }
    }
    private void notificationSettings(){
        Intent intent=new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,TransferNotifications.CHANNEL);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            intent=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());
        try{startActivity(intent);}catch(ActivityNotFoundException e){Toast.makeText(this,"Open Android Settings → Apps → Send App to TV → Notifications.",Toast.LENGTH_LONG).show();}
    }
    private void editTvFolder(){
        if(service!=null&&service.connected()&&!service.busy()){
            new TvFolderBrowser(this,service,this::refreshStorageLabels,this::editTvFolderManual).show();
        }else editTvFolderManual();
    }
    private void editTvFolderManual(){
        LinearLayout wrap=column();wrap.setPadding(dp(24),dp(8),dp(24),dp(8));
        TextView hint=text("ADB files only. Connect to the TV and open this setting to browse folders. The TV folder will be created if needed. Wi-Fi sends use the receiving app's destination.",13,R.color.muted);wrap.addView(hint);
        EditText field=new EditText(this);field.setSingleLine(true);field.setText(StoragePrefs.tv(this));field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);add(wrap,field,10);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("TV transfer folder (ADB)").setView(wrap)
            .setNegativeButton("Cancel",null).setNeutralButton("Reset",(d,w)->{StoragePrefs.prefs(this).edit().remove(StoragePrefs.TV).apply();refreshStorageLabels();})
            .setPositiveButton("Save",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{String value=TransferPaths.tvPath(field.getText().toString());StoragePrefs.prefs(this).edit().putString(StoragePrefs.TV,value).apply();refreshStorageLabels();dialog.dismiss();}
            catch(IllegalArgumentException e){field.setError(e.getMessage());}
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);refreshStorageLabels();}
    private void sectionHeading(LinearLayout body,String label){
        TextView heading=title(label,20);heading.setTextColor(ThemePrefs.color(this,R.color.muted));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(20);params.bottomMargin=dp(8);body.addView(heading,params);
    }
    private void developerPage(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        content.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout body=column();body.setPadding(dp(16),0,dp(16),dp(20));scroll.addView(body);
        LinearLayout heading=row();heading.setMinimumHeight(dp(56));
        heading.addView(iconAction(R.drawable.ic_back,"Back to Settings",R.color.ink,()->makePage(3)),new LinearLayout.LayoutParams(dp(48),dp(48)));
        heading.addView(title("About Developer",22),new LinearLayout.LayoutParams(0,-2,1));body.addView(heading);

        LinearLayout profile=card(body,16);
        LinearLayout identity=row();ImageView avatar=icon(R.drawable.ic_person,R.color.accent);avatar.setBackgroundResource(R.drawable.bg_soft);
        avatar.setPadding(dp(13),dp(13),dp(13),dp(13));identity.addView(avatar,new LinearLayout.LayoutParams(dp(56),dp(56)));
        TextView name=title("Aditya Raj",22);LinearLayout.LayoutParams nameParams=new LinearLayout.LayoutParams(0,-2,1);nameParams.leftMargin=dp(16);
        identity.addView(name,nameParams);profile.addView(identity);
        Button github=action("GitHub · aditya-crafts",this::openDeveloperProfile,false);add(profile,github,16);
        sectionHeading(body,"Contact developer");
        LinearLayout contact=card(body,0);
        transferRow(contact,R.drawable.ic_mail,"Email",getString(R.string.developer_email),this::openDeveloperEmail);
        sectionHeading(body,"Copyright & license");
        LinearLayout legal=card(body,0);
        transferRow(legal,R.drawable.ic_help,"MIT License","© 2026 Aditya Raj · Original contributions",()->showLegalNotice("MIT License","license/MIT.txt"));
        transferRow(legal,R.drawable.ic_help,"Third-party notices","Licenses and historical provenance",()->showLegalNotice("Third-party notices","license/THIRD-PARTY.md"));
        transferRow(legal,R.drawable.ic_help,"Apache License 2.0","Gradle wrapper license",()->showLegalNotice("Apache License 2.0","license/Apache-2.0.txt"));
    }
    private void showLegalNotice(String heading,String asset){
        try(java.io.InputStream in=getAssets().open(asset); java.util.Scanner scanner=new java.util.Scanner(in,"UTF-8")){
            scanner.useDelimiter("\\A");
            String notice=scanner.hasNext()?scanner.next():"";
            ScrollView scroll=new ScrollView(this);
            scroll.setFillViewport(false);
            TextView body=text(NoticeFormatting.forDisplay(notice),16,R.color.ink);
            body.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
            body.setGravity(Gravity.START|Gravity.TOP);
            body.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            body.setLineSpacing(dp(3),1f);
            body.setTextIsSelectable(true);
            body.setPadding(dp(24),dp(8),dp(24),dp(16));
            scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
            new AlertDialog.Builder(this).setTitle(heading).setView(scroll).setPositiveButton("Done",null).show();
        }catch(java.io.IOException e){
            Toast.makeText(this,"License notice unavailable. See the repository notices.",Toast.LENGTH_LONG).show();
        }
    }
    private void openDeveloperEmail(){
        String email=getString(R.string.developer_email);
        Intent intent=new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"+email+"?subject="+Uri.encode("Send App to TV")));
        intent.putExtra(Intent.EXTRA_EMAIL,new String[]{email});
        intent.putExtra(Intent.EXTRA_SUBJECT,"Send App to TV");
        try{startActivity(intent);}catch(ActivityNotFoundException | SecurityException e){
            ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Developer email",email));
            Toast.makeText(this,"No email app available. Address copied.",Toast.LENGTH_LONG).show();
        }
    }
    private void openDeveloperProfile(){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/aditya-crafts")));}
        catch(ActivityNotFoundException e){Toast.makeText(this,"No browser available to open GitHub.",Toast.LENGTH_LONG).show();}
    }
    private boolean submittingFeedback;
    private void showFeedback(boolean bug){
        if(submittingFeedback){Toast.makeText(this,"Feedback is already being submitted.",Toast.LENGTH_SHORT).show();return;}
        LinearLayout form=column();form.setPadding(dp(24),dp(8),dp(24),dp(8));
        EditText description=new EditText(this);description.setHint(bug?"What happened?":"What should we add or improve?");
        description.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        description.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(FeedbackForm.MAX_DESCRIPTION)});
        description.setGravity(Gravity.TOP);description.setMinLines(3);description.setMaxLines(6);
        description.setBackgroundResource(R.drawable.field);description.setPadding(dp(16),dp(16),dp(16),dp(16));
        form.addView(description,new LinearLayout.LayoutParams(-1,-2));
        CheckBox include=new CheckBox(this);include.setText("Include diagnostic logs");include.setChecked(false);
        if(bug){add(form,include,8);add(form,text("Optional recent logs may contain device names, IP addresses and filenames.",12,R.color.muted),4);}
        add(form,text("Your description, app version and Android version will be sent to the developer through Firebase. No manual sign-in needed.",12,R.color.muted),8);
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setVisibility(View.GONE);add(form,progress,8);
        TextView status=text("",13,R.color.muted);status.setVisibility(View.GONE);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(form,status,6);
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(bug?"Report a problem":"Suggest a feature").setView(scroll)
                .setNegativeButton("Cancel",null).setPositiveButton("Submit",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
            if(submittingFeedback)return;
            String details=description.getText().toString();
            final FeedbackForm feedback;
            try{feedback=new FeedbackForm(bug,details,appVersion(),Build.VERSION.RELEASE,bug&&include.isChecked(),bug&&include.isChecked()?TransferService.LOG.text():"");}
            catch(IllegalArgumentException e){description.setError(e.getMessage());description.requestFocus();return;}
            submittingFeedback=true;
            dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            description.setEnabled(false);include.setEnabled(false);
            progress.setVisibility(View.VISIBLE);status.setVisibility(View.VISIBLE);status.setText("Submitting…");status.setTextColor(ThemePrefs.color(this,R.color.muted));
            FirebaseFeedbackClient client=new FirebaseFeedbackClient(this);
            new Thread(()->{
                String failure=null;
                try{client.submit(feedback);}
                catch(FirebaseFeedbackClient.Failure e){failure=e.getMessage();}
                catch(Exception e){failure="Submission could not be confirmed. Check your Internet connection. Avoid repeated submissions.";}
                final String error=failure;
                ui.post(()->{
                    submittingFeedback=false;
                    if(isFinishing()||isDestroyed()||!dialog.isShowing())return;
                    if(error==null){
                        dialog.dismiss();
                        new AlertDialog.Builder(this).setTitle("Thank you").setMessage(bug?"Your problem report has been submitted.":"Your feature suggestion has been submitted.").setPositiveButton("Done",null).show();
                    }else{
                        progress.setVisibility(View.GONE);status.setText(error);status.setTextColor(ThemePrefs.color(this,R.color.danger));
                        description.setEnabled(true);include.setEnabled(true);dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    }
                });
            },"feedback-submit").start();
        }));
        dialog.show();
    }
    private void logPage(){
        content.setPadding(dp(16),0,dp(16),dp(18));LinearLayout heading=row();heading.setMinimumHeight(dp(56));heading.addView(iconAction(R.drawable.ic_back,"Back to Settings",R.color.ink,()->makePage(3)),new LinearLayout.LayoutParams(dp(48),dp(48)));heading.addView(title("Logs",22),new LinearLayout.LayoutParams(0,-2,1));heading.addView(iconAction(R.drawable.ic_trash,"Clear logs",R.color.muted,()->TransferService.LOG.clear()),new LinearLayout.LayoutParams(dp(48),dp(48)));content.addView(heading);
        FrameLayout pane=new FrameLayout(this);pane.setBackgroundResource(R.drawable.console_surface);content.addView(pane,new LinearLayout.LayoutParams(-1,0,1));ScrollView sc=new ScrollView(this);logs=text("",13,R.color.ink);logs.setTypeface(Typeface.MONOSPACE);logs.setLineSpacing(dp(4),1);logs.setTextIsSelectable(true);logs.setPadding(dp(16),dp(10),dp(16),dp(10));sc.addView(logs);pane.addView(sc,new FrameLayout.LayoutParams(-1,-1));emptyLogs=column();emptyLogs.setGravity(Gravity.CENTER);emptyLogs.setPadding(dp(32),0,dp(32),0);ImageView placeholder=icon(R.drawable.ic_logs,R.color.accent);placeholder.setPadding(dp(15),dp(15),dp(15),dp(15));placeholder.setBackgroundResource(R.drawable.bg_soft);emptyLogs.addView(placeholder,new LinearLayout.LayoutParams(dp(58),dp(58)));TextView emptyHeading=title("No logs yet",19);LinearLayout.LayoutParams emptyHeadingParams=new LinearLayout.LayoutParams(-2,-2);emptyHeadingParams.topMargin=dp(18);emptyLogs.addView(emptyHeading,emptyHeadingParams);TextView emptyText=text("Connection and transfer activity will appear here.",14,R.color.muted);emptyText.setGravity(Gravity.CENTER);add(emptyLogs,emptyText,8);pane.addView(emptyLogs,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout tools=row();Button copy=action("Copy logs",()->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Transfer log",TransferService.LOG.text())),false);copy.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_copy,0,0,0);copy.setCompoundDrawablePadding(dp(8));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-2,1);cp.rightMargin=dp(7);tools.addView(copy,cp);Button export=action("Export",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"send-app-to-tv-log.txt"),EXPORT_LOG),false);export.setBackgroundResource(R.drawable.primary);export.setTextColor(getColorStateList(R.color.button_primary_text));LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,-2,1);ep.leftMargin=dp(7);tools.addView(export,ep);add(content,tools,16);
    }
    private void scan(){
        if(discovery!=null)discovery.stop();devices.clear();names.clear();renderDevices();scanning=true;scanMessage="Looking for ADB-enabled TVs on Wi-Fi…";updateScan();
        discovery=new TvDiscovery(this,new TvDiscovery.Listener(){
            public void found(Endpoint e,String n,String identity){devices.put(e.toString(),e);names.put(e.toString(),n);renderDevices();}
            public void finished(String status){scanning=false;scanMessage=devices.isEmpty()?"No ADB-enabled TVs found. Go to Settings → Help to troubleshoot, or try manual connection.":"Scan complete. Tap a device to connect.";if(!status.startsWith("Scan complete"))scanMessage=status+(devices.isEmpty()?" Check Settings → Help.":"");updateScan();}
        });discovery.start();
    }
    private void updateScan(){scanStatus.setText(scanMessage);scanProgress.setVisibility(scanning?View.VISIBLE:View.GONE);scanButton.setEnabled(!scanning);if(scanHelp!=null)scanHelp.setVisibility(!scanning&&devices.isEmpty()&&scanMessage.contains("Help")?View.VISIBLE:View.GONE);}
    private void renderDevices(){if(nearby==null)return;nearby.removeAllViews();for(Map.Entry<String,Endpoint> item:devices.entrySet()){
        String name=names.get(item.getKey());LinearLayout r=row();r.setBackgroundResource(R.drawable.device_row);r.setMinimumHeight(dp(60));r.setPadding(dp(12),dp(10),dp(12),dp(10));r.addView(icon(R.drawable.ic_display,R.color.accent),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout labels=column();LinearLayout.LayoutParams labelParams=new LinearLayout.LayoutParams(0,-2,1);labelParams.leftMargin=dp(12);r.addView(labels,labelParams);labels.addView(title(name,16));add(labels,text(item.getKey(),13,R.color.muted),3);r.addView(icon(R.drawable.ic_chevron_right,R.color.accent),new LinearLayout.LayoutParams(dp(20),dp(20)));r.setOnClickListener(v->guard(()->connect(item.getValue(),name)));r.setClickable(true);r.setFocusable(true);add(nearby,r,8);
    }}
    private void connect(Endpoint e,String name){TransferService t=needService();if(t.busy())throw new IllegalArgumentException("Wait for the current operation.");startForegroundService(new Intent(this,TransferService.class));t.connect(e,name);getPreferences(0).edit().putString("last_ip",e.ip).putString("last_port",String.valueOf(e.port)).putString("last_name",name).apply();refresh();}
    private void pick(int request){if(request!=PICK_WIFI&&!needService().connected())throw new IllegalArgumentException("Connect to a TV first.");startActivityForResult(new Intent(this,FileBrowserActivity.class).putExtra(FileBrowserActivity.PACKAGES_ONLY,request==PICK_INSTALL),request);}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null)return;
        if(StorageFolderPicker.handles(req)){StorageFolderPicker.accept(this,req,data,this::refreshStorageLabels);return;}
        if(req==TerminalPanel.EXPORT&&terminal!=null){terminal.export(data.getData());return;}
        if(req==EXPORT_LOG){try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(AdbLink.bytes(TransferService.LOG.text()));}catch(Exception e){TransferService.LOG.add("Error: "+e.toString());Toast.makeText(this,e instanceof IllegalArgumentException?e.getMessage():FriendlyErrors.describe(e,FriendlyErrors.Area.GENERAL),Toast.LENGTH_LONG).show();}return;}
        if(req!=PICK_ADB&&req!=PICK_INSTALL&&req!=PICK_WIFI)return;
        List<Uri> uris=new ArrayList<>();ClipData clip=data.getClipData();if(clip!=null)for(int i=0;i<clip.getItemCount();i++)uris.add(clip.getItemAt(i).getUri());else if(data.getData()!=null)uris.add(data.getData());
        String[] apps=data.getStringArrayExtra(TransferService.APPS);
        if(req==PICK_WIFI){Intent i=new Intent(this,WifiSendActivity.class);if(clip!=null)i.setClipData(clip);else if(!uris.isEmpty())i.setClipData(ClipData.newRawUri("File",uris.get(0)));startActivity(i);return;}
        int count=uris.size()+(apps==null?0:apps.length);
        if(count>0)new AlertDialog.Builder(this).setTitle(req==PICK_INSTALL?"Install selected apps?":"Send selected files?").setMessage(count+" item(s) → "+(service==null?"TV":service.model)+(req==PICK_ADB?"\nFolder: "+StoragePrefs.tv(this):"")).setNegativeButton("Cancel",null).setPositiveButton("Proceed",(d,w)->guard(()->needService().send(uris,req==PICK_INSTALL,apps))).show();
    }
    private CharSequence styledLog(String value){
        android.text.SpannableString result=new android.text.SpannableString(value);
        int from=0;
        for(String line:value.split("\n",-1)){
            int color=line.contains("$ adb")?R.color.accent:line.contains("Error")||line.contains("Failed")?R.color.danger:0;
            if(color!=0&&!line.isEmpty())result.setSpan(new android.text.style.ForegroundColorSpan(ThemePrefs.color(this,color)),from,from+line.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from+=line.length()+1;
        }
        return result;
    }
    private void refresh(){
        if(terminal!=null)terminal.render(service);
        if(logs!=null){String log=TransferService.LOG.text();if(!lastLog.equals(log)){lastLog=log;logs.setText(styledLog(log));}emptyLogs.setVisibility(log.isEmpty()?View.VISIBLE:View.GONE);}
        if(connection==null)return;
        boolean busy=service!=null&&service.busy();
        boolean chosen=service!=null&&service.connected(),online=chosen&&service.online;
        boolean connecting=busy&&service.stage.startsWith("Connecting");
        String state=service==null?"":service.stage;
        String name=chosen?service.model:"Find your TV";
        if(connecting)name="Connecting…";
        String desc=online?"Connected · "+service.address:chosen?"Reconnecting · "+service.address:connecting?"Approve ADB on your TV when prompted.":"Connect both devices to the same Wi-Fi.";
        TransferProgress.Snapshot task=service==null?null:service.transferSnapshot();
        renderTransfer(task,state.equals("Cancelling…"));
        String snapshot=name+"|"+desc+"|"+state+"|"+busy+"|"+chosen+"|"+(task!=null);
        if(!snapshot.equals(priorState)){
            priorState=snapshot;connection.setText(name);subtitle.setText(desc);subtitle.setTextColor(ThemePrefs.color(this,online?R.color.teal:R.color.muted));
            hero.setImageResource(online?R.drawable.ic_check:R.drawable.ic_radar);hero.setColorFilter(ThemePrefs.color(this,online?R.color.teal:R.color.accent));
            discoveryArea.setVisibility(chosen||connecting?View.GONE:View.VISIBLE);
            disconnect.setVisibility(chosen||connecting?View.VISIBLE:View.GONE);disconnect.setText(busy?"Cancel":"Disconnect");
            boolean showStatus=(task==null||service.terminalBusy())&&(busy||state.startsWith("Error")||state.equals("Cancelled"));operation.setVisibility(showStatus?View.VISIBLE:View.GONE);operation.setText(state.startsWith("Error: ")?state.substring(7):state);
            installRow.setEnabled(chosen&&!busy);installRow.setAlpha(chosen&&!busy?1f:.45f);adbRow.setEnabled(chosen&&!busy);adbRow.setAlpha(chosen&&!busy?1f:.45f);
            String last=getPreferences(0).getString("last_ip","");recent.setVisibility(last.isEmpty()?View.GONE:View.VISIBLE);if(!last.isEmpty())recent.setText("Last TV · "+getPreferences(0).getString("last_name","Android TV")+"\n"+last+":"+getPreferences(0).getString("last_port","5555"));
        }
    }
}
