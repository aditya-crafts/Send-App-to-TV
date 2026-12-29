package com.aditya.sendapptotv.remote;

import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.security.auth.x500.X500Principal;

/** A normal RSA key for TLS provider compatibility, sealed at rest by AndroidIdentity. */
final class ClientIdentity {
    private static final int MAGIC=0x54565232, MAX=16384;
    private static final byte[] SHA256_RSA={0x30,0x0d,0x06,0x09,0x2a,(byte)0x86,0x48,(byte)0x86,(byte)0xf7,0x0d,0x01,0x01,0x0b,0x05,0x00};
    private static byte[] join(byte[]... arrays)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(byte[] a:arrays)out.write(a);return out.toByteArray();
    }
    private static byte[] der(int tag,byte[] content)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(tag);
        if(content.length<128)out.write(content.length);
        else if(content.length<256){out.write(0x81);out.write(content.length);}
        else if(content.length<65536){out.write(0x82);out.write(content.length>>8);out.write(content.length);}
        else throw new IOException("Certificate field too large");
        out.write(content);return out.toByteArray();
    }
    private static byte[] seq(byte[]... fields)throws IOException{return der(0x30,join(fields));}
    private static byte[] number(BigInteger n)throws IOException{return der(2,n.toByteArray());}
    private static byte[] time(Date date)throws Exception{
        Calendar c=Calendar.getInstance(TimeZone.getTimeZone("UTC"));c.setTime(date);
        boolean utc=c.get(Calendar.YEAR)>=1950&&c.get(Calendar.YEAR)<2050;
        SimpleDateFormat f=new SimpleDateFormat(utc?"yyMMddHHmmss'Z'":"yyyyMMddHHmmss'Z'",Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));return der(utc?0x17:0x18,f.format(date).getBytes("US-ASCII"));
    }
    static TlsLink.Identity generate()throws Exception{
        SecureRandom random=new SecureRandom();
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048,random);KeyPair kp=gen.generateKeyPair();
        long now=System.currentTimeMillis();
        byte[] name=new X500Principal("CN=TVKeyboard-"+UUID.randomUUID()).getEncoded();
        byte[] validity=seq(time(new Date(now-86400000L)),time(new Date(now+15L*365*86400000L)));
        byte[] tbs=seq(der(0xa0,number(BigInteger.valueOf(2))),number(new BigInteger(120,random).add(BigInteger.ONE)),
            SHA256_RSA,name,validity,name,kp.getPublic().getEncoded());
        Signature signature=Signature.getInstance("SHA256withRSA");signature.initSign(kp.getPrivate(),random);signature.update(tbs);
        X509Certificate cert=certificate(seq(tbs,SHA256_RSA,der(3,join(new byte[]{0},signature.sign()))));
        cert.checkValidity();cert.verify(kp.getPublic());
        return new TlsLink.Identity(kp.getPrivate(),cert);
    }
    private static X509Certificate certificate(byte[] encoded)throws CertificateException{
        return (X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
    }
    private static void writeField(DataOutputStream out,byte[] data)throws IOException{
        if(data==null||data.length<1||data.length>MAX)throw new IOException("Invalid identity field");
        out.writeInt(data.length);out.write(data);
    }
    private static byte[] readField(DataInputStream in)throws IOException{
        int n=in.readInt();if(n<1||n>MAX)throw new IOException("Invalid identity field size");
        byte[] data=new byte[n];in.readFully(data);return data;
    }
    static byte[] encode(TlsLink.Identity id)throws Exception{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(buffer)){
            out.writeInt(MAGIC);writeField(out,id.key.getEncoded());writeField(out,id.cert.getEncoded());
        }
        return buffer.toByteArray();
    }
    static TlsLink.Identity decode(byte[] data)throws Exception{
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(data))){
            if(in.readInt()!=MAGIC)throw new IOException("Unknown identity format");
            PrivateKey key=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(readField(in)));
            X509Certificate cert=certificate(readField(in));
            if(in.read()!=-1||!(key instanceof RSAPrivateKey)||!(cert.getPublicKey() instanceof RSAPublicKey)
                ||!((RSAPrivateKey)key).getModulus().equals(((RSAPublicKey)cert.getPublicKey()).getModulus()))
                throw new GeneralSecurityException("Identity key and certificate do not match");
            cert.checkValidity();cert.verify(cert.getPublicKey());
            return new TlsLink.Identity(key,cert);
        }
    }
    static byte[] seal(TlsLink.Identity id,SecretKey key)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);
        byte[] iv=c.getIV();if(iv.length!=12)throw new GeneralSecurityException("Unexpected GCM IV size");
        byte[] plain=encode(id);
        try{return join(iv,c.doFinal(plain));}finally{Arrays.fill(plain,(byte)0);}
    }
    static TlsLink.Identity open(byte[] encrypted,SecretKey key)throws Exception{
        if(encrypted.length<29||encrypted.length>2*MAX+64)throw new IOException("Invalid encrypted identity");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,encrypted,0,12));
        byte[] plain=c.doFinal(encrypted,12,encrypted.length-12);
        try{return decode(plain);}finally{Arrays.fill(plain,(byte)0);}
    }
}
