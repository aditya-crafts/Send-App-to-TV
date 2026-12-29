package com.aditya.sendapptotv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Sender counterpart to the app's existing Send Files to TV-compatible receiver. */
final class WifiSendProtocol {
    interface Source {
        String name();
        long size();
        FileTimes times();
        InputStream open() throws IOException;
    }
    /** Milliseconds since Unix epoch, serialized as decimal JSON strings.
     * Use the known modification time for unavailable creation/access dates;
     * when no modification timestamp is available, use the selection time. */
    static final class FileTimes {
        final long modified, created, read;
        private FileTimes(long modified, long created, long read) {
            this.modified = modified; this.created = created; this.read = read;
        }
        static FileTimes resolve(long modified, long created, long read, long now) {
            long fallback = modified > 0 ? modified : Math.max(1, now);
            return new FileTimes(fallback, created > 0 ? created : fallback, read > 0 ? read : fallback);
        }
    }
    interface Observer {
        void checkCancelled() throws IOException;
        void progress(String file, int index, int count, long sent, long total) throws IOException;
        void awaitingAck() throws IOException;
    }
    private static final int CHUNK = 64 * 1024;

    static long total(List<? extends Source> files) throws IOException {
        if (files.isEmpty() || files.size() > ReceiveProtocol.MAX_FILES)
            throw new IOException("Choose between 1 and " + ReceiveProtocol.MAX_FILES + " files.");
        long total = 0;
        for (Source file : files) {
            ReceiveProtocol.filename(file.name());
            if (file.size() < 0) throw new IOException("Unknown file size: " + file.name());
            if (Long.MAX_VALUE - total < file.size()) throw new IOException("Transfer is too large.");
            total += file.size();
        }
        return total;
    }

    // JSON strings are used for the batch counts and byte sizes, matching the receiving app's wire format.
    static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i=0; i<value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 32) {
                out.append("\\u");
                String hex = Integer.toHexString(c);
                for (int n=hex.length(); n<4; n++) out.append('0');
                out.append(hex);
            } else out.append(c);
        }
        return out.append('"').toString();
    }

    private static void header(DataOutputStream out, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > ReceiveProtocol.MAX_METADATA) throw new IOException("Transfer metadata too large.");
        ReceiveProtocol.writeFrame(out, ReceiveProtocol.HEADER, bytes);
    }

    static String batchHeader(String sender,int count,long size) {
        return "{\"name\":" + quote(sender) + ",\"count\":\"" + count +
                "\",\"size\":\"" + size + "\"}";
    }

    static String fileHeader(String name,long size,FileTimes times) {
        return "{\"type\":\"file\",\"name\":" + quote(name) + ",\"size\":\"" + size +
                "\",\"directory\":false,\"last_modified\":\"" + times.modified +
                "\",\"created\":\"" + times.created + "\",\"last_read\":\"" + times.read + "\"}";
    }

    static void send(OutputStream destination, InputStream response, String sender,
                     List<? extends Source> files, Observer observer) throws IOException {
        long total=total(files), sent=0;
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(destination,CHUNK));
        DataInputStream in = new DataInputStream(new BufferedInputStream(response));
        observer.checkCancelled();
        header(out,batchHeader(sender,files.size(),total));
        byte[] buffer = new byte[CHUNK];
        for (int i=0; i<files.size(); i++) {
            Source file=files.get(i);
            observer.checkCancelled();
            // Open before announcing the item; a missing source fails without sending an empty file.
            try (InputStream input=file.open()) {
                long remaining=file.size();
                header(out,fileHeader(file.name(),remaining,file.times()));
                observer.progress(file.name(),i+1,files.size(),sent,total);
                while (remaining>0) {
                    observer.checkCancelled();
                    int n=input.read(buffer,0,(int)Math.min(buffer.length,remaining));
                    if (n<0) throw new EOFException("File changed or is incomplete: "+file.name());
                    if (n==0) {
                        int b=input.read();
                        if(b<0) throw new EOFException("File changed or is incomplete: "+file.name());
                        buffer[0]=(byte)b; n=1;
                    }
                    out.writeInt(Integer.reverseBytes(n+1));
                    out.writeByte(ReceiveProtocol.DATA);
                    out.write(buffer,0,n);
                    out.flush();
                    remaining-=n; sent+=n;
                    observer.progress(file.name(),i+1,files.size(),sent,total);
                }
                if(input.read()!=-1) throw new IOException("File grew while sending: "+file.name());
                observer.checkCancelled();
            }
        }
        out.flush();
        observer.awaitingAck();
        observer.checkCancelled();
        ReceiveProtocol.Frame reply = ReceiveProtocol.frame(in);
        if (reply.type==ReceiveProtocol.OK && reply.bytes==0) return;
        if (reply.type==ReceiveProtocol.ERROR && reply.bytes<=ReceiveProtocol.MAX_METADATA) {
            byte[] bytes=new byte[reply.bytes]; in.readFully(bytes);
            String detail=new String(bytes,StandardCharsets.UTF_8)
                    .replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").trim();
            if(detail.length()>200) detail=detail.substring(0,200);
            throw new IOException("Receiver rejected transfer"+(detail.isEmpty()?".":": "+detail));
        }
        throw new IOException("Unexpected receiver response. Check the destination before retrying.");
    }
    private WifiSendProtocol() {}
}
