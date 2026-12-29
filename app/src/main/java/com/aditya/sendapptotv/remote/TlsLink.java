package com.aditya.sendapptotv.remote;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javax.net.ssl.*;

/** TLS link; a TV certificate is trusted for regular use only after PIN pairing. */
final class TlsLink implements Closeable {
    static final class Identity {
        final PrivateKey key;final X509Certificate cert;
        Identity(PrivateKey k,X509Certificate c){key=k;cert=c;}
        X509ExtendedKeyManager manager(){return new X509ExtendedKeyManager(){
            private final String alias="tvremote";
            @Override public String[] getClientAliases(String keyType,java.security.Principal[] issuers){return new String[]{alias};}
            @Override public String chooseClientAlias(String[] kt,java.security.Principal[] i,Socket s){return alias;}
            @Override public String chooseEngineClientAlias(String[] kt,java.security.Principal[] i,SSLEngine e){return alias;}
            @Override public String[] getServerAliases(String kt,java.security.Principal[] i){return new String[]{alias};}
            @Override public String chooseServerAlias(String kt,java.security.Principal[] i,Socket s){return alias;}
            @Override public String chooseEngineServerAlias(String kt,java.security.Principal[] i,SSLEngine e){return alias;}
            @Override public X509Certificate[] getCertificateChain(String a){return alias.equals(a)?new X509Certificate[]{cert}:null;}
            @Override public PrivateKey getPrivateKey(String a){return alias.equals(a)?key:null;}
        };}
    }
    static byte[] fingerprint(X509Certificate cert)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());}
    static X509TrustManager trust(byte[] pin){return new X509TrustManager(){
        @Override public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
        @Override public void checkClientTrusted(X509Certificate[] chain,String auth)throws CertificateException{verify(chain);}
        @Override public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{verify(chain);}
        void verify(X509Certificate[] chain)throws CertificateException{
            if(chain==null||chain.length==0||!(chain[0].getPublicKey() instanceof RSAPublicKey))throw new CertificateException("TV did not provide an RSA certificate");
            if(pin!=null)try{if(!MessageDigest.isEqual(pin,fingerprint(chain[0])))throw new CertificateException("TV certificate changed. Pair again to confirm its identity.");}
            catch(GeneralSecurityException e){throw new CertificateException("TV certificate mismatch",e);}
        }
    };}
    static SSLContext context(Identity identity,byte[] pin)throws GeneralSecurityException{
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(new KeyManager[]{identity.manager()},new TrustManager[]{trust(pin)},new SecureRandom());return ctx;
    }
    private volatile Socket raw;
    private volatile SSLSocket tls;
    private volatile boolean closed;
    private InputStream input;
    private OutputStream output;
    final Identity identity;
    final String host;final int port;
    TlsLink(Identity identity,String host,int port){this.identity=identity;this.host=host;this.port=port;}
    void connect(byte[] pin,int timeout)throws Exception{
        if(closed)throw new IOException("Cancelled");
        Socket socket=new Socket();raw=socket;
        if(closed){socket.close();throw new IOException("Cancelled");}
        socket.connect(new InetSocketAddress(host,port),5000);socket.setSoTimeout(timeout);socket.setTcpNoDelay(true);
        SSLSocket secure=(SSLSocket)context(identity,pin).getSocketFactory().createSocket(socket,host,port,true);
        tls=secure;if(closed){secure.close();throw new IOException("Cancelled");}
        List<String> enabled=new ArrayList<>();for(String version:secure.getSupportedProtocols())if(version.equals("TLSv1.2")||version.equals("TLSv1.3"))enabled.add(version);
        secure.setEnabledProtocols(enabled.toArray(new String[0]));
        secure.setSoTimeout(timeout);secure.startHandshake();input=secure.getInputStream();output=secure.getOutputStream();
    }
    X509Certificate peer()throws Exception{return (X509Certificate)tls.getSession().getPeerCertificates()[0];}
    synchronized void send(byte[] data)throws IOException{if(closed||output==null)throw new IOException("Disconnected");Wire.writeFrame(output,data);}
    byte[] receive()throws IOException{return Wire.readFrame(input);}
    void beginPair()throws Exception{
        connect(null,20000);send(TvProtocol.request());TvProtocol.expect(input,11);
        send(TvProtocol.options());TvProtocol.expect(input,20);
        send(TvProtocol.configuration());TvProtocol.expect(input,31);
        tls.setSoTimeout(120000);
    }
    byte[] finishPair(String code)throws Exception{
        X509Certificate cert=peer();
        byte[] secret=TvProtocol.secret((RSAPublicKey)identity.cert.getPublicKey(),(RSAPublicKey)cert.getPublicKey(),code);
        send(TvProtocol.envelope(40,Wire.b().data(1,secret).build()));
        Wire.Msg ack=TvProtocol.expect(input,41);
        if(ack.has(1)&&!MessageDigest.isEqual(secret,ack.data(1)))throw new IOException("Pairing confirmation did not match the code.");
        return fingerprint(cert);
    }
    @Override public void close(){closed=true;Socket r=raw;if(r!=null)try{r.close();}catch(IOException ignored){}SSLSocket s=tls;if(s!=null)try{s.close();}catch(IOException ignored){}}
}
