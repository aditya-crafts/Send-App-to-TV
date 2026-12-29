package com.aditya.sendapptotv.remote;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The subset of the protobuf wire format needed by the TV protocol. */
final class Wire {
    static final int LIMIT=1024*1024;
    static final byte[] EMPTY=new byte[0];
    static final class Builder {
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        Builder number(int field,long n){writeVar(bytes,(long)field<<3);writeVar(bytes,n);return this;}
        Builder data(int field,byte[] b){writeVar(bytes,((long)field<<3)|2);writeVar(bytes,b.length);bytes.write(b,0,b.length);return this;}
        Builder string(int field,String s){return data(field,s.getBytes(StandardCharsets.UTF_8));}
        byte[] build(){return bytes.toByteArray();}
    }
    static Builder b(){return new Builder();}
    static final class Msg {
        final Map<Integer,Object> fields=new HashMap<>();
        boolean has(int i){return fields.containsKey(i);}
        boolean hasData(int i){return fields.get(i) instanceof byte[];}
        boolean hasNumber(int i){return fields.get(i) instanceof Long;}
        long number(int i){Object o=fields.get(i);return o instanceof Long?(Long)o:0;}
        byte[] data(int i){Object o=fields.get(i);return o instanceof byte[]?(byte[])o:EMPTY;}
        String string(int i){return new String(data(i),StandardCharsets.UTF_8);}
        Msg msg(int i)throws IOException{return parse(data(i));}
    }
    static Msg parse(byte[] raw)throws IOException{
        Msg m=new Msg();ByteArrayInputStream in=new ByteArrayInputStream(raw);
        while(in.available()>0){
            long tag=readVar(in);int num=(int)(tag>>>3),type=(int)(tag&7);
            if(num<=0||tag>0xffffffffL)throw new IOException("Bad protobuf tag");
            switch(type){
                case 0:m.fields.put(num,readVar(in));break;
                case 1:fully(in,8);break;
                case 2:long len=readVar(in);if(len<0||len>in.available())throw new IOException("Invalid message length");m.fields.put(num,fully(in,(int)len));break;
                case 5:fully(in,4);break;
                default:throw new IOException("Unsupported wire type");
            }
        }return m;
    }
    static byte[] one(int field,byte[] payload){return b().data(field,payload).build();}
    static void writeFrame(OutputStream out,byte[] message)throws IOException{
        if(message.length>LIMIT)throw new IOException("Oversized TV message");
        ByteArrayOutputStream h=new ByteArrayOutputStream();writeVar(h,message.length);out.write(h.toByteArray());out.write(message);out.flush();
    }
    static byte[] readFrame(InputStream in)throws IOException{
        long n=readVar(in);if(n<0||n>LIMIT)throw new IOException("Oversized TV message");return fully(in,(int)n);
    }
    static byte[] fully(InputStream in,int len)throws IOException{
        byte[] b=new byte[len];int p=0;
        while(p<len){int n=in.read(b,p,len-p);if(n<0)throw new EOFException("TV closed connection");if(n>0)p+=n;}
        return b;
    }
    static long readVar(InputStream in)throws IOException{
        long value=0;
        for(int i=0;i<10;i++){
            int x=in.read();if(x<0)throw new EOFException("TV closed connection");
            if(i==9&&(x&254)!=0)throw new IOException("Malformed varint");
            value|=(long)(x&127)<<(7*i);if((x&128)==0)return value;
        }throw new IOException("Malformed varint");
    }
    static void writeVar(ByteArrayOutputStream output,long n){
        while((n&~0x7fL)!=0){output.write((int)(n&0x7f)|0x80);n>>>=7;}output.write((int)n);
    }
}
