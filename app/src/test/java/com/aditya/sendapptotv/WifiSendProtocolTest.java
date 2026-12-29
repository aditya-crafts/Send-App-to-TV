package com.aditya.sendapptotv;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

public class WifiSendProtocolTest {
    private static final byte[] OK={1,0,0,0,0};
    private static WifiSendProtocol.Source source(String name,byte[] bytes,long size) {
        return new WifiSendProtocol.Source() {
            public String name(){return name;}
            public long size(){return size;}
            public WifiSendProtocol.FileTimes times(){return WifiSendProtocol.FileTimes.resolve(1700000000000L,1690000000000L,1710000000000L,1720000000000L);}
            public InputStream open(){return new ByteArrayInputStream(bytes);}
        };
    }
    private static class Progress implements WifiSendProtocol.Observer {
        long sent; boolean acknowledged;
        public void checkCancelled() throws IOException {}
        public void progress(String file,int index,int count,long sent,long total){this.sent=sent;}
        public void awaitingAck(){acknowledged=true;}
    }
    private static byte[] make(List<WifiSendProtocol.Source> files,byte[] response,Progress progress) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        WifiSendProtocol.send(out,new ByteArrayInputStream(response),"Phone",files,progress);
        return out.toByteArray();
    }
    private static byte[] read(DataInputStream in,int type) throws IOException {
        int length=Integer.reverseBytes(in.readInt());
        assertEquals(type,in.readUnsignedByte());
        byte[] data=new byte[length-1]; in.readFully(data);return data;
    }
    private static String string(DataInputStream in) throws IOException {
        return new String(read(in,2),StandardCharsets.UTF_8);
    }
    @Test public void encodesMultipleFilesAndStreamsInChunks() throws Exception {
        byte[] content=new byte[131075];new Random(123).nextBytes(content);
        List<WifiSendProtocol.Source> files=Arrays.asList(source("Sample.apk",content,content.length),source("空.json",new byte[0],0));
        Progress p=new Progress();
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(make(files,OK,p)));
        assertEquals("{\"name\":\"Phone\",\"count\":\"2\",\"size\":\"131075\"}",string(in));
        assertEquals("{\"type\":\"file\",\"name\":\"Sample.apk\",\"size\":\"131075\",\"directory\":false,\"last_modified\":\"1700000000000\",\"created\":\"1690000000000\",\"last_read\":\"1710000000000\"}",string(in));
        ByteArrayOutputStream joined=new ByteArrayOutputStream();
        byte[] frame=read(in,3);assertEquals(65536,frame.length);joined.write(frame);
        frame=read(in,3);assertEquals(65536,frame.length);joined.write(frame);
        frame=read(in,3);assertEquals(3,frame.length);joined.write(frame);
        assertArrayEquals(content,joined.toByteArray());
        assertEquals("{\"type\":\"file\",\"name\":\"空.json\",\"size\":\"0\",\"directory\":false,\"last_modified\":\"1700000000000\",\"created\":\"1690000000000\",\"last_read\":\"1710000000000\"}",string(in));
        assertEquals(-1,in.read());assertEquals(content.length,p.sent);assertTrue(p.acknowledged);
    }
    @Test public void missingOptionalDatesFallBackToModificationTime() {
        WifiSendProtocol.FileTimes times=WifiSendProtocol.FileTimes.resolve(1700000000000L,0,-1,1800000000000L);
        assertEquals(1700000000000L,times.modified);
        assertEquals(times.modified,times.created);
        assertEquals(times.modified,times.read);
    }
    @Test public void missingModificationDateUsesSelectionTime() {
        WifiSendProtocol.FileTimes times=WifiSendProtocol.FileTimes.resolve(0,1690000000000L,0,1700000000000L);
        assertEquals(1700000000000L,times.modified);
        assertEquals(1690000000000L,times.created);
        assertEquals(1700000000000L,times.read);
    }
    @Test public void escapesJsonStrings() throws Exception {
        assertEquals("\"a\\\"b\\\\c\\u000a\"",WifiSendProtocol.quote("a\"b\\c\n"));
    }
    private void fails(List<WifiSendProtocol.Source> files,byte[] response,String expected) throws Exception {
        try { make(files,response,new Progress()); fail("Should fail"); }
        catch(IOException e){ if(expected!=null) assertTrue(String.valueOf(e.getMessage()),String.valueOf(e.getMessage()).contains(expected)); }
    }
    @Test public void neverClaimsSuccessWithoutEmptyAcknowledgment() throws Exception {
        List<WifiSendProtocol.Source> files=Collections.singletonList(source("a",new byte[]{1},1));
        fails(files,new byte[0],null);
        fails(files,new byte[]{2,0,0,0,0,1},"Unexpected receiver response");
        fails(files,new byte[]{3,0,0,0,1,'n','o'},"Receiver rejected transfer: no");
        fails(files,new byte[]{0,0,0,0},"Invalid packet length");
    }
    @Test public void invalidSizesAndNamesFail() throws Exception {
        fails(Collections.singletonList(source("a",new byte[0],-1)),OK,"Unknown file size");
        fails(Collections.singletonList(source("a",new byte[0],1)),OK,"incomplete");
        fails(Collections.singletonList(source("a",new byte[1],0)),OK,"grew");
        fails(Collections.singletonList(source("../a",new byte[0],0)),OK,"Invalid file name");
        fails(Collections.emptyList(),OK,"Choose between");
        fails(Arrays.asList(source("a",new byte[0],Long.MAX_VALUE),source("b",new byte[0],1)),OK,"too large");
    }
    @Test public void cancellationStopsBeforeSending() throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try {
            WifiSendProtocol.send(out,new ByteArrayInputStream(OK),"Phone",
                Collections.singletonList(source("a",new byte[]{1},1)),new Progress(){
                    @Override public void checkCancelled() throws IOException {throw new IOException("cancel");}
                });
            fail();
        } catch(IOException e) {assertEquals("cancel",e.getMessage());assertEquals(0,out.size());}
    }
    @Test public void currentReceiverAcceptsSenderByteStream() throws Exception {
        byte[] payload={9,8,7,6,5};
        java.net.ServerSocket server=new java.net.ServerSocket(0,1,java.net.InetAddress.getLoopbackAddress());
        java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        Map<String,byte[]> received=new HashMap<>();
        try {
            java.util.concurrent.Future<?> result=worker.submit(()->{
                try(java.net.Socket peer=server.accept()){
                    peer.setSoTimeout(5000);
                    ReceiveProtocol.receive(peer.getInputStream(),peer.getOutputStream(),json->{
                        Map<String,String> data=new HashMap<>();
                        if (json.equals("{\"name\":\"Phone\",\"count\":\"1\",\"size\":\"5\"}")) {
                            data.put("name","Phone");data.put("count","1");data.put("size","5");
                        } else if(json.equals("{\"type\":\"file\",\"name\":\"a.apk\",\"size\":\"5\",\"directory\":false,\"last_modified\":\"1700000000000\",\"created\":\"1690000000000\",\"last_read\":\"1710000000000\"}")) {
                            data.put("type","file");data.put("name","a.apk");data.put("size","5");
                        } else throw new IOException("Unexpected metadata: "+json);
                        return data;
                    },new ReceiveProtocol.Destination(){
                        public long available(){return 1000;}
                        public ReceiveProtocol.FileTarget open(String filename){
                            return new ReceiveProtocol.FileTarget(){
                                ByteArrayOutputStream out=new ByteArrayOutputStream();
                                public OutputStream stream(){return out;}
                                public void commit(){received.put(filename,out.toByteArray());}
                                public void close(){}
                            };
                        }
                    },new ReceiveProtocol.Observer(){
                        public void approve(String name,int count,long size){}
                        public void progress(String name,int index,int count,long bytes,long total){}
                        public void saved(String file){}
                    });
                } catch(IOException e){throw new java.io.UncheckedIOException(e);}
            });
            try(java.net.Socket peer=new java.net.Socket(java.net.InetAddress.getLoopbackAddress(),server.getLocalPort())){
                peer.setSoTimeout(5000);
                WifiSendProtocol.send(peer.getOutputStream(),peer.getInputStream(),"Phone",Collections.singletonList(source("a.apk",payload,5)),new Progress());
            }
            result.get(6,java.util.concurrent.TimeUnit.SECONDS);
            assertArrayEquals(payload,received.get("a.apk"));
        } finally {server.close();worker.shutdownNow();}
    }
}
