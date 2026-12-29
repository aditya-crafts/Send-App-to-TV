package com.aditya.sendapptotv.remote;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

public final class ProtocolTest {
    @org.junit.Test public void tls12() throws Exception { runWithTemporaryIdentity("TLSv1.2"); }
    @org.junit.Test public void tls13() throws Exception { runWithTemporaryIdentity("TLSv1.3"); }
    private static void runWithTemporaryIdentity(String version)throws Exception{
        // Generate a disposable PKCS12 identity for loopback tests only.
        java.nio.file.Path folder=java.nio.file.Files.createTempDirectory("satv-mock-tv-");
        java.nio.file.Path file=folder.resolve("identity.p12");
        try{
            String executable=new java.io.File(System.getProperty("java.home"),"bin/keytool").getPath();
            Process p=new ProcessBuilder(executable,"-genkeypair","-alias","test","-keyalg","RSA","-keysize","2048","-sigalg","SHA256withRSA","-dname","CN=Mock TV","-validity","2","-storetype","PKCS12","-keystore",file.toString(),"-storepass","testpass","-keypass","testpass","-noprompt").redirectErrorStream(true).start();
            try(InputStream in=p.getInputStream()){byte[] buffer=new byte[2048];while(in.read(buffer)!=-1){}}
            if(p.waitFor()!=0)throw new IOException("Unable to create temporary test key.");
            main(new String[]{file.toString(),version});
        }finally{java.nio.file.Files.deleteIfExists(file);java.nio.file.Files.deleteIfExists(folder);}
    }

