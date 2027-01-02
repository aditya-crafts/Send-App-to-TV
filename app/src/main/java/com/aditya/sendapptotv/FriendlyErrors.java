package com.aditya.sendapptotv;

import java.util.Locale;

/** User-facing explanations never expose a raw exception or remote response. */
final class FriendlyErrors {
    enum Area { CONNECTION, ADB, INSTALL, WIFI_SEND, RECEIVE, FILES, GENERAL }
    private FriendlyErrors() {}
    static String describe(Throwable failure, Area area) {
        StringBuilder details = new StringBuilder();
        Throwable next = failure;
        for (int i=0; next!=null && i<8; i++, next=next.getCause()) {
            if (details.length()>0) details.append(" | ");
            details.append(next.toString());
        }
        return describe(details.toString(),area);
    }
    static String describe(String raw, Area area) {
        String s=raw==null?"":raw.toLowerCase(Locale.ROOT);
        boolean connection=area==Area.CONNECTION || area==Area.ADB || area==Area.INSTALL;
        String target=connection?"your TV":area==Area.WIFI_SEND?"the receiving device":"the other device";
        String wifi="Make sure both devices are on the same Wi-Fi and try again.";
        String help=connection?" See Settings → Help if it still fails.":"";
        if (has(s,"apk installed, but expansion data")) return "The app was installed, but its extra files could not be copied. Check the TV before trying again.";
        if (has(s,"cancelled","canceled","receiving stopped")) return "Operation cancelled.";
        if (has(s,"install_failed_update_incompatible","signatures do not match","signature mismatch")) return "This app cannot update the version already on your TV. Use an APK from the same developer.";
        if (has(s,"install_failed_version_downgrade")) return "A newer version is already installed on your TV. Choose a newer APK.";
        if (has(s,"install_failed_no_matching_abis","install_failed_older_sdk","install_failed_newer_sdk")) return "This app is not compatible with your TV. Choose a version made for your TV.";
        if (has(s,"no space left","enospc","not enough free space","insufficient space","insufficient_storage","storage full")) return "There isn't enough free storage. Free up some space on the receiving device and try again.";
        if (has(s,"authentication failed","unauthorized","authorization","auth failed","adb authentication")) return "The TV hasn't approved this phone. Allow USB or ADB debugging on your TV, then try again. See Settings → Help.";
        if (has(s,"connection refused","econnrefused","refused adb stream")) return connection?"The TV isn't accepting the connection. Turn on debugging on your TV and try again. See Settings → Help.":"The receiving device isn't ready. Open its receive screen and try again.";
        if (has(s,"ehostunreach","enetunreach","no route to host","network is unreachable","host is unreachable","current local wi-fi","unknownhost","no network")) return "Can't reach "+target+". Check that it is turned on. "+wifi+help;
        if (has(s,"timed out","timeout","stopped responding","did not acknowledge")) return capitalize(target)+" didn't respond in time. "+wifi+help;
        if (has(s,"connection reset","broken pipe","socket closed","econnreset","connection abort","end of stream","eofexception","no transfer result")) return "The connection was interrupted. "+wifi+help;
        if (has(s,"not connected","connect to a tv","connection changed")) return "Connect to your TV first, then try again.";
        if (has(s,"not writable","permission denied","eacces","securityexception","read-only","cannot create download","could not create download","phone storage not available","could not save file","could not publish download")) return "The app can't access the selected storage folder. Check storage permission or choose another folder in Settings.";
        if (has(s,"cannot open","selected file metadata","file not found","filenotfound","unknown file size","file changed","file grew","incomplete package")) return "The selected file couldn't be read. Check that it is still on your phone and select it again.";
        if (has(s,"invalid package","invalid apk","base apk","mixed apk","unsupported installation format","apk manifest","install_parse_failed","invalid binary","invalid xapk","unsafe xapk","missing apk")) return "This installation file is incomplete, damaged or unsupported. Download a fresh APK or app bundle and try again.";
        if (has(s,"receiver rejected","unexpected receiver response","transfer metadata","invalid packet","unexpected file data","size mismatch","only individual files")) return "The devices couldn't complete the file transfer. Check for partial files and try again with a supported file.";
        if (has(s,"package manager","install_failed","install session","apk upload")) return "The TV couldn't install this app. Check free storage and choose an app compatible with your TV.";
        if (area==Area.CONNECTION) return "Couldn't connect to your TV. "+wifi+" See Settings → Help.";
        if (area==Area.INSTALL) return "Couldn't confirm installation. Check the TV before trying again. See Settings → Logs for details.";
        if (area==Area.FILES) return "Couldn't open the selected file. Choose it again or check storage permissions.";
        if (area==Area.RECEIVE || area==Area.WIFI_SEND || area==Area.ADB) return "Couldn't finish the operation. Check both devices and try again. See Settings → Logs for details.";
        return "Something went wrong. Try again or see Settings → Logs for details.";
    }
    private static boolean has(String s,String... terms){for(String t:terms)if(s.contains(t))return true;return false;}
    private static String capitalize(String s){return Character.toUpperCase(s.charAt(0))+s.substring(1);}
}
