package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;
public class TransferPathsTest {
 @Test public void defaultAndCustom(){assertEquals("/sdcard/Download",TransferPaths.tvPath(TransferPaths.DEFAULT_TV));assertEquals("/sdcard/Movies/My files",TransferPaths.tvPath(" /sdcard/Movies/My files/ "));}
 @Test public void mountedVolume(){assertEquals("/storage/ABCD-1234/Movies",TransferPaths.tvPath("/storage/ABCD-1234/Movies"));assertEquals("/storage/emulated/0/Download/custom",TransferPaths.tvPath("/storage/emulated/0/Download/custom"));}
 @Test public void unsafePathsRejected(){for(String p:new String[]{"relative","/data/local/tmp","/sdcard/../data","/sdcard/a//b","/sdcard/Android/data/app","/storage/emulated/0/Android/obb/app","/sdcard/a\nb","/sdcard"}){try{TransferPaths.tvPath(p);fail(p);}catch(IllegalArgumentException expected){}}}
 @Test public void quoteDestination(){String path=TransferPaths.tvPath("/sdcard/John's videos; echo foo");assertEquals("'"+"/sdcard/John"+"'"+"\\"+"''"+"s videos; echo foo"+"'",TransferService.quote(path));}
}
