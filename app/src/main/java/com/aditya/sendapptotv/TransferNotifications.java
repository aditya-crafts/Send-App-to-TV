package com.aditya.sendapptotv;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.concurrent.atomic.AtomicInteger;

/** Batch result notification, separate from the ongoing connection notification. */
final class TransferNotifications {
    static final String CHANNEL="transfer_results";
    private static final AtomicInteger IDS=new AtomicInteger(100);
    static void channel(Context c){
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(manager!=null)manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Transfer results",NotificationManager.IMPORTANCE_DEFAULT));
    }
    static void post(Context c,boolean success,String title,String detail){
        if(!StoragePrefs.notifyResults(c))return;
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        try{
            NotificationManager manager=c.getSystemService(NotificationManager.class);
            if(manager==null||!manager.areNotificationsEnabled())return;
            channel(c);
            Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi=PendingIntent.getActivity(c,90,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(success?R.drawable.ic_check:R.drawable.ic_report)
                .setContentTitle(title).setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(pi).build();
            manager.notify(IDS.incrementAndGet(),n);
        }catch(RuntimeException ignored){/* Notification must never change transfer outcome. */}
    }
    private TransferNotifications(){}
}
