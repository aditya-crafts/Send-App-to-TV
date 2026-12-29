package com.aditya.sendapptotv;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class ReceiveProtocolTest {
    // Independent sender fixtures: length includes type, little-endian byte order.
    private static void packet(OutputStream out, int type, byte[] data) throws IOException {
        int length = data.length + 1;
        for (int i = 0; i < 4; i++) out.write((length >>> (8 * i)) & 255);
        out.write(type);
        out.write(data);
    }
    private static void header(OutputStream out, String json) throws IOException {
        packet(out, 2, json.getBytes(StandardCharsets.UTF_8));
    }
    private static final String BATCH = "{\"name\":\"Airtel IPTV\",\"count\":\"2\",\"size\":\"5\"}";
    private static final String FIRST = "{\"type\":\"file\",\"name\":\"one.apk\",\"size\":\"5\",\"directory\":\"false\"}";
    private static final String EMPTY = "{\"type\":\"file\",\"name\":\"empty.txt\",\"size\":\"0\"}";
    private static Map<String,String> map(String... pairs) {
        Map<String,String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i+1]);
        return map;
    }
    private static Map<String,String> decode(String json) throws IOException {
        switch(json) {
            case BATCH: return map("name","Airtel IPTV","count","2","size","5");
            case FIRST: return map("type","file","name","one.apk","size","5","directory","false");
            case EMPTY: return map("type","file","name","empty.txt","size","0");
            case "unsafe": return map("name","../bad.apk","size","5");
            case "dir": return map("name","folder","directory","true","size","0");
            case "url": return map("type","url","name","link","size","0");
            case "oversize": return map("name","TV","count","1","size","999999");
            default: throw new IOException("Unexpected metadata");
        }
    }

    private static final class Storage implements ReceiveProtocol.Destination {
        final Map<String,byte[]> complete = new HashMap<>();
        int discarded;
        public long available() { return 1000; }
        public ReceiveProtocol.FileTarget open(String filename) {
            return new ReceiveProtocol.FileTarget() {
                final ByteArrayOutputStream temp = new ByteArrayOutputStream();
                boolean committed;
                public OutputStream stream() { return temp; }
                public void commit() { complete.put(filename,temp.toByteArray()); committed = true; }
                public void close() { if (!committed) discarded++; }
            };
        }
    }
    private static class Observer implements ReceiveProtocol.Observer {
        public void approve(String name,int count,long size) throws IOException {
            assertEquals("Airtel IPTV",name); assertEquals(2,count); assertEquals(5,size);
        }
        public void progress(String n,int i,int c,long b,long t) {}
        public void saved(String file) {}
    }
    private static void sendBatch(OutputStream out) throws IOException {
        header(out,BATCH); header(out,FIRST);
        packet(out,3,new byte[]{1,2}); packet(out,3,new byte[]{3,4,5}); header(out,EMPTY);
        out.flush();
    }

    @Test public void endToEndLoopbackSenderReceivesAck() throws Exception {
        Storage storage = new Storage();
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try (ServerSocket server = new ServerSocket(0,1,InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(3000);
            Future<?> task = thread.submit(() -> {
                try (Socket client = server.accept()) {
                    client.setSoTimeout(3000);
                    ReceiveProtocol.receive(client.getInputStream(),client.getOutputStream(),
                            ReceiveProtocolTest::decode,storage,new Observer());
                } catch (IOException e) { throw new RuntimeException(e); }
            });
            try (Socket sender = new Socket(InetAddress.getLoopbackAddress(),server.getLocalPort())) {
                sender.setSoTimeout(3000);
                sendBatch(sender.getOutputStream());
                byte[] ack = new byte[5];
                new DataInputStream(sender.getInputStream()).readFully(ack);
                assertArrayEquals(new byte[]{1,0,0,0,0},ack);
            }
            task.get(3, TimeUnit.SECONDS);
            assertArrayEquals(new byte[]{1,2,3,4,5},storage.complete.get("one.apk"));
            assertArrayEquals(new byte[0],storage.complete.get("empty.txt"));
            assertEquals(0,storage.discarded);
        } finally { thread.shutdownNow(); }
    }

    private Storage fails(byte[] wire, Observer observer) throws Exception {
        Storage storage = new Storage(); ByteArrayOutputStream error = new ByteArrayOutputStream();
        try {
            ReceiveProtocol.receive(new ByteArrayInputStream(wire),error,ReceiveProtocolTest::decode,storage,observer);
            fail("Must reject");
        } catch (IOException expected) { assertEquals(1,error.toByteArray()[4]); }
        return storage;
    }
    @Test public void interruptedTransferDiscardsPartial() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        header(out,BATCH); header(out,FIRST); packet(out,3,new byte[]{1,2});
        Storage storage = fails(out.toByteArray(),new Observer());
        assertEquals(1,storage.discarded); assertTrue(storage.complete.isEmpty());
    }
    @Test public void invalidLengthsRejected() throws Exception {
        fails(new byte[]{0,0,0,0,2},new Observer());
        fails(new byte[]{0,0,32,0,2},new Observer());
    }
    @Test public void unsafeOrUnsupportedFilesRejected() throws Exception {
        for (String item : new String[]{"unsafe","dir","url"}) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            header(out,BATCH); header(out,item);
            Storage storage = fails(out.toByteArray(),new Observer());
            assertTrue(storage.complete.isEmpty()); assertEquals(0,storage.discarded);
        }
    }
    @Test public void decliningRefusesBeforeCreatingFile() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); sendBatch(out);
        Storage storage = fails(out.toByteArray(),new Observer() {
            @Override public void approve(String n,int c,long s) throws IOException { throw new IOException("No"); }
        });
        assertTrue(storage.complete.isEmpty()); assertEquals(0,storage.discarded);
    }
    @Test public void storageLimitRejectsBeforeApproval() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); header(out,"oversize");
        assertTrue(fails(out.toByteArray(),new Observer()).complete.isEmpty());
    }
    @Test public void frameCannotExceedDeclaredFileSize() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        header(out,BATCH); header(out,FIRST); packet(out,3,new byte[6]);
        Storage storage = fails(out.toByteArray(),new Observer());
        assertEquals(1,storage.discarded); assertTrue(storage.complete.isEmpty());
    }
    @Test public void filenameValidation() throws Exception {
        assertEquals("TV file हिन्दी.apk",ReceiveProtocol.filename("TV file हिन्दी.apk"));
        for (String bad : new String[]{"..",".hidden","../x","a/b","a\\b","a\u0000b","a\u202eb"}) {
            try { ReceiveProtocol.filename(bad); fail(bad); } catch(IOException expected) {}
        }
    }
}
