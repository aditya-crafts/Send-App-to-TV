package com.aditya.sendapptotv;

import org.junit.Test;
import static org.junit.Assert.*;

public class TransferProgressTest {
    @Test public void byteProgressIsNotInstallSuccess(){
        TransferProgress p=new TransferProgress(true,1);
        p.item("demo.apkm");
        p.phase("Uploading APK 1/2",0,1000);
        p.bytes(250);
        assertEquals(25,p.snapshot().percent());
        p.bytes(1000);
        assertEquals(100,p.snapshot().percent());
        assertTrue(p.snapshot().active());
        assertEquals(0,p.snapshot().completed);
        p.phase("Installing on TV",0,0);
        assertFalse(p.snapshot().measurable());
        assertThrows(IllegalStateException.class,p::success);
        p.itemDone();
        p.success();
        assertEquals(TransferProgress.Result.SUCCESS,p.snapshot().result);
        assertEquals("Installation successful",p.snapshot().resultTitle());
    }
    @Test public void multiItemFailureKeepsConfirmedCount(){
        TransferProgress p=new TransferProgress(true,3);
        p.item("one.apk");p.itemDone();
        p.item("two.apk");p.phase("Uploading APK",0,100);p.bytes(60);
        p.failed(false,"Package manager: Failure");
        TransferProgress.Snapshot s=p.snapshot();
        assertEquals(1,s.completed);
        assertEquals(2,s.item);
        assertEquals(3,s.count);
        assertEquals(TransferProgress.Result.FAILED,s.result);
        assertEquals("Package manager: Failure",s.phase);
        assertFalse(s.active());
    }
    @Test public void cancelledDuringCommitNeverReportsSuccess(){
        TransferProgress p=new TransferProgress(true,1);
        p.item("demo.apk");
        p.phase("Installing on TV",0,0);
        p.failed(true,"Cancelled");
        assertEquals(TransferProgress.Result.CANCELLED,p.snapshot().result);
        assertEquals(0,p.snapshot().completed);
        assertThrows(IllegalStateException.class,p::success);
    }
    @Test public void largeFilesUseLongAndProgressIsBounded(){
        TransferProgress p=new TransferProgress(false,1);
        p.item("large.bin");
        p.phase("Sending",0,8L*1024*1024*1024);
        p.bytes(4L*1024*1024*1024);
        assertEquals(50,p.snapshot().percent());
        p.bytes(0);
        assertEquals(50,p.snapshot().percent());
        p.bytes(Long.MAX_VALUE);
        assertEquals(100,p.snapshot().percent());
        p.phase("Waiting for TV confirmation",0,0);
        assertTrue(p.snapshot().active());
        assertFalse(p.snapshot().measurable());
    }
    @Test public void separatePhasesAndNextItemResetBytes(){
        TransferProgress p=new TransferProgress(true,2);
        p.item("archive.apkm");p.phase("Preparing package",0,100);p.bytes(100);
        p.phase("Uploading APKs",0,500);assertEquals(0,p.snapshot().percent());
        p.bytes(500);p.itemDone();p.item("next.apk");
        assertEquals(2,p.snapshot().item);assertEquals(0,p.snapshot().total);assertEquals(1,p.snapshot().completed);
        p.itemDone();p.success();assertEquals(2,p.snapshot().completed);
    }
}
