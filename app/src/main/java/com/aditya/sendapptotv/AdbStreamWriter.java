package com.aditya.sendapptotv;

import java.io.*;
import java.util.Arrays;
import java.util.function.LongConsumer;

/** Sends exactly the declared input size using full packets even from a short-reading ZIP stream. */
final class AdbStreamWriter {
    interface Sink {void write(byte[] bytes,boolean last) throws IOException;}
    static void transfer(InputStream source,long size,int limit,Sink sink,LongConsumer progress)throws IOException{
        if(size<0||limit<1||limit>AdbPayload.MAX)throw new IOException("Invalid transfer size.");
        byte[] block=new byte[limit];long sent=0;
        while(sent<size){
            int target=(int)Math.min(block.length,size-sent),filled=0;
            while(filled<target){
                int n=source.read(block,filled,target-filled);
                if(n<0)throw new EOFException("File changed during transfer.");
                if(n==0){int one=source.read();if(one<0)throw new EOFException("File changed during transfer.");block[filled++]=(byte)one;}
                else filled+=n;
            }
            sink.write(filled==block.length?block:Arrays.copyOf(block,filled),sent+filled==size);
            sent+=filled;progress.accept(sent);
        }
        if(source.read()!=-1)throw new IOException("File grew during transfer.");
    }
    private AdbStreamWriter(){}
}
