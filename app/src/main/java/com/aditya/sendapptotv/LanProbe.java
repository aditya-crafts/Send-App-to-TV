package com.aditya.sendapptotv;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bounded IPv4 candidate selection and an unauthenticated ADB protocol probe. */
final class LanProbe {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541;
    static final int PORT = 5555;

    static long number(String ip) {
        long n = 0;
        for (String part : new Endpoint(ip, "5555").ip.split("\\.")) {
            n = (n << 8) | Integer.parseInt(part);
        }
        return n;
    }

    static String address(long n) {
        return ((n >>> 24) & 255) + "." + ((n >>> 16) & 255) + "."
                + ((n >>> 8) & 255) + "." + (n & 255);
    }

    static boolean sameSubnet(String a, String b, int prefix) {
        if (prefix < 1 || prefix > 32) return false;
        long mask = (0xffffffffL << (32 - prefix)) & 0xffffffffL;
        return (number(a) & mask) == (number(b) & mask);
    }

    /** For broad networks, restrict automatic scanning to the phone's /24. */
    static List<String> candidates(String ownIp, int prefix) {
        List<String> result = new ArrayList<>();
        if (prefix < 1 || prefix >= 31) return result;
        int bits = Math.max(24, prefix);
        long own = number(ownIp);
        long mask = (0xffffffffL << (32 - bits)) & 0xffffffffL;
        long first = own & mask, last = first | (0xffffffffL ^ mask);
        for (long ip = first + 1; ip < last; ip++) {
            if (ip != own) result.add(address(ip));
        }
        return result;
    }

    @FunctionalInterface interface SocketFactory { Socket open() throws IOException; }

    static final class Reply {
        final String model;
        Reply(String model) { this.model = model; }
    }

    static boolean isClassicAdb(SocketFactory factory, Endpoint endpoint, int timeout) {
        return inspect(factory, endpoint, timeout) != null;
    }

    /** Sends only CNXN; never sends an RSA signature/key, opens a shell or triggers approval. */
    static Reply inspect(SocketFactory factory, Endpoint endpoint, int timeout) {
        try (Socket socket = factory.open()) {
            socket.connect(new InetSocketAddress(endpoint.ip, endpoint.port), timeout);
            socket.setSoTimeout(timeout);
            byte[] hello = "host::\0".getBytes(StandardCharsets.US_ASCII);
            int sum = 0;
            for (byte b : hello) sum += b & 255;
            ByteBuffer packet = ByteBuffer.allocate(24 + hello.length).order(ByteOrder.LITTLE_ENDIAN);
            packet.putInt(CNXN).putInt(0x01000000).putInt(4096).putInt(hello.length)
                    .putInt(sum).putInt(~CNXN).put(hello);
            socket.getOutputStream().write(packet.array());
            DataInputStream in = new DataInputStream(socket.getInputStream());
            byte[] header = new byte[24];
            in.readFully(header);
            ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            int command = h.getInt(), arg = h.getInt(), second = h.getInt(), length = h.getInt();
            h.getInt();
            int magic = h.getInt();
            if (magic != ~command || length < 0 || length > 4096) return null;
            if (command == AUTH && (arg != 1 || length != 20)) return null;
            if (command == CNXN && (arg < 0x01000000 || second <= 0 || length == 0)) return null;
            if (command != AUTH && command != CNXN) return null;
            byte[] data = new byte[length];
            in.readFully(data);
            return new Reply(command == CNXN ? DeviceNames.bannerName(data) : "");
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }
}
