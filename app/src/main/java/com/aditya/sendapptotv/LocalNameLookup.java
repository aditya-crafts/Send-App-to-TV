package com.aditya.sendapptotv;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import java.io.StringReader;

/** Read-only DIAL/UPnP description lookup. Never follows redirects or leaves the verified host. */
final class LocalNameLookup {
    private static final int MAX_BODY = 48 * 1024;
    private LocalNameLookup() { }

    static URI location(String packet, String sender) {
        if (packet == null || packet.length() > 8192 || !packet.startsWith("HTTP/1.1 200")) return null;
        for (String line : packet.split("\\r?\\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("location")) {
                return safeUri(line.substring(colon + 1).trim(), sender);
            }
        }
        return null;
    }

    static URI safeUri(String value, String sender) {
        try {
            URI uri = new URI(value);
            if (!"http".equalsIgnoreCase(uri.getScheme()) || !sender.equals(uri.getHost())
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null) return null;
            int port = uri.getPort();
            if (port == 0 || port > 65535 || port < -1 || uri.toASCIIString().length() > 2048) return null;
            return uri;
        } catch (Exception ignored) { return null; }
    }

    static String fetch(LanProbe.SocketFactory factory, String host, URI checked) {
        URI uri = safeUri(checked == null ? "" : checked.toASCIIString(), host);
        if (uri == null) return "";
        int port = uri.getPort() < 0 ? 80 : uri.getPort();
        String path = uri.getRawPath();
        if (path == null || path.isEmpty()) path = "/";
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
        if (!path.startsWith("/") || path.startsWith("//")) return "";
        try (Socket socket = factory.open()) {
            socket.connect(new InetSocketAddress(host, port), 850);
            socket.setSoTimeout(1100);
            String request = "GET " + path + " HTTP/1.1\r\nHost: " + host + ":" + port
                    + "\r\nAccept: application/xml, text/xml\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String status = line(in);
            if (!status.matches("HTTP/1\\.[01] 200(?: .*)?")) return "";
            boolean chunks = false;
            int length = -1;
            for (int i = 0; i < 48; i++) {
                String header = line(in);
                if (header.isEmpty()) break;
                String low = header.toLowerCase(Locale.ROOT);
                if (low.startsWith("content-length:")) length = Integer.parseInt(header.substring(15).trim());
                if (low.startsWith("transfer-encoding:")) chunks = low.substring(18).trim().equals("chunked");
                if (i == 47) return "";
            }
            if (length > MAX_BODY || length < -1) return "";
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (chunks) {
                while (body.size() <= MAX_BODY) {
                    String count = line(in).split(";", 2)[0].trim();
                    int size = Integer.parseInt(count, 16);
                    if (size == 0) break;
                    if (size < 0 || size > MAX_BODY - body.size()) return "";
                    copy(in, body, size);
                    if (!line(in).isEmpty()) return "";
                }
            } else if (length >= 0) copy(in, body, length);
            else {
                byte[] buf = new byte[2048];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (body.size() + n > MAX_BODY) return "";
                    body.write(buf, 0, n);
                }
            }
            return parseDescription(body.toByteArray());
        } catch (Exception ignored) { return ""; }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (out.size() < 4096) {
            int b = in.read();
            if (b < 0) throw new IOException("Unexpected EOF");
            if (b == '\n') {
                String s = new String(out.toByteArray(), StandardCharsets.US_ASCII);
                return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
            }
            out.write(b);
        }
        throw new IOException("Header too large");
    }

    private static void copy(InputStream in, ByteArrayOutputStream out, int size) throws IOException {
        byte[] buf = new byte[Math.min(2048, Math.max(1, size))];
        while (size > 0) {
            int n = in.read(buf, 0, Math.min(buf.length, size));
            if (n < 0) throw new IOException("Unexpected EOF");
            out.write(buf, 0, n);
            size -= n;
        }
    }

    static String parseDescription(byte[] body) {
        if (body == null || body.length == 0 || body.length > MAX_BODY) return "";
        String xml = new String(body, StandardCharsets.UTF_8);
        if (xml.contains("\0") || xml.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")
                || xml.toUpperCase(Locale.ROOT).contains("<!ENTITY")) return "";
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            Element root = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
            NodeList devices = root.getElementsByTagNameNS("*", "device");
            if (devices.getLength() == 0) return "";
            Element device = (Element) devices.item(0);
            return DeviceNames.first(tag(device, "friendlyName"), tag(device, "modelName"));
        } catch (Exception ignored) { return ""; }
    }

    private static String tag(Element element, String name) {
        NodeList nodes = element.getElementsByTagNameNS("*", name);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent();
    }
}
