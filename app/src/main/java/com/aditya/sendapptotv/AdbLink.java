package com.aditya.sendapptotv;
import android.content.Context;
import android.security.keystore.*;
import java.net.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.math.BigInteger;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import android.util.Base64;
/** Classic ADB transport, with one stream per authenticated socket. No TLS pairing support. */
final class AdbLink implements Closeable {
    private static final int CNXN=0x4e584e43, AUTH=0x48545541, OPEN=0x4e45504f, OKAY=0x59414b4f, WRTE=0x45545257, CLSE=0x45534c43;
    private final Socket socket; private final InputStream in; private final OutputStream out;
    private int limit=AdbPayload.LEGACY_MAX;
    private int remote; private boolean opened;
    private volatile boolean closed;
    private final Semaphore ack=new Semaphore(0);
    private final KeyStore store;
    static final String ALIAS="sendapptotv-adb-v3";
    AdbLink(Context context, Endpoint endpoint)throws Exception {
        WifiLan lan=WifiLan.find(context);
        if(lan==null||!lan.allows(endpoint))throw new IOException("TV must be on the current local Wi-Fi.");
        socket=lan.socket();try{
            lan.connect(socket,endpoint);socket.setSoTimeout(90000);socket.setTcpNoDelay(true);
            in=socket.getInputStream();out=socket.getOutputStream();
            store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
            synchronized(AdbLink.class){
                if(!store.containsAlias(ALIAS)){
                    KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
                    gen.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN)
                        .setKeySize(2048).setDigests(KeyProperties.DIGEST_NONE)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());gen.generateKeyPair();
                }
            }
            send(CNXN,AdbPayload.MODERN_VERSION,AdbPayload.MAX,bytes("host::\0"));
            int attempts=0;
            while(true){
                Packet packet=read();
                if(packet.cmd==CNXN){limit=AdbPayload.limit(packet.a,packet.b);break;}
                if(packet.cmd!=AUTH||packet.a!=1||packet.data.length!=20||attempts>=2)throw new IOException("ADB authentication failed.");
                if(attempts++==0){
                    Signature sign=Signature.getInstance("NONEwithRSA");sign.initSign((PrivateKey)store.getKey(ALIAS,null));
                    sign.update(new byte[]{0x30,0x21,0x30,0x09,0x06,0x05,0x2b,0x0e,0x03,0x02,0x1a,0x05,0x00,0x04,0x14});sign.update(packet.data);
                    send(AUTH,2,0,sign.sign());
                }else send(AUTH,3,0,publicKey((RSAPublicKey)store.getCertificate(ALIAS).getPublicKey()));
            }
            socket.setSoTimeout(30000);
        }catch(Exception failure){try{socket.close();}catch(IOException ignored){}throw failure;}
    }
    // Stream-only constructor for deterministic protocol tests (no network or Android keystore).
    AdbLink(InputStream input,OutputStream output,int packetLimit){
        socket=null;store=null;in=input;out=output;limit=packetLimit;
    }
    static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static byte[] publicKey(RSAPublicKey key){
        BigInteger n=key.getModulus(), r=BigInteger.ONE.shiftLeft(32);
        ByteBuffer b=ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64).putInt(n.mod(r).modInverse(r).negate().intValue());
        little(b,n);little(b,BigInteger.ONE.shiftLeft(4096).mod(n));b.putInt(key.getPublicExponent().intValue());
        return bytes(Base64.encodeToString(b.array(),Base64.NO_WRAP)+" sendapptotv@phone\0");
    }
    private static void little(ByteBuffer b,BigInteger n){for(int i=0;i<256;i++){b.put(n.byteValue());n=n.shiftRight(8);}}
    private static final class Packet{int cmd,a,b;byte[]data;Packet(int cmd,int a,int b,byte[] data){this.cmd=cmd;this.a=a;this.b=b;this.data=data;}}
    private static int sum(byte[] b){int s=0;for(byte value:b)s+=value&255;return s;}
    private byte[] readN(int size)throws IOException{byte[] b=new byte[size];new DataInputStream(in).readFully(b);return b;}
    private Packet read()throws IOException{
        ByteBuffer h=ByteBuffer.wrap(readN(24)).order(ByteOrder.LITTLE_ENDIAN);
        int cmd=h.getInt(),a=h.getInt(),b=h.getInt(),n=h.getInt(),checksum=h.getInt(),magic=h.getInt();
        if(magic!=(cmd^-1)||n<0||n>1024*1024)throw new IOException("Invalid ADB frame.");
        byte[] data=readN(n);if(sum(data)!=checksum&&checksum!=0)throw new IOException("ADB checksum mismatch.");return new Packet(cmd,a,b,data);
    }
    private synchronized void send(int cmd,int a,int b,byte[] body)throws IOException{
        ByteBuffer h=ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        h.putInt(cmd).putInt(a).putInt(b).putInt(body.length).putInt(sum(body)).putInt(cmd^-1);out.write(h.array());out.write(body);out.flush();
    }
    void open(String destination)throws IOException{
        if(opened)throw new IOException("Stream already opened.");
        send(OPEN,1,0,bytes(destination+"\0"));Packet p=read();
        if(p.cmd==CLSE&&p.b==1)throw new StreamRejectedException();
        if(p.cmd!=OKAY||p.b!=1)throw new IOException("TV refused ADB stream.");remote=p.a;opened=true;
    }
    static final class StreamRejectedException extends IOException {
        StreamRejectedException(){super("TV refused ADB stream.");}
    }
    void interactive()throws IOException{socket.setSoTimeout(0);}
    void readTimeout(int milliseconds)throws IOException{socket.setSoTimeout(milliseconds);}
    int packetLimit(){return limit;}
    private void appendResponse(ByteArrayOutputStream response,byte[] data)throws IOException{
        if(response.size()+data.length>1024*1024)throw new IOException("Install response exceeds limit.");
        response.write(data);
    }
    String streamInstall(String command,InputStream source,long size,java.util.function.LongConsumer progress)throws IOException{
        // The raw exec service reads exactly -S bytes; no terminal/PTY is involved.
        open("exec:"+command);
        ByteArrayOutputStream response=new ByteArrayOutputStream();
        final boolean[] ended={false};
        AdbStreamWriter.transfer(source,size,limit,(block,last)->{
            send(WRTE,1,remote,block);
            while(true){
                Packet p=read();
                if(p.a!=remote||p.b!=1)throw new IOException("Unexpected ADB install stream ID.");
                if(p.cmd==OKAY)break;
                if(p.cmd==WRTE){appendResponse(response,p.data);send(OKAY,1,remote,new byte[0]);continue;}
                if(p.cmd==CLSE){
                    send(CLSE,1,remote,new byte[0]);ended[0]=true;
                    if(!last||!response.toString("UTF-8").trim().startsWith("Success"))throw new IOException("TV ended APK upload: "+response.toString("UTF-8").trim());
                    break;
                }
                throw new IOException("Unexpected ADB install packet.");
            }
        },progress);
        if(!ended[0]){
            byte[] chunk;while((chunk=next())!=null)appendResponse(response,chunk);
        }
        return response.toString("UTF-8");
    }
    byte[] next()throws IOException{
        while(!closed){Packet p=read();if(p.b!=1||p.a!=remote)throw new IOException("Unexpected ADB stream ID.");
            if(p.cmd==WRTE){send(OKAY,1,remote,new byte[0]);return p.data;}
            if(p.cmd==OKAY){ack.release();continue;}
            if(p.cmd==CLSE){send(CLSE,1,remote,new byte[0]);return null;}
            throw new IOException("Unexpected ADB packet.");
        }return null;
    }
    void output(byte[] data)throws Exception{
        // Interactive operation: the reader consumes OKAY frames independently.
        for(int offset=0;offset<data.length;offset+=limit){
            send(WRTE,1,remote,Arrays.copyOfRange(data,offset,Math.min(offset+limit,data.length)));
            if(!ack.tryAcquire(15,TimeUnit.SECONDS))throw new IOException("TV did not acknowledge input.");
        }
    }
    void syncWrite(byte[] data)throws IOException{
        for(int offset=0;offset<data.length;offset+=limit){
            send(WRTE,1,remote,Arrays.copyOfRange(data,offset,Math.min(offset+limit,data.length)));
            Packet p=read();if(p.cmd!=OKAY||p.a!=remote||p.b!=1)throw new IOException("TV rejected file data.");
        }
    }
    void syncFrame(String command,byte[] data)throws IOException{
        syncWrite(ByteBuffer.allocate(8+data.length).order(ByteOrder.LITTLE_ENDIAN).put(bytes(command)).putInt(data.length).put(data).array());
    }
    void push(String target,InputStream source,long size,java.util.function.LongConsumer progress)throws IOException{
        open("sync:");syncFrame("SEND",bytes(target+",33206"));
        AdbStreamWriter.transfer(source,size,AdbPayload.syncChunk(limit),(block,last)->syncFrame("DATA",block),progress);
        syncWrite(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put(bytes("DONE")).putInt((int)(System.currentTimeMillis()/1000)).array());
        ByteArrayOutputStream response=new ByteArrayOutputStream();
        while(response.size()<8){byte[] chunk=next();if(chunk==null)throw new EOFException("No transfer result.");response.write(chunk);}
        byte[] result=response.toByteArray();String status=new String(result,0,4,StandardCharsets.US_ASCII);
        if(!"OKAY".equals(status))throw new IOException("TV rejected file transfer: "+status);
    }
    public void close(){closed=true;try{if(socket!=null)socket.close();else{in.close();out.close();}}catch(IOException ignored){}}
}
