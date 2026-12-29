package com.aditya.sendapptotv.install;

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
    @Test public void selectsBaseFromRealManifest() throws Exception {
        File file=xapk("feature.apk",apk(pkg,"feature"),"main.apk",apk(pkg,""));
        try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(file)){
            assertEquals("main.apk",Xapk.chooseBase(z,java.util.Arrays.asList(z.getEntry("feature.apk"),z.getEntry("main.apk"))).getName());
        }
    }
    @Test public void rejectsUnrelatedObb() throws Exception {
        File file=xapk("base.apk",apk(pkg,""),"Android/obb/com.other.app/main.1.com.other.app.obb",data("bad"));
        try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(file)){
            assertThrows(IOException.class,()->Xapk.expansions(z,z.getEntry("base.apk")));
        }
    }
    @Test public void acceptsStandardObb() throws Exception {
        File file=xapk("base.apk",apk(pkg,""),"Android/obb/"+pkg+"/main.1."+pkg+".obb",data("data"));
        try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(file)){
            assertEquals(1,Xapk.expansions(z,z.getEntry("base.apk")).size());
        }
    }
    @Test public void binaryManifestParserReadsBaseAndSplit() throws Exception {
        ApkManifest base = ApkManifest.parse(axml(pkg, ""));
        ApkManifest split = ApkManifest.parse(axml(pkg, "config.en"));
        assertEquals(pkg, base.packageName);
        assertEquals("", base.split);
        assertEquals("config.en", split.split);
        assertThrows(IOException.class, () -> ApkManifest.parse(new byte[]{1,2,3}));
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

}
