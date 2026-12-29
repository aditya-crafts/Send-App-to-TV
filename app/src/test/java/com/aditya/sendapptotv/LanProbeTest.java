package com.aditya.sendapptotv;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import static org.junit.Assert.*;

public class LanProbeTest {
    private static final int AUTH = 0x48545541, CNXN = 0x4e584e43, STLS = 0x534c5453;

    @Test public void scanRangeMatchesSubnetAndExcludesPhoneAndBroadcast() {
        List<String> addresses = LanProbe.candidates("192.168.50.19", 28);
        assertEquals(13, addresses.size());
        assertTrue(addresses.contains("192.168.50.17"));
        assertTrue(addresses.contains("192.168.50.30"));
        assertFalse(addresses.contains("192.168.50.16"));
        assertFalse(addresses.contains("192.168.50.19"));
        assertFalse(addresses.contains("192.168.50.31"));
        assertFalse(addresses.contains("192.168.50.15"));
    }

    @Test public void broadNetworkIsBoundedAndMdnsChecksActualSubnet() {
        List<String> addresses = LanProbe.candidates("192.168.50.19", 16);
        assertEquals(253, addresses.size());
        assertFalse(addresses.contains("192.168.51.1"));
        assertTrue(LanProbe.sameSubnet("192.168.50.19", "192.168.51.1", 16));
        assertFalse(LanProbe.sameSubnet("192.168.50.19", "192.169.50.1", 16));
        assertTrue(LanProbe.candidates("192.168.50.19", 32).isEmpty());
    }

    @Test public void discoversAuthenticatedAndUnauthenticatedClassicAdb() {
        FakeSocket auth = new FakeSocket(packet(AUTH, 1, 0, new byte[20]));
        assertTrue(probe(auth));
        assertTrue(auth.closed);
        FakeSocket open = new FakeSocket(packet(CNXN, 0x01000001, 4096, new byte[]{1,2,3}));
        assertTrue(probe(open));
        // Only a single CNXN packet is emitted; no key or signature that could trigger approval.
        ByteBuffer sent = ByteBuffer.wrap(auth.out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(CNXN, sent.getInt());
        assertEquals(31, auth.out.size());
        assertEquals(31, open.out.size());
    }

    @Test public void excludesTlsPairingAndNonAdbAndInvalidAuth() {
        assertFalse(probe(new FakeSocket(packet(STLS, 0, 0, new byte[0]))));
        assertFalse(probe(new FakeSocket("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n".getBytes())));
        assertFalse(probe(new FakeSocket(packet(AUTH, 2, 0, new byte[20]))));
        assertFalse(probe(new FakeSocket(packet(AUTH, 1, 0, new byte[19]))));
        byte[] broken = packet(AUTH, 1, 0, new byte[20]);
        broken[20] ^= 1;
        assertFalse(probe(new FakeSocket(broken)));
        assertFalse(probe(new FakeSocket(new byte[5])));
    }

    private static boolean probe(FakeSocket socket) {
        return LanProbe.isClassicAdb(() -> socket, new Endpoint("192.168.50.7", "5555"), 500);
    }

    private static byte[] packet(int command, int a, int b, byte[] body) {
        return ByteBuffer.allocate(24 + body.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(command).putInt(a).putInt(b).putInt(body.length).putInt(0)
                .putInt(~command).put(body).array();
    }

    private static final class FakeSocket extends Socket {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final InputStream in;
        boolean closed;
        FakeSocket(byte[] reply) { in = new ByteArrayInputStream(reply); }
        @Override public void connect(SocketAddress address, int timeout) { }
        @Override public void setSoTimeout(int timeout) { }
        @Override public InputStream getInputStream() { return in; }
        @Override public OutputStream getOutputStream() { return out; }
        @Override public void close() { closed = true; }
    }
}
