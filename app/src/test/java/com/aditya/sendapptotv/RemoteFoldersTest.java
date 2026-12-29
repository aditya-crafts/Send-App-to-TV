package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.Arrays;
public class RemoteFoldersTest {
 @Test public void parentAndChild(){assertNull(RemoteFolders.parent("/sdcard"));assertEquals("/sdcard",RemoteFolders.parent("/sdcard/Download"));assertEquals("/storage/ABCD-1234",RemoteFolders.parent("/storage/ABCD-1234/Movies"));assertEquals("/sdcard/My files",RemoteFolders.child("/sdcard","My files"));}
 @Test public void parseFraming()throws Exception{RemoteFolders.Listing l=RemoteFolders.parse("/sdcard","SATV_RW\0Zed\0My files\0Android\0../escape\0.hidden\0SATV_END\0");assertEquals(Arrays.asList("Android","My files","Zed"),l.names);assertTrue(l.writable);}
 @Test public void readOnlyAndIncomplete()throws Exception{assertFalse(RemoteFolders.parse("/sdcard","SATV_RO\0SATV_END\0").writable);try{RemoteFolders.parse("/sdcard","SATV_RW\0x\0");fail();}catch(IOException expected){}}
 @Test public void restrictedPath(){try{RemoteFolders.child("/sdcard/Android","data");fail();}catch(IllegalArgumentException expected){}assertTrue(RemoteFolders.command("/sdcard/John's files").contains(TransferService.quote("/sdcard/John's files")));}
}
