package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ConnectionNoticeTest {
    @Test public void successfulConnectionShowsConnectedNotCompleted(){
        assertEquals("Airtel IPTV • Connected",ConnectionNotice.text(true,true,false,"Airtel IPTV","Completed"));
    }
    @Test public void completedTransferReturnsToConnectionStatus(){
        assertEquals("Airtel IPTV • Connected",ConnectionNotice.text(true,true,false,"Airtel IPTV","Completed"));
        TransferProgress batch=new TransferProgress(false,1);
        batch.item("example.pdf");batch.itemDone();batch.success();
        assertEquals("File transfer successful",batch.snapshot().resultTitle());
    }
    @Test public void folderBrowsingReturnsToConnected(){
        assertEquals("Airtel IPTV • Connected",ConnectionNotice.text(true,true,false,"Airtel IPTV","Ready"));
    }
    @Test public void activeJobsShowTheStage(){
        assertEquals("Connecting — approve ADB on the TV",ConnectionNotice.text(false,false,true,"Airtel IPTV","Connecting — approve ADB on the TV"));
        assertEquals("Installing apps",ConnectionNotice.text(true,true,true,"Airtel IPTV","Installing apps"));
    }
    @Test public void unavailableConnectionNeverClaimsConnected(){
        assertEquals("Airtel IPTV • Connection unavailable",ConnectionNotice.text(true,false,false,"Airtel IPTV","Error: socket closed"));
    }
    @Test public void disconnectedAndFailedConnectionsAreDistinct(){
        assertEquals("Ready for TV connection",ConnectionNotice.text(false,false,false,"",""));
        assertEquals("Disconnected",ConnectionNotice.text(false,false,false,"","Disconnected"));
        assertEquals("Error: refused",ConnectionNotice.text(false,false,false,"","Error: refused"));
        assertEquals("Cancelled",ConnectionNotice.text(false,false,false,"","Cancelled"));
    }
}
