package com.aditya.sendapptotv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * File-only interoperability with the NitroShare-style transport advertised by
 * Send Files to TV 1.2.2. Wire format: little-endian length (including type byte),
 * type byte, payload; UTF-8 JSON metadata; raw data frames; final empty ACK.
 */
final class ReceiveProtocol {
    static final String SERVICE_TYPE = "_nitroshare._tcp.";
    static final int PORT = 40818;
    static final int MAX_FRAME = 1024 * 1024, MAX_METADATA = 64 * 1024, MAX_FILES = 512;
    static final int OK = 0, ERROR = 1, HEADER = 2, DATA = 3;

    interface Decode {
        Map<String, String> metadata(String json) throws IOException;
    }
    interface Destination {
        long available() throws IOException;
        FileTarget open(String filename) throws IOException;
    }
    interface FileTarget extends Closeable {
        OutputStream stream();
        void commit() throws IOException;
        // close must discard any incomplete file.
    }
    interface Observer {
        void approve(String name, int count, long size) throws IOException;
        void progress(String name, int index, int count, long bytes, long total);
        void saved(String file);
    }

    static final class Frame {
        final int type, bytes;
        Frame(int type, int bytes) { this.type = type; this.bytes = bytes; }
    }
    static Frame frame(DataInputStream in) throws IOException {
        int len = Integer.reverseBytes(in.readInt());
        if (len < 1 || len > MAX_FRAME + 1) throw new IOException("Invalid packet length");
        return new Frame(in.readUnsignedByte(), len - 1);
    }
    static void writeFrame(DataOutputStream out, int type, byte[] data) throws IOException {
        out.writeInt(Integer.reverseBytes(data.length + 1));
        out.writeByte(type);
        out.write(data);
        out.flush();
    }
    private static Map<String, String> header(DataInputStream in, Decode decoder) throws IOException {
        Frame frame = frame(in);
        if (frame.type != HEADER || frame.bytes == 0 || frame.bytes > MAX_METADATA)
            throw new IOException("Unexpected transfer metadata");
        byte[] bytes = new byte[frame.bytes];
        in.readFully(bytes);
        return decoder.metadata(new String(bytes, StandardCharsets.UTF_8));
    }
    private static long number(Map<String, String> data, String key) throws IOException {
        try {
            long n = Long.parseLong(data.get(key));
            if (n < 0) throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid " + key);
        }
    }
    static String filename(String name) throws IOException {
        if (name == null || name.trim().isEmpty() || name.equals(".") || name.equals("..")
                || name.startsWith(".") || name.getBytes(StandardCharsets.UTF_8).length > 220)
            throw new IOException("Invalid file name");
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT)
                throw new IOException("Unsafe file name");
        }
        return name;
    }

    static void receive(InputStream source, OutputStream destination, Decode decoder,
                        Destination storage, Observer observer) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(source));
        DataOutputStream out = new DataOutputStream(destination);
        try {
            Map<String, String> batch = header(in, decoder);
            long countValue = number(batch, "count"), total = number(batch, "size");
            if (countValue < 1 || countValue > MAX_FILES) throw new IOException("Unsupported file count");
            if (total > storage.available()) throw new IOException("Not enough free space");
            int count = (int) countValue;
            String name = batch.get("name");
            observer.approve(name == null ? "TV" : name, count, total);
            byte[] buffer = new byte[65536];
            long completed = 0;
            for (int index = 1; index <= count; index++) {
                Map<String, String> item = header(in, decoder);
                String type = item.get("type");
                if ((type != null && !"file".equals(type)) || "true".equalsIgnoreCase(item.get("directory")))
                    throw new IOException("Only individual files are supported");
                String file = filename(item.get("name"));
                long length = number(item, "size");
                if (length > total - completed || length > storage.available())
                    throw new IOException("Invalid file size or insufficient space");
                try (FileTarget target = storage.open(file)) {
                    OutputStream output = target.stream();
                    long remaining = length;
                    observer.progress(file, index, count, completed, total);
                    while (remaining > 0) {
                        Frame frame = frame(in);
                        if (frame.type != DATA || frame.bytes <= 0 || frame.bytes > remaining)
                            throw new IOException("Unexpected file data");
                        for (int left = frame.bytes; left > 0;) {
                            int n = Math.min(buffer.length, left);
                            in.readFully(buffer, 0, n);
                            output.write(buffer, 0, n);
                            left -= n;
                            remaining -= n;
                            observer.progress(file, index, count, completed + length - remaining, total);
                        }
                    }
                    if (index == count && completed + length != total)
                        throw new IOException("Transfer size mismatch");
                    target.commit();
                }
                completed += length;
                observer.saved(file);
            }
            writeFrame(out, OK, new byte[0]);
        } catch (IOException | RuntimeException error) {
            try {
                writeFrame(out, ERROR, "Transfer refused or interrupted".getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {}
            if (error instanceof IOException) throw (IOException) error;
            throw new IOException("Could not receive this transfer", error);
        }
    }
}
