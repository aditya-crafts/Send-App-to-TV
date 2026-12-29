package com.aditya.sendapptotv;

import java.io.IOException;
import java.util.*;

/** Read-only, NUL-framed folder listing for the existing authorized ADB link. */
final class RemoteFolders {
    static final String ROOT="/sdcard";
    static String root(String path){
        if(path.equals(ROOT)||path.startsWith(ROOT+"/"))return ROOT;
        if(path.equals("/storage/emulated/0")||path.startsWith("/storage/emulated/0/"))return "/storage/emulated/0";
        if(path.matches("/storage/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}(/.*)?"))return path.substring(0,18);
        throw new IllegalArgumentException("Use public TV storage.");
    }
    static String browsePath(String path){
        String r=root(path);
        if(path.equals(r))return path;
        return TransferPaths.tvPath(path);
    }
    static String parent(String path){
        path=browsePath(path);
        return path.equals(root(path))?null:path.substring(0,path.lastIndexOf('/'));
    }
    static String child(String path,String name){
        if(name.isEmpty()||name.startsWith(".")||name.contains("/")||name.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*")||!name.equals(name.trim()))
            throw new IllegalArgumentException("Invalid folder name.");
        return browsePath(browsePath(path)+"/"+name);
    }
    static String command(String path){
        String p=TransferService.quote(browsePath(path));
        return "p="+p+"; if [ ! -d \"$p\" ] || [ ! -r \"$p\" ] || [ ! -x \"$p\" ]; then printf 'SATV_ERROR\\000'; else "+
            "if [ -w \"$p\" ]; then printf 'SATV_RW\\000'; else printf 'SATV_RO\\000'; fi; "+
            "for d in \"$p\"/*; do if [ -d \"$d\" ] && [ ! -L \"$d\" ]; then printf '%s\\000' \"${d##*/}\"; fi; done; printf 'SATV_END\\000'; fi";
    }
    static final class Listing{
        final boolean writable;
        final List<String> names;
        Listing(boolean writable,List<String> names){this.writable=writable;this.names=names;}
    }
    static Listing parse(String path,String output)throws IOException{
        String[] records=output.split("\\x00",-1);
        if(records.length<3||!records[records.length-1].isEmpty()||!records[records.length-2].equals("SATV_END")||
                !(records[0].equals("SATV_RW")||records[0].equals("SATV_RO")))
            throw new IOException("TV folder not accessible or listing incomplete.");
        SortedSet<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
        for(int i=1;i<records.length-2;i++)try{child(path,records[i]);names.add(records[i]);}catch(IllegalArgumentException ignored){}
        return new Listing(records[0].equals("SATV_RW"),new ArrayList<>(names));
    }
    private RemoteFolders(){}
}
