package dev.droptv.install;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

public class XapkTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final String pkg = "com.example.tv";
    private final Tv tv = new Tv();

    @Test public void packageNamedApkInstallsWithoutBaseApkFilename() throws Exception {
        byte[] base = apk(pkg, "");
        File archive = xapk(pkg + ".apk", base, "manifest.json", data("{}"));
        install(archive);
        assertEquals(1, tv.uploads.size());
        assertArrayEquals(base, tv.uploads.get(0));
        assertTrue(tv.commands.contains("pm install-commit 42"));
    }

    @Test public void splitXapkPicksTvAbiAndDpi() throws Exception {
        byte[] base = apk(pkg, "");
        File archive = xapk(pkg + ".apk", base, "config.arm64_v8a.apk", data("arm64"),
                "config.x86.apk", data("x86"), "config.tvdpi.apk", data("tv"),
                "config.xhdpi.apk", data("xhdpi"), "config.en.apk", data("en"));
        install(archive);
        assertEquals(4, tv.uploads.size());
        assertArrayEquals(base, tv.uploads.get(0));
        assertArrayEquals(data("en"), tv.uploads.get(1));
        assertArrayEquals(data("arm64"), tv.uploads.get(2));
        assertArrayEquals(data("tv"), tv.uploads.get(3));
    }

    @Test public void standardObbIsCopiedOnlyAfterSuccessfulApkCommit() throws Exception {
        File archive = xapk(pkg + ".apk", apk(pkg, ""),
                "Android/obb/" + pkg + "/main.123." + pkg + ".obb", data("obb data"));
        install(archive);
        assertEquals(2, tv.uploads.size());
        assertArrayEquals(data("obb data"), tv.uploads.get(1));
        int committed = tv.commands.indexOf("pm install-commit 42");
        int mkdir = tv.commands.indexOf("mkdir -p /sdcard/Android/obb/" + pkg + " && echo OK");
        assertTrue(committed >= 0 && mkdir > committed);
        assertTrue(tv.commands.stream().anyMatch(c -> c.contains("mv -f") &&
                c.contains("/sdcard/Android/obb/" + pkg + "/main.123." + pkg + ".obb")));
    }

    @Test public void unrelatedOrUnsafeObbPathsAreRejectedBeforeInstall() throws Exception {
        byte[] apk = apk(pkg, "");
        for (String path : new String[]{"Android/obb/com.other.app/main.123.com.other.app.obb",
                "Android/obb/" + pkg + "/main.123.other." + pkg + ".obb",
                "Android/obb/" + pkg + "/../main.123." + pkg + ".obb"}) {
            assertThrows(IOException.class, () -> install(xapk(pkg + ".apk", apk, path, data("bad"))));
        }
        assertTrue(tv.commands.isEmpty());
        assertTrue(tv.uploads.isEmpty());
    }

    @Test public void ambiguousBaseNamesAreResolvedFromBinaryManifest() throws Exception {
        byte[] base = apk(pkg, ""), feature = apk(pkg, "feature");
        install(xapk("feature.apk", feature, "app.apk", base));
        assertArrayEquals(base, tv.uploads.get(0));
        assertArrayEquals(feature, tv.uploads.get(1));
    }

    @Test public void reportsObbPermissionFailureWithoutReplayingApkCommit() throws Exception {
        tv.denyObb = true;
        IOException e = assertThrows(IOException.class, () -> install(xapk(
                "base.apk", apk(pkg, ""), "Android/obb/" + pkg + "/main.123." + pkg + ".obb", data("data"))));
        assertTrue(e.getMessage().contains("App installed"));
        assertEquals(1, tv.commands.stream().filter(c -> c.startsWith("pm install-commit")).count());
    }

    @Test public void binaryManifestParserReadsBaseAndSplit() throws Exception {
        ApkManifest base = ApkManifest.parse(axml(pkg, ""));
        ApkManifest split = ApkManifest.parse(axml(pkg, "config.en"));
        assertEquals(pkg, base.packageName);
        assertEquals("", base.split);
        assertEquals("config.en", split.split);
        assertThrows(IOException.class, () -> ApkManifest.parse(new byte[]{1,2,3}));
    }

    private void install(File archive) throws IOException {
        Installer.install(archive, Installer.Format.XAPK, tv, (stage, sent, total) -> {});
    }

    private File xapk(Object... pairs) throws IOException {
        File file = folder.newFile();
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(file))) {
            for (int i = 0; i < pairs.length; i += 2) {
                out.putNextEntry(new ZipEntry((String) pairs[i]));
                out.write((byte[]) pairs[i+1]);
                out.closeEntry();
            }
        }
        return file;
    }

    private static byte[] data(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private static byte[] apk(String pkg, String split) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            out.write(axml(pkg, split));
            out.closeEntry();
        }
        return bytes.toByteArray();
    }

    // Construct the actual binary Android XML chunk layout, including typed string attributes.
    private static byte[] axml(String pkg, String split) {
        String[] strings = new String[]{"manifest", "package", pkg, "split", split};
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        int[] offsets = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            byte[] bytes = data(strings[i]);
            offsets[i] = text.size();
            text.write(strings[i].length()); text.write(bytes.length);
            text.write(bytes, 0, bytes.length); text.write(0);
        }
        int n = 28 + 4 * strings.length + text.size();
        int poolSize = (n + 3) & ~3;
        int count = split.isEmpty() ? 1 : 2, elementSize = 36 + count * 20;
        ByteBuffer b = ByteBuffer.allocate(8 + poolSize + elementSize).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short)3).putShort((short)8).putInt(b.capacity());
        b.putShort((short)1).putShort((short)28).putInt(poolSize).putInt(strings.length).putInt(0)
                .putInt(256).putInt(28 + 4 * strings.length).putInt(0);
        for (int offset : offsets) b.putInt(offset);
        b.put(text.toByteArray()); b.position(8 + poolSize);
        b.putShort((short)0x0102).putShort((short)16).putInt(elementSize).putInt(1).putInt(-1);
        b.putInt(-1).putInt(0).putShort((short)20).putShort((short)20).putShort((short)count)
                .putShort((short)0).putShort((short)0).putShort((short)0);
        attr(b, 1, 2);
        if (count == 2) attr(b, 3, 4);
        return b.array();
    }

    private static void attr(ByteBuffer b, int key, int value) {
        b.putInt(-1).putInt(key).putInt(value).putShort((short)8).put((byte)0).put((byte)3).putInt(value);
    }

    private static final class Tv implements Installer.Device {
        final List<String> commands = new ArrayList<>();
        final List<byte[]> uploads = new ArrayList<>();
        boolean denyObb;
        @Override public String shell(String command) {
            commands.add(command);
            if (command.equals("getprop ro.product.cpu.abilist")) return "arm64-v8a,armeabi-v7a";
            if (command.equals("wm density")) return "Physical density: 213";
            if (command.startsWith("pm install-create ")) return "Success: created install session [42]";
            if (command.startsWith("pm install-write ") || command.startsWith("pm install-commit ")) return "Success";
            if (command.startsWith("rm -f ")) return "";
            if (command.startsWith("mkdir -p /sdcard/Android/obb/")) return denyObb ? "Permission denied" : "OK";
            if (command.startsWith("[ \"$(stat -c %s ")) return "OK";
            throw new AssertionError(command);
        }
        @Override public void push(InputStream source, String path, LongConsumer progress) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024]; int n;
            while ((n = source.read(buf)) != -1) { out.write(buf, 0, n); progress.accept(out.size()); }
            uploads.add(out.toByteArray());
        }
    }
}
