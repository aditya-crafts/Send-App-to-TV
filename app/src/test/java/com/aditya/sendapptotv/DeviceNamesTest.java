package com.aditya.sendapptotv;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class DeviceNamesTest {
    @Test public void rawAdbNamesNeverBecomeFriendlyLabels() {
        assertEquals("", DeviceNames.clean("adb-B0HSTBYT502531541605"));
        assertEquals("", DeviceNames.clean("adb-21829106100360250"));
        assertEquals("", DeviceNames.clean("21829106100360250"));
        assertEquals("adb-21829106100360250", DeviceNames.adbId("adb-21829106100360250"));
        assertEquals("Airtel IPXtreme", DeviceNames.clean("Airtel IPXtreme"));
        assertEquals("Airtel IPXtreme", DeviceNames.clean("Airtel\u202e IPXtreme"));
    }

    @Test public void exactIpJoinsBothDiscoveryOrdersAndSkipsNonAdbDevices() {
        DiscoveryCatalog catalog = new DiscoveryCatalog();
        Endpoint first = new Endpoint("192.168.50.161", "5555");
        Endpoint second = new Endpoint("192.168.50.138", "5555");
        catalog.advertise(first.ip, "Airtel IPXtreme", DeviceNames.REMOTE);
        catalog.advertise("192.168.50.99", "Unrelated speaker", DeviceNames.CAST_NAME);
        assertTrue(catalog.at(first.ip).isEmpty());
        catalog.confirm(first, "");
        catalog.confirm(second, "");
        catalog.identify(first, "adb-B0HSTBYT502531541605");
        catalog.identify(second, "adb-21829106100360250");
        catalog.advertise(second.ip, "Living room TV", DeviceNames.CAST_NAME);
        assertEquals("Airtel IPXtreme", catalog.name(first));
        assertEquals("Living room TV", catalog.name(second));
        assertEquals("adb-b0hstbyt502531541605", catalog.identity(first));
        assertEquals("adb-21829106100360250", catalog.identity(second));
        assertTrue(catalog.at("192.168.50.99").isEmpty());
        assertEquals(1, catalog.at(first.ip).size());
    }

    @Test public void realNamesBeatGenericAndRawFallbacks() {
        DeviceNames.Candidate name = DeviceNames.prefer(null, "Android TV", DeviceNames.REMOTE);
        name = DeviceNames.prefer(name, "Airtel IPXtreme", DeviceNames.DIAL);
        name = DeviceNames.prefer(name, "adb-1234567890", DeviceNames.REMOTE);
        name = DeviceNames.prefer(name, "Google TV", DeviceNames.REMOTE);
        assertEquals("Airtel IPXtreme", name.name);
        assertEquals("Living room TV", DeviceNames.first("ADB device", "Living room TV"));
        Map<String, byte[]> txt = new HashMap<>();
        txt.put("fn", "Living room TV".getBytes(StandardCharsets.UTF_8));
        assertEquals("Living room TV", DeviceNames.txt(txt, "fn", "name"));
    }

    @Test public void extractsModelOnlyIfAdbBannerContainsIt() {
        assertEquals("Airtel IPXtreme", DeviceNames.bannerName(
                "device::ro.product.name=ipxtreme;ro.product.model=Airtel IPXtreme;features=shell_v2;\0"
                .getBytes(StandardCharsets.UTF_8)));
        final byte[] banner = "device::ro.product.model=Living room TV;\0".getBytes(StandardCharsets.UTF_8);
        byte[] packet = ByteBuffer.allocate(24 + banner.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x4e584e43).putInt(0x01000001).putInt(4096).putInt(banner.length)
                .putInt(0).putInt(~0x4e584e43).put(banner).array();
        LanProbe.Reply reply = LanProbe.inspect(() -> new FakeSocket(packet),
                new Endpoint("192.168.50.3", "5555"), 500);
        assertNotNull(reply);
        assertEquals("Living room TV", reply.model);
    }

    @Test public void dialDescriptionsAreRestrictedToTheExactLocalSender() {
        String packet = "HTTP/1.1 200 OK\r\nLOCATION: http://192.168.50.161:8008/ssdp/device-desc.xml\r\n\r\n";
        assertNotNull(LocalNameLookup.location(packet, "192.168.50.161"));
        assertNull(LocalNameLookup.location(packet, "192.168.50.138"));
        assertNull(LocalNameLookup.safeUri("http://evil.example/device.xml", "192.168.50.161"));
        assertNull(LocalNameLookup.safeUri("http://192.168.50.161@evil.example/x", "192.168.50.161"));
        assertNull(LocalNameLookup.safeUri("https://192.168.50.161/x", "192.168.50.161"));
    }

    @Test public void readsFriendlyNameFromDescriptionAndRejectsExternalEntities() {
        String xml = "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><device><friendlyName>Airtel IPXtreme</friendlyName>"
                + "<modelName>Android TV</modelName></device></root>";
        assertEquals("Airtel IPXtreme", LocalNameLookup.parseDescription(xml.getBytes(StandardCharsets.UTF_8)));
        String bad = "<!DOCTYPE t [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><root><device><friendlyName>&x;</friendlyName></device></root>";
        assertEquals("", LocalNameLookup.parseDescription(bad.getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void localHttpReadsNamesAndDoesNotFollowRedirects() {
        String host = "192.168.50.161";
        URI uri = LocalNameLookup.safeUri("http://" + host + ":8008/ssdp/device-desc.xml", host);
        String xml = "<root><device><friendlyName>Airtel IPXtreme</friendlyName></device></root>";
        String http = "HTTP/1.1 200 OK\r\nContent-Length: " + xml.length() + "\r\n\r\n" + xml;
        FakeSocket socket = new FakeSocket(http.getBytes(StandardCharsets.UTF_8));
        assertEquals("Airtel IPXtreme", LocalNameLookup.fetch(() -> socket, host, uri));
        assertTrue(new String(socket.out.toByteArray(), StandardCharsets.US_ASCII).startsWith("GET /ssdp/device-desc.xml HTTP/1.1"));
        FakeSocket redirect = new FakeSocket("HTTP/1.1 302 Found\r\nLocation: http://public.example/\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        assertEquals("", LocalNameLookup.fetch(() -> redirect, host, uri));
    }

    private static final class FakeSocket extends Socket {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final InputStream in;
        FakeSocket(byte[] reply) { in = new ByteArrayInputStream(reply); }
        @Override public void connect(SocketAddress a, int timeout) { }
        @Override public void setSoTimeout(int timeout) { }
        @Override public InputStream getInputStream() { return in; }
        @Override public OutputStream getOutputStream() { return out; }
        @Override public void close() { }
    }
}
