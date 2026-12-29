package com.aditya.sendapptotv;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class AdbStreamingTest {
    private static final int OPEN=0x4e45504f,OKAY=0x59414b4f,WRTE=0x45545257,CLSE=0x45534c43;
    private static byte[] frame(int cmd,int a,int b,byte[] data){
        int checksum=0;for(byte value:data)checksum+=value&255;
        return ByteBuffer.allocate(24+data.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd).putInt(a).putInt(b).putInt(data.length).putInt(checksum).putInt(cmd^-1).put(data).array();
    }
    private static byte[] text(String value){return value.getBytes(StandardCharsets.UTF_8);}
    private static byte[] empty(){return new byte[0];}
    private static ByteArrayInputStream peer(byte[]... frames)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(byte[] frame:frames)out.write(frame);
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test public void negotiatesLargePacketsAndPreservesOldPeerLimit()throws Exception{
        assertEquals(4096,AdbPayload.limit(AdbPayload.LEGACY_VERSION,4096));
        assertEquals(4096,AdbPayload.limit(AdbPayload.LEGACY_VERSION,1024*1024));
        assertEquals(1024*1024,AdbPayload.limit(AdbPayload.MODERN_VERSION,1024*1024));
        assertEquals(64*1024,AdbPayload.limit(AdbPayload.MODERN_VERSION,64*1024));
        assertEquals(4088,AdbPayload.syncChunk(4096));
        assertEquals(65536,AdbPayload.syncChunk(1024*1024));
        assertThrows(IOException.class,()->AdbPayload.limit(AdbPayload.MODERN_VERSION,0));
    }
    @Test public void fillsPacketsFromShortReadsAndReportsAcknowledgedBytes()throws Exception{
        byte[] data=new byte[2*1024*1024+7];
        new Random(4).nextBytes(data);
        InputStream shortReads=new ByteArrayInputStream(data){
            @Override public synchronized int read(byte[] b,int off,int len){return super.read(b,off,Math.min(len,27));}
        };
        List<Integer> sizes=new ArrayList<>();List<Long> progress=new ArrayList<>();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        AdbStreamWriter.transfer(shortReads,data.length,AdbPayload.MAX,(b,last)->{sizes.add(b.length);out.write(b);},progress::add);
        assertEquals(Arrays.asList(1048576,1048576,7),sizes);
        assertEquals(Arrays.asList(1048576L,2097152L,2097159L),progress);
        assertArrayEquals(data,out.toByteArray());
    }
    @Test public void streamErrorDoesNotAdvanceUnacknowledgedBytes()throws Exception{
        List<Long> progress=new ArrayList<>();
        assertThrows(IOException.class,()->AdbStreamWriter.transfer(new ByteArrayInputStream(new byte[10]),10,4,(b,last)->{
            if(!progress.isEmpty())throw new IOException("No ACK");
        },progress::add));
        assertEquals(Collections.singletonList(4L),progress);
        assertThrows(EOFException.class,()->AdbStreamWriter.transfer(new ByteArrayInputStream(new byte[3]),4,4,(b,last)->{},n->{}));
        assertThrows(IOException.class,()->AdbStreamWriter.transfer(new ByteArrayInputStream(new byte[5]),4,4,(b,last)->{},n->{}));
    }
    @Test public void directInstallHandlesOutputBeforeLastAckAndReturnsTvResult()throws Exception{
        ByteArrayOutputStream wire=new ByteArrayOutputStream();
        ByteArrayInputStream replies=peer(frame(OKAY,7,1,empty()),frame(OKAY,7,1,empty()),
                frame(WRTE,7,1,text("Success: streamed 10 bytes\n")),frame(OKAY,7,1,empty()),frame(CLSE,7,1,empty()));
        AdbLink adb=new AdbLink(replies,wire,8);
        List<Long> progress=new ArrayList<>();
        String result=adb.streamInstall("pm install-write -S 10 42 split0 -",new ByteArrayInputStream(new byte[10]),10,progress::add);
        assertEquals("Success: streamed 10 bytes\n",result);
        assertEquals(Arrays.asList(8L,10L),progress);
        ByteBuffer packets=ByteBuffer.wrap(wire.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        List<Integer> commands=new ArrayList<>();List<Integer> lengths=new ArrayList<>();
        while(packets.remaining()>0){
            commands.add(packets.getInt());packets.getInt();packets.getInt();int n=packets.getInt();lengths.add(n);
            packets.getInt();packets.getInt();packets.position(packets.position()+n);
        }
        assertEquals(Arrays.asList(OPEN,WRTE,WRTE,OKAY,CLSE),commands);
        assertEquals(8,(int)lengths.get(1));assertEquals(2,(int)lengths.get(2));
    }
    @Test public void rejectedExecDoesNotConsumeSourceOrReportProgress()throws Exception{
        AdbLink adb=new AdbLink(peer(frame(CLSE,0,1,empty())),new ByteArrayOutputStream(),4096);
        ByteArrayInputStream source=new ByteArrayInputStream(new byte[10]);
        assertThrows(AdbLink.StreamRejectedException.class,()->adb.streamInstall("pm install-write -S 10 42 split0 -",source,10,n->fail()));
        assertEquals(10,source.available());
    }
    @Test public void prematureCloseIsNotSuccess()throws Exception{
        AdbLink adb=new AdbLink(peer(frame(OKAY,7,1,empty()),frame(WRTE,7,1,text("Failure\n")),frame(CLSE,7,1,empty())),new ByteArrayOutputStream(),4);
        assertThrows(IOException.class,()->adb.streamInstall("pm install-write -S 10 42 split0 -",new ByteArrayInputStream(new byte[10]),10,n->fail()));
    }
}
