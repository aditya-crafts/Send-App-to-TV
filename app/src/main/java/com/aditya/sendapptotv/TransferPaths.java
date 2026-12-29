package com.aditya.sendapptotv;

/** Shared-storage destination syntax, independent of Android and shell quoting. */
final class TransferPaths {
    static final String DEFAULT_TV = "/sdcard/Download";
    static String tvPath(String input) {
        String path=input==null?"":input.trim();
        if(path.length()>512 || !path.startsWith("/") || path.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))
            throw new IllegalArgumentException("Enter an absolute TV shared-storage path.");
        while(path.endsWith("/")&&path.length()>1)path=path.substring(0,path.length()-1);
        String[] parts=path.substring(1).split("/",-1);
        for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals(".."))
            throw new IllegalArgumentException("Use a folder path without empty or parent segments.");
        boolean sd=parts[0].equals("sdcard")&&parts.length>=2;
        boolean emulated=parts.length>=4&&parts[0].equals("storage")&&parts[1].equals("emulated")&&parts[2].equals("0");
        boolean removable=parts.length>=3&&parts[0].equals("storage")&&parts[1].matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}");
        if(!sd&&!emulated&&!removable)throw new IllegalArgumentException("Use a folder under /sdcard, /storage/emulated/0 or a mounted SD card.");
        int start=sd?1:emulated?3:2;
        if(parts.length>start+1&&parts[start].equalsIgnoreCase("Android")&&
                (parts[start+1].equalsIgnoreCase("data")||parts[start+1].equalsIgnoreCase("obb")))
            throw new IllegalArgumentException("Choose a public shared-storage folder.");
        return path;
    }
    private TransferPaths(){}
}
