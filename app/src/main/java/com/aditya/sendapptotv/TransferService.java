package com.aditya.sendapptotv;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import com.aditya.sendapptotv.install.PackageInstall;
public final class TransferService extends Service {
    static final String APPS="selected_apps";
    static final EventLog LOG=new EventLog();
    static final TerminalBuffer TERMINAL_OUTPUT=new TerminalBuffer();
    private static final int NOTIFICATION=10;
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private final ExecutorService input=Executors.newSingleThreadExecutor();
    private volatile Endpoint endpoint;
    private volatile AdbLink active;
    private volatile TransferProgress transfer;
    TransferProgress.Snapshot transferSnapshot(){TransferProgress t=transfer;return t==null?null:t.snapshot();}
    void clearTransferResult(){TransferProgress t=transfer;if(t!=null&&!t.snapshot().active())transfer=null;}
    private volatile boolean running,terminal,interactive,ready,cancelled;
    volatile String model="",address="",stage="";volatile boolean online;
    public final class LocalBinder extends Binder {public TransferService get(){return TransferService.this;}}
    @Override public IBinder onBind(Intent i){return new LocalBinder();}
    @Override public int onStartCommand(Intent i,int flags,int startId){foreground(connectionNotice());return START_NOT_STICKY;}
    private String connectionNotice(){return ConnectionNotice.text(connected(),online,busy(),model,stage);}
    private void foreground(String text){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("tv_link","TV connection",NotificationManager.IMPORTANCE_LOW));
        PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(NOTIFICATION,new Notification.Builder(this,"tv_link").setContentTitle("Send App to TV").setContentText(text).setSmallIcon(android.R.drawable.stat_sys_upload).setContentIntent(pi).setOngoing(true).build());
    }
    boolean connected(){return endpoint!=null;}
    boolean busy(){return running;}
    boolean terminalBusy(){return terminal&&running;}
    boolean shellSession(){return interactive;}
    boolean shellReady(){return ready;}
    interface Job{void run()throws Exception;}
    private void launch(String label,boolean isTerminal,boolean isInteractive,Job job){
        if(running)throw new IllegalArgumentException("Another operation is active.");
        running=true;terminal=isTerminal;interactive=isInteractive;cancelled=false;stage=label;foreground(label);
        work.submit(()->{try{job.run();if(!cancelled)stage="Completed";}catch(Exception e){LOG.add(label+" • Error: "+e.toString());stage=cancelled?"Cancelled":"Error: "+FriendlyErrors.describe(e,label.startsWith("Connecting")?FriendlyErrors.Area.CONNECTION:label.startsWith("Installing")?FriendlyErrors.Area.INSTALL:FriendlyErrors.Area.ADB);online=false;if(isTerminal)TERMINAL_OUTPUT.finish(stage);}finally{ready=false;interactive=false;terminal=false;running=false;closeActive();foreground(connectionNotice());}});
    }
    void connect(Endpoint target,String name){
        if(running)throw new IllegalArgumentException("Wait for the current operation.");
        transfer=null;model=name;address=target.toString();endpoint=null;online=false;
        launch("Connecting — approve ADB on the TV",false,false,()->{
            endpoint=target;
            try{
                String device=command("settings get global device_name").trim();
                if(device.isEmpty()||device.equals("null"))device=command("getprop ro.product.model").trim();
                if(!device.isEmpty()&&!device.equals("null"))model=device;
                if(cancelled)throw new IOException("Cancelled");
                online=true;LOG.add("Connected to "+model+" at "+address);
            }catch(Exception e){endpoint=null;throw e;}
        });
    }
    void disconnect(){cancel();transfer=null;endpoint=null;online=false;address="";model="";stage="Disconnected";stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    void cancel(){cancelled=true;stage="Cancelling…";closeActive();}
    private void closeActive(){AdbLink a=active;if(a!=null)a.close();}
    private AdbLink link()throws Exception{
        if(cancelled||endpoint==null)throw new IOException("Not connected.");
        AdbLink a=new AdbLink(this,endpoint);active=a;if(cancelled){a.close();throw new IOException("Cancelled");}online=true;return a;
    }
    String command(String cmd)throws Exception{return command(cmd,30000);}
    private String command(String cmd,int timeout)throws Exception{return command(cmd,timeout,true);}
    private String command(String cmd,int timeout,boolean logCommand)throws Exception{
        if(logCommand)LOG.add("$ adb shell "+cmd);
        try(AdbLink a=link()){
            a.readTimeout(timeout);
            a.open("shell:"+cmd);ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] chunk;
            while((chunk=a.next())!=null){if(out.size()+chunk.length>1024*1024)throw new IOException("Shell output exceeds limit.");out.write(chunk);}
            String value=out.toString("UTF-8");return value;
        }finally{active=null;}
    }
    public boolean keyboardConnected(){return endpoint!=null&&online;}
    public boolean keyboardBusy(){return running;}
    public String keyboardTvName(){return model;}
    public interface KeyboardResult {void done(String error);}
    public void keyboardText(String value,KeyboardResult result){keyboardCommand(AdbKeyboardCommands.text(value),result);}
    public void keyboardKey(int code,KeyboardResult result){keyboardCommand(AdbKeyboardCommands.key(code),result);}
    private void keyboardCommand(String cmd,KeyboardResult result){
        if(!keyboardConnected())throw new IllegalArgumentException("Connect to your TV using ADB from Home first.");
        if(running)throw new IllegalArgumentException("Wait for the current TV operation.");
        final Endpoint target=endpoint;
        running=true;cancelled=false;stage="Sending keyboard input";foreground(stage);
        work.submit(()->{
            String error=null;
            try{
                if(endpoint!=target||cancelled)throw new IOException("Connection changed.");
                String reply=command(cmd,15000,false);
                if(!AdbKeyboardCommands.confirmed(reply))error="The TV did not confirm the keyboard command. Use the directional controls if typing is unavailable.";
                if(cancelled||endpoint!=target)error="Keyboard input was interrupted. Check the TV before trying again.";
            }catch(Exception e){
                // Do not log typed text or exception content that may contain it.
                LOG.add("ADB keyboard command failed ("+e.getClass().getSimpleName()+").");
                online=false;error=FriendlyErrors.describe(e,FriendlyErrors.Area.ADB);
            }finally{
                closeActive();stage=error==null?"Connected":"Keyboard input not confirmed";running=false;
                if(endpoint!=null)foreground(connectionNotice());
            }
            final String failure=error;
            new Handler(Looper.getMainLooper()).post(()->result.done(endpoint==target?failure:"TV connection changed."));
        });
    }
    interface FolderResult {void done(RemoteFolders.Listing listing,String error);}
    void browseTvFolder(String path,FolderResult result){
        if(endpoint==null)throw new IllegalArgumentException("Connect to your TV using ADB first.");
        if(running)throw new IllegalArgumentException("Wait for the current operation.");
        final String cmd=RemoteFolders.command(path);
        final Endpoint target=endpoint;
        running=true;cancelled=false;stage="Browsing TV folders";foreground(stage);
        work.submit(()->{
            RemoteFolders.Listing listing=null;String error=null;
            try{
                listing=RemoteFolders.parse(path,command(cmd,15000));
                if(cancelled||endpoint!=target)throw new IOException("TV connection changed.");
            }catch(Exception e){listing=null;LOG.add("TV folders • Error: "+e.toString());error=FriendlyErrors.describe(e,FriendlyErrors.Area.ADB);}
            finally{
                closeActive();running=false;
                stage=connected()?"Ready":"Disconnected";
                if(connected())foreground(connectionNotice());
            }
            final RemoteFolders.Listing response=listing;final String failure=error;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                if(endpoint!=target)result.done(null,"TV connection changed.");
                else result.done(response,failure);
            });
        });
    }
    void push(String target,InputStream source,long size,java.util.function.LongConsumer progress)throws Exception{
        try(AdbLink a=link()){a.push(target,source,size,progress);}finally{active=null;}
    }
    public void checkTransferCancelled()throws IOException{if(cancelled)throw new IOException("Cancelled");}
    public void installPhase(String phase,long bytes,long total){
        TransferProgress t=transfer;if(t!=null)t.phase(phase,bytes,total);
    }
    public void installBytes(long bytes){TransferProgress t=transfer;if(t!=null)t.bytes(bytes);}

    static String quote(String s){return "'"+s.replace("'","'\\''")+"'";}
    void execute(String raw){
        if(interactive&&ready){String cmd=TerminalBuffer.normalize(raw);TERMINAL_OUTPUT.recordInput(cmd);sendInput(cmd+"\n");return;}
        String cmd=TerminalBuffer.normalize(raw);
        launch("Running command",true,false,()->{
            TERMINAL_OUTPUT.start(model+" ("+address+")",cmd);
            try(AdbLink a=link()){a.open("shell:"+cmd);byte[] b;while((b=a.next())!=null)TERMINAL_OUTPUT.append(new String(b,StandardCharsets.UTF_8));}
            TERMINAL_OUTPUT.finish("Command finished • exit status unavailable");
        });
    }
    void openShell(){
        launch("Interactive shell",true,true,()->{
            TERMINAL_OUTPUT.startSession(model+" ("+address+")");
            try(AdbLink a=link()){
                a.open("shell:");a.interactive();ready=true;byte[] b;while((b=a.next())!=null)TERMINAL_OUTPUT.append(new String(b,StandardCharsets.UTF_8));
            }
            TERMINAL_OUTPUT.finish("Shell closed");
        });
    }
    private void sendInput(String value){AdbLink a=active;if(a!=null)input.submit(()->{try{a.output(AdbLink.bytes(value));}catch(Exception e){LOG.add("Terminal input • Error: "+e.toString());TERMINAL_OUTPUT.finish(FriendlyErrors.describe(e,FriendlyErrors.Area.ADB));a.close();}});}
    void shellControl(char control){if(ready){TERMINAL_OUTPUT.recordControl(control==3?"Ctrl-C":"Ctrl-D");sendInput(String.valueOf(control));}}
    void send(List<Uri> uris,boolean install,String[] apps){
        if(endpoint==null)throw new IllegalArgumentException("Connect to a TV first.");
        if(running)throw new IllegalArgumentException("Another operation is active.");
        final String destination=install?null:TransferPaths.tvPath(StoragePrefs.tv(this));
        final String targetName=model;
        final TransferProgress batch=new TransferProgress(install,uris.size()+(apps==null?0:apps.length));
        transfer=batch;
        launch(install?"Installing apps":"Sending files",false,false,()->{
            try{
                if(apps!=null)for(String app:apps){
                    checkTransferCancelled();batch.item(app);stage="Installing "+app;
                    PackageInstall.fromFiles(this,PhoneApps.packages(getPackageManager(),app));
                    batch.itemDone();LOG.add("Installed "+app+" • TV confirmed");
                }
                for(Uri uri:uris){
                    checkTransferCancelled();
                    Documents doc=new Documents(getContentResolver(),uri);
                    batch.item(doc.name);stage=(install?"Installing ":"Sending ")+doc.name;
                    if(install){
                        PackageInstall.fromDocument(this,doc.name,doc.open(),doc.size,getCacheDir());
                        LOG.add("Installed "+doc.name+" • TV confirmed");
                    }else{
                        String name=doc.name.replace('/', '_').replace((char)92,'_').replaceAll("[\\p{Cntrl}]","_");if(name.equals(".")||name.equals("..")||name.isEmpty())name="file";
                        String path=destination+"/"+name;
                        batch.phase("Preparing TV destination",0,0);
                        String exists=command("if [ -e "+quote(path)+" ]; then echo yes; fi").trim();
                        if(exists.equals("yes"))path=destination+"/"+System.currentTimeMillis()+"-"+name;
                        String prepared=command("mkdir -p "+quote(destination)+" && [ -d "+quote(destination)+" ] && [ -w "+quote(destination)+" ] && echo READY").trim();
                        if(!prepared.equals("READY"))throw new IOException("TV folder is not writable: "+destination);
                        batch.phase("Sending file to TV",0,doc.size);
                        try(InputStream in=doc.open()){
                            push(path,in,doc.size,n->{
                                batch.bytes(n);
                                if(n==doc.size)batch.phase("Waiting for TV confirmation…",0,0);
                            });
                        }
                        LOG.add("Sent "+name+" → "+path+" • TV confirmed");
                    }
                    batch.itemDone();
                }
                batch.success();
                LOG.add((install?"Installation":"File transfer")+" successful • "+batch.snapshot().count+" item(s).");
            }catch(Exception e){
                String reason=cancelled?"Operation cancelled.":FriendlyErrors.describe(e,install?FriendlyErrors.Area.INSTALL:FriendlyErrors.Area.ADB);
                batch.failed(cancelled||Thread.currentThread().isInterrupted(),reason);
                throw e;
            }finally{
                TransferProgress.Snapshot result=batch.snapshot();
                if(result.result==TransferProgress.Result.SUCCESS || result.result==TransferProgress.Result.FAILED)
                    TransferNotifications.post(this,result.result==TransferProgress.Result.SUCCESS,result.resultTitle(),
                        result.completed+"/"+result.count+" item(s) confirmed • "+targetName+
                        (result.result==TransferProgress.Result.FAILED?" • "+result.phase:""));
            }
        });
    }
    public String runForInstall(String command)throws Exception{return command(command,command.startsWith("pm install-commit ")?180000:30000);}
    /** Null means no direct stream was opened and no source bytes were consumed. */
    public String tryStreamInstall(String command,InputStream source,long size,java.util.function.LongConsumer progress)throws Exception{
        try(AdbLink a=link()){
            if(a.packetLimit()<=AdbPayload.LEGACY_MAX)return null;
            LOG.add("$ adb exec "+command+" · direct streaming ("+(a.packetLimit()/1024)+" KiB max packet)");
            a.readTimeout(120000);
            try{return a.streamInstall(command,source,size,progress);}
            catch(AdbLink.StreamRejectedException unsupported){LOG.add("Direct APK stream unavailable; using compatible upload.");return null;}
        }finally{active=null;}
    }
    public void pushForInstall(String path,InputStream source,long size,java.util.function.LongConsumer progress)throws Exception{push(path,source,size,progress);}
    public static String shellQuote(String value){return quote(value);}
    @Override public void onDestroy(){cancel();work.shutdownNow();input.shutdownNow();super.onDestroy();}
}
