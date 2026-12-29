package com.aditya.sendapptotv.install;
import com.aditya.sendapptotv.TransferService;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
/** Stages each selected APK in a fresh package-manager session. */
public final class PackageInstall {
    private static final long MAX=8L*1024*1024*1024;
    private static String q(String s){return TransferService.shellQuote(s);}
    private static void success(String result)throws IOException{
        if(!result.trim().startsWith("Success"))throw new IOException("Package manager: "+result.trim());
    }
    private static final class Part {
        String name;long size;Opener opener;
        Part(String n,long s,Opener o){name=n;size=s;opener=o;}
    }
    private interface Opener {InputStream open()throws IOException;}
    public static void fromFiles(TransferService device,List<File> files)throws Exception{
        List<Part> parts=new ArrayList<>();for(File f:files)parts.add(new Part(f.getName(),f.length(),()->new FileInputStream(f)));install(device,parts);
    }
    public static void fromDocument(TransferService device,String name,InputStream input,long size,File cache)throws Exception{
        if(size<=0||size>MAX){input.close();throw new IOException("Invalid package size.");}
        String lower=name.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".apk")){
            // The file size is known; no need for a second copy in phone storage.
            try(InputStream source=input){install(device,Collections.singletonList(new Part("base.apk",size,()->source)));}
            return;
        }
        if(!lower.matches(".*\\.(xapk|apkm|apks)")){input.close();throw new IOException("Unsupported installation format.");}
        File file;
        try{file=File.createTempFile("satv-package-",".tmp",cache);}catch(IOException e){input.close();throw e;}
        try{
            try(InputStream in=input;OutputStream out=new FileOutputStream(file)){
                device.installPhase("Preparing package on phone",0,size);
                byte[] b=new byte[65536];long n=0;int len;
                while((len=in.read(b))!=-1){device.checkTransferCancelled();n+=len;if(n>size)throw new IOException("File changed.");out.write(b,0,len);device.installBytes(n);}
                if(n!=size)throw new IOException("Incomplete package.");
                device.checkTransferCancelled();
            }
            device.installPhase("Reading package and selecting TV-compatible APKs",0,0);
            try(ZipFile zip=new ZipFile(file)){
                List<ZipEntry> apks=new ArrayList<>();Enumeration<? extends ZipEntry> items=zip.entries();
                while(items.hasMoreElements()){ZipEntry e=items.nextElement();if(!e.isDirectory()&&e.getName().toLowerCase(Locale.ROOT).endsWith(".apk"))apks.add(e);}
                if(apks.isEmpty()||apks.size()>128)throw new IOException("Invalid APK archive.");
                ZipEntry base=Xapk.chooseBase(zip,apks);ApkManifest root=ApkManifest.read(zip,base);
                if(!root.split.isEmpty())throw new IOException("Base APK is missing.");
                String abis=device.runForInstall("getprop ro.product.cpu.abilist").trim();
                List<String> supported=Arrays.asList(abis.split(","));
                List<Part> parts=new ArrayList<>();
                for(ZipEntry e:apks){
                    device.checkTransferCancelled();
                    ApkManifest m=ApkManifest.read(zip,e);if(!m.packageName.equals(root.packageName))throw new IOException("Mixed APK packages.");
                    String split=m.split;String abi=null;
                    for(String a:new String[]{"arm64_v8a","armeabi_v7a","x86_64","x86","armeabi","riscv64"})if(split.endsWith("."+a)){abi=a.replace("arm64_v8a","arm64-v8a").replace("armeabi_v7a","armeabi-v7a");break;}
                    if(abi!=null&&!supported.contains(abi))continue;
                    parts.add(new Part(e==base?"base.apk":split+".apk",e.getSize(),()->zip.getInputStream(e)));
                }
                List<Xapk.Expansion> obb=Xapk.expansions(zip,base);
                install(device,parts);
                try{
                    long expansionTotal=0;for(Xapk.Expansion e:obb)expansionTotal+=e.entry.getSize();
                    long expansionSent=0;
                    for(Xapk.Expansion e:obb){
                        device.checkTransferCancelled();
                        device.installPhase("App installed · copying expansion data",expansionSent,expansionTotal);
                        device.runForInstall("mkdir -p "+q(e.directory));
                        final long offset=expansionSent;
                        try(InputStream in=zip.getInputStream(e.entry)){device.pushForInstall(e.directory+"/"+e.filename,in,e.entry.getSize(),n->device.installBytes(offset+n));}
                        expansionSent+=e.entry.getSize();
                    }
                }catch(Exception e){throw new IOException("APK installed, but expansion data did not complete: "+e.getMessage(),e);}
            }
        }finally{file.delete();}
    }
    private static void install(TransferService d,List<Part> parts)throws Exception{
        long total=0;for(Part p:parts){if(p.size<=0||p.size>MAX-total)throw new IOException("Invalid package size.");total+=p.size;}
        d.checkTransferCancelled();
        d.installPhase("Creating installation session on TV",0,0);
        String create=d.runForInstall("pm install-create -r -S "+total);
        Matcher matcher=Pattern.compile("Success: created install session \\[([0-9]+)\\]").matcher(create);
        if(!matcher.find())throw new IOException("Cannot create install session: "+create);
        String session=matcher.group(1);boolean committed=false;
        try{
            long uploaded=0;
            boolean direct=true;
            for(int i=0;i<parts.size();i++){
                d.checkTransferCancelled();
                Part p=parts.get(i);
                String partLabel="APK "+(i+1)+"/"+parts.size();
                final long offset=uploaded;
                try(InputStream in=p.opener.open()){
                    if(direct){
                        d.installPhase("Streaming "+partLabel+" to TV installer",uploaded,total);
                        String result=d.tryStreamInstall("pm install-write -S "+p.size+" "+session+" split"+i+" -",in,p.size,n->d.installBytes(offset+n));
                        if(result!=null){
                            success(result);
                            uploaded+=p.size;
                            continue;
                        }
                        // Unsupported before reading source. Keep the same stream for the old path.
                        direct=false;
                    }
                    String remote="/data/local/tmp/satv-"+UUID.randomUUID()+".apk";
                    d.installPhase("Uploading "+partLabel+" to TV (compatibility mode)",uploaded,total);
                    try{
                        d.pushForInstall(remote,in,p.size,n->d.installBytes(offset+n));
                        uploaded+=p.size;
                        d.installPhase("Registering "+partLabel+" · upload progress",uploaded,total);
                        success(d.runForInstall("pm install-write -S "+p.size+" "+session+" split"+i+" "+q(remote)));
                    }finally{try{d.runForInstall("rm -f "+q(remote));}catch(Exception ignored){}}
                }
            }
            d.checkTransferCancelled();
            d.installPhase("Installing on TV · waiting for confirmation…",0,0);
            success(d.runForInstall("pm install-commit "+session));committed=true;
        }finally{if(!committed)try{d.runForInstall("pm install-abandon "+session);}catch(Exception ignored){}}
    }
}