    static String protocol;
    static void check(boolean v,String label){if(!v)throw new AssertionError(label);}
    static TlsLink.Identity identity(String file)throws Exception{
        KeyStore store=KeyStore.getInstance("PKCS12");
        try(FileInputStream in=new FileInputStream(file)){store.load(in,"testpass".toCharArray());}
        return new TlsLink.Identity((PrivateKey)store.getKey("test","testpass".toCharArray()),(X509Certificate)store.getCertificate("test"));
    }
    static byte[] strip(BigInteger n){byte[] b=n.toByteArray();return b.length>1&&b[0]==0?Arrays.copyOfRange(b,1,b.length):b;}
    static byte[] expectedHash(TlsLink.Identity phone,TlsLink.Identity tv)throws Exception{
        MessageDigest h=MessageDigest.getInstance("SHA-256");
        RSAPublicKey p=(RSAPublicKey)phone.cert.getPublicKey(),t=(RSAPublicKey)tv.cert.getPublicKey();
        for(BigInteger n:new BigInteger[]{p.getModulus(),p.getPublicExponent(),t.getModulus(),t.getPublicExponent()})h.update(strip(n));
        h.update(new byte[]{(byte)0xFA,0x21});return h.digest();
    }
    static SSLServerSocket server(TlsLink.Identity tv,byte[] pin)throws Exception{
        SSLServerSocket server=(SSLServerSocket)TlsLink.context(tv,pin).getServerSocketFactory().createServerSocket(0,5,InetAddress.getLoopbackAddress());
        server.setNeedClientAuth(true);server.setSoTimeout(8000);server.setEnabledProtocols(new String[]{protocol});return server;
    }
    static Wire.Msg read(Socket s)throws Exception{return Wire.parse(Wire.readFrame(s.getInputStream()));}
    static void send(Socket s,byte[] data)throws Exception{Wire.writeFrame(s.getOutputStream(),data);}
    static Wire.Msg readPair(Socket s,int field)throws Exception{
        Wire.Msg m=read(s);check(m.number(1)==2&&m.number(2)==200&&m.has(field),"pair envelope "+field);return m.msg(field);
    }
    public static void main(String[] args)throws Exception{
        protocol=args[1];
        if(Boolean.getBoolean("test.conscrypt")){
            Provider provider=(Provider)Class.forName("org.conscrypt.Conscrypt").getMethod("newProvider").invoke(null);
            Security.insertProviderAt(provider,1);
        }
        TlsLink.Identity generated=ClientIdentity.generate(),tv=identity(args[0]);
        javax.crypto.KeyGenerator generator=javax.crypto.KeyGenerator.getInstance("AES");generator.init(256);
        javax.crypto.SecretKey wrapping=generator.generateKey();
        byte[] sealed=ClientIdentity.seal(generated,wrapping);
        TlsLink.Identity reloaded=ClientIdentity.open(sealed,wrapping);
        check(Arrays.equals(generated.cert.getEncoded(),reloaded.cert.getEncoded()),"persistent client certificate");
        check(Arrays.equals(generated.key.getEncoded(),reloaded.key.getEncoded()),"persistent client private key");
        check(!Arrays.equals(generated.cert.getEncoded(),ClientIdentity.generate().cert.getEncoded()),"unique client credential");
        byte[] corrupt=sealed.clone();corrupt[corrupt.length-1]^=1;
        try{ClientIdentity.open(corrupt,wrapping);throw new AssertionError("tampering accepted");}catch(javax.crypto.AEADBadTagException expected){}
        try{ClientIdentity.open(sealed,generator.generateKey());throw new AssertionError("wrong wrapping key accepted");}catch(javax.crypto.AEADBadTagException expected){}
        final TlsLink.Identity phone=reloaded;ExecutorService pool=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"mock-tv");t.setDaemon(true);return t;});
        byte[] hash=expectedHash(phone,tv);String code=String.format(Locale.ROOT,"%02XFA21",hash[0]&255);
        byte[] actual=TvProtocol.secret((RSAPublicKey)phone.cert.getPublicKey(),(RSAPublicKey)tv.cert.getPublicKey(),code);
        check(Arrays.equals(hash,actual),"RSA secret independent reference");
        byte[] pinned;
        try(SSLServerSocket server=server(tv,null);TlsLink link=new TlsLink(phone,"127.0.0.1",server.getLocalPort())){
            Future<?> mock=pool.submit(()->{
                try(SSLSocket socket=(SSLSocket)server.accept()){
                    socket.setSoTimeout(8000);socket.startHandshake();
                    check(Arrays.equals(socket.getSession().getPeerCertificates()[0].getEncoded(),phone.cert.getEncoded()),"client certificate");
                    Wire.Msg request=readPair(socket,10);check("atvremote".equals(request.string(1)),"service request");
                    send(socket,TvProtocol.envelope(11,Wire.EMPTY));
                    Wire.Msg opts=readPair(socket,20);check(opts.msg(1).number(1)==3&&opts.msg(1).number(2)==6,"hex pairing options");
                    send(socket,TvProtocol.envelope(20,Wire.b().data(2,TvProtocol.encoding()).number(3,2).build()));
                    Wire.Msg cfg=readPair(socket,30);check(cfg.msg(1).number(2)==6&&cfg.number(2)==1,"client configuration");
                    send(socket,TvProtocol.envelope(31,Wire.EMPTY));
                    Wire.Msg secret=readPair(socket,40);check(Arrays.equals(secret.data(1),hash),"valid PIN proof");
                    send(socket,TvProtocol.envelope(41,Wire.b().data(1,hash).build()));
                }catch(Exception e){throw new RuntimeException(e);}
            });
            link.beginPair();
            String invalid=String.format(Locale.ROOT,"%02XFA21",(hash[0]&255)^1);
            try{link.finishPair(invalid);throw new AssertionError("bad PIN was accepted");}catch(TvProtocol.InvalidPin expected){}
            pinned=link.finishPair(code);check(Arrays.equals(pinned,TlsLink.fingerprint(tv.cert)),"paired certificate fingerprint");
            link.close();mock.get(12,TimeUnit.SECONDS);
        }
        try(SSLServerSocket server=server(tv,TlsLink.fingerprint(phone.cert));TlsLink link=new TlsLink(phone,"127.0.0.1",server.getLocalPort())){
            Future<?> mock=pool.submit(()->{
                try(SSLSocket socket=(SSLSocket)server.accept()){
                    socket.setSoTimeout(8000);socket.startHandshake();
                    send(socket,Wire.one(1,Wire.b().number(1,623).data(2,Wire.b().string(1,"Mock TV").build()).build()));
                    Wire.Msg cfg=read(socket).msg(1);check(cfg.number(1)==103&&cfg.msg(2).number(3)==1,"feature negotiation");
                    send(socket,Wire.one(2,Wire.EMPTY));check(read(socket).msg(2).number(1)==103,"set active");
                    send(socket,Wire.one(8,Wire.b().number(1,12345).build()));check(read(socket).msg(9).number(1)==12345,"keepalive");
                    send(socket,Wire.one(20,Wire.b().data(1,Wire.b().number(1,42).number(2,1).build()).data(2,Wire.b().number(1,9).build()).build()));
                    Wire.Msg key=read(socket).msg(10);check(key.number(1)==23&&key.number(2)==3,"remote OK key");
                    Wire.Msg live=read(socket).msg(21);
                    Wire.Msg range=live.msg(3).msg(2);
                    check(live.number(1)==42&&live.number(2)==9&&range.number(1)==0&&range.number(2)==0&&range.string(3).equals("a"),"live insertion over TLS");
                    send(socket,Wire.one(22,Wire.b().data(2,Wire.b().number(1,10).string(2,"a").number(3,1).number(4,1).build()).build()));
                    Wire.Msg text=read(socket).msg(21);
                    check(text.number(1)==42&&text.number(2)==10,"IME counters refreshed by TV echo");
                    check(text.msg(3).msg(2).string(3).equals("hello विश्व"),"Unicode text payload");
                }catch(Exception e){throw new RuntimeException(e);}
            });
            link.connect(pinned,8000);TvProtocol.State state=new TvProtocol.State();
            for(int i=0;i<4;i++){byte[] response=state.handle(link.receive());if(response!=null)link.send(response);}
            check(state.active&&state.name.equals("Mock TV")&&state.features==103,"active state");
            link.send(TvProtocol.key(23,3));
            LiveEditor live=new LiveEditor();live.accept(state.ime);
            check(live.live()&&state.ime.show==1,"live field from TLS connection");
            live.change("a");link.send(state.liveEdit(live.next()));
            state.handle(link.receive());live.accept(state.ime);
            check(!live.busy()&&live.desired.equals("a"),"live edit confirmed over TLS");
            link.send(state.type("hello विश्व",state.ime.epoch));
            link.close();mock.get(12,TimeUnit.SECONDS);
        }
        try(SSLServerSocket server=server(tv,null);TlsLink link=new TlsLink(phone,"127.0.0.1",server.getLocalPort())){
            Future<?> mock=pool.submit(()->{try(SSLSocket socket=(SSLSocket)server.accept()){socket.startHandshake();}catch(Exception expected){}});
            byte[] wrong=pinned.clone();wrong[0]^=1;boolean rejected=false;
            try{link.connect(wrong,3000);}catch(SSLException expected){rejected=true;}
            check(rejected,"reject unpaired certificate");link.close();mock.get(12,TimeUnit.SECONDS);
        }finally{pool.shutdownNow();}
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();byte[] payload=new byte[400];new Random(12).nextBytes(payload);Wire.writeFrame(buffer,payload);
        check(Arrays.equals(payload,Wire.readFrame(new ByteArrayInputStream(buffer.toByteArray()))),"multi-byte frame");
        try{Wire.readFrame(new ByteArrayInputStream(new byte[]{(byte)0xff}));throw new AssertionError("truncated frame accepted");}catch(IOException expected){}
        check(ConnectionProblem.describe(new SSLException("error:04000044:RSA routines")).contains("could not sign"),"concise RSA error");
        check(ConnectionProblem.describe(new SSLException("TV certificate mismatch")).contains("Pair again"),"certificate mismatch remains distinct");
        System.out.println("PASS: "+protocol+" generated/encrypted/reloaded identity, tamper rejection, mutual TLS, PIN negotiation, wrong PIN retry, certificate pinning, remote activation, ping, key injection, Unicode keyboard message and framing.");
    }
}
