package com.aditya.sendapptotv.install;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Minimal bounded parser for package and split attributes in Android's binary manifest. */
final class ApkManifest {
    final String packageName, split;
    private ApkManifest(String name, String split) { packageName = name; this.split = split; }
    private static final int LIMIT = 1024 * 1024;

    static ApkManifest read(ZipFile outer, ZipEntry apk) throws IOException {
        // Stream the nested APK. No extracted files or archive-supplied paths touch the phone.
        try (InputStream raw = outer.getInputStream(apk); ZipInputStream zip = new ZipInputStream(raw)) {
            long skipped = 0;
            byte[] buf = new byte[32 * 1024];
            for (int i = 0; i < 4096; i++) {
                ZipEntry entry = zip.getNextEntry();
                if (entry == null) break;
                boolean manifest = "AndroidManifest.xml".equals(entry.getName());
                ByteArrayOutputStream data = manifest ? new ByteArrayOutputStream() : null;
                int n;
                while ((n = zip.read(buf)) != -1) {
                    if (manifest) {
                        if (data.size() + n > LIMIT) throw new IOException("APK manifest is too large.");
                        data.write(buf, 0, n);
                    } else if ((skipped += n) > 128L * 1024 * 1024) {
                        throw new IOException("Cannot safely locate APK manifest.");
                    }
                }
                if (manifest) return parse(data.toByteArray());
            }
        }
        throw new IOException("APK has no readable AndroidManifest.xml.");
    }

    static boolean validPackage(String name) {
        return name != null && name.length() <= 200
                && name.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    }

    static ApkManifest parse(byte[] xml) throws IOException {
        try {
            ByteBuffer b = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
            int end = i32(b, 4);
            if (u16(b, 0) != 3 || end > xml.length || end < 8) throw new IOException("Invalid binary APK manifest.");
            Pool strings = null;
            for (int pos = u16(b, 2); pos + 8 <= end;) {
                int type = u16(b, pos), header = u16(b, pos + 2), size = i32(b, pos + 4);
                if (header < 8 || size < header || size > end - pos) throw new IOException("Invalid APK manifest chunk.");
                if (type == 1) strings = new Pool(b, pos, header, size);
                if (type == 0x0102 && strings != null) {
                    int ext = pos + header;
                    if (ext + 20 > pos + size) throw new IOException("Invalid APK manifest element.");
                    if ("manifest".equals(strings.get(i32(b, ext + 4)))) {
                        int start = ext + u16(b, ext + 8), stride = u16(b, ext + 10), count = u16(b, ext + 12);
                        if (stride < 20 || count > 4096 || start < ext + 20
                                || (long) start + (long) stride * count > pos + size)
                            throw new IOException("Invalid APK attributes.");
                        String name = "", split = "";
                        for (int i = 0; i < count; i++) {
                            int attr = start + i * stride;
                            if (i32(b, attr) != -1) continue; // package/split are unqualified
                            String key = strings.get(i32(b, attr + 4));
                            int raw = i32(b, attr + 8);
                            String value = raw >= 0 ? strings.get(raw)
                                    : (b.get(attr + 15) & 255) == 3 ? strings.get(i32(b, attr + 16)) : "";
                            if ("package".equals(key)) name = value;
                            if ("split".equals(key)) split = value;
                        }
                        if (!validPackage(name)) throw new IOException("Invalid APK package name.");
                        return new ApkManifest(name, split);
                    }
                }
                pos += size;
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            throw new IOException("Invalid binary APK manifest.", malformed);
        }
        throw new IOException("Missing APK manifest package name.");
    }

    private static int u16(ByteBuffer b, int at) { return b.getShort(at) & 65535; }
    private static int i32(ByteBuffer b, int at) { return b.getInt(at); }

    private static final class Pool {
        final ByteBuffer b;
        final int pos, header, end, count, start;
        final boolean utf8;
        Pool(ByteBuffer b, int pos, int header, int size) throws IOException {
            this.b = b; this.pos = pos; this.header = header; end = pos + size;
            if (header < 28) throw new IOException("Invalid manifest string pool.");
            count = i32(b, pos + 8); start = pos + i32(b, pos + 20);
            utf8 = (i32(b, pos + 16) & 256) != 0;
            if (count < 0 || count > 65536 || (long) pos + header + 4L * count > end
                    || start < pos + header || start > end) throw new IOException("Invalid manifest string offsets.");
        }
        String get(int index) throws IOException {
            if (index < 0 || index >= count) return "";
            long offset = (long) start + i32(b, pos + header + index * 4);
            if (offset < start || offset >= end) throw new IOException("Invalid manifest string.");
            int at = (int) offset;
            int[] p = new int[]{at};
            int len;
            if (utf8) {
                length8(p); // UTF-16 character count
                len = length8(p);
            } else {
                if (p[0] + 2 > end) throw new IOException("Truncated manifest string.");
                int v = u16(b, p[0]); p[0] += 2;
                if ((v & 32768) != 0) {
                    if (p[0] + 2 > end) throw new IOException("Truncated manifest string.");
                    v = ((v & 32767) << 16) | u16(b, p[0]); p[0] += 2;
                }
                if (v < 0 || v > LIMIT / 2) throw new IOException("Manifest string too large.");
                len = v * 2;
            }
            if (len < 0 || len > LIMIT || len > end - p[0]) throw new IOException("Invalid manifest string length.");
            byte[] value = new byte[len];
            ByteBuffer copy = b.duplicate(); copy.position(p[0]); copy.get(value);
            return new String(value, utf8 ? StandardCharsets.UTF_8 : StandardCharsets.UTF_16LE);
        }
        int length8(int[] at) throws IOException {
            if (at[0] >= end) throw new IOException("Truncated manifest string.");
            int v = b.get(at[0]++) & 255;
            if ((v & 128) != 0) {
                if (at[0] >= end) throw new IOException("Truncated manifest string.");
                v = ((v & 127) << 8) | (b.get(at[0]++) & 255);
            }
            return v;
        }
    }
}
