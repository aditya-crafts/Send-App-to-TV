package com.aditya.sendapptotv;
import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.util.*;
final class PhoneApps {
    final String id,title;
    PhoneApps(String id,String title){this.id=id;this.title=title;}
    static List<PhoneApps> available(Context c){
        PackageManager pm=c.getPackageManager();Map<String,PhoneApps> apps=new LinkedHashMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            String p=info.activityInfo.packageName;
            apps.put(p,new PhoneApps(p,info.loadLabel(pm).toString()));
        }
        List<PhoneApps> result=new ArrayList<>(apps.values());result.sort(Comparator.comparing(a->a.title.toLowerCase(Locale.ROOT)));return result;
    }
    static List<File> packages(PackageManager pm,String id)throws PackageManager.NameNotFoundException{
        ApplicationInfo a=pm.getApplicationInfo(id,0);List<File> result=new ArrayList<>();result.add(new File(a.sourceDir));
        if(a.splitSourceDirs!=null)for(String path:a.splitSourceDirs)result.add(new File(path));return result;
    }
}
