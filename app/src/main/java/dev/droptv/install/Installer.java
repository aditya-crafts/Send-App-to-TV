package dev.droptv.install;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/** Synchronous, for use on the same worker as the ADB connection. */
public final class Installer {
    public interface Device {
        String shell(String command) throws IOException;
        void push(InputStream source, String remotePath, LongConsumer onTotalBytesSent) throws IOException;
    }

    public interface Progress {
        void update(String stage, long sent, long total);
    }

    private static final Pattern SESSION = Pattern.compile(
            "(?m)^Success: created install session \\[([0-9]{1,10})\\]\\s*$");
    private static final Pattern SUCCESS = Pattern.compile("(?m)^Success(?::[^\\r\\n]*)?\\s*$");

    private Installer() {}

    public enum Format { APK, APKM, XAPK }

    public static void install(File local, boolean bundle, Device device, Progress progress)
            throws IOException {
        install(local, bundle ? Format.APKM : Format.APK, device, progress);
    }

    public static void install(File local, Format format, Device device, Progress progress)
            throws IOException {
        progress.update(format == Format.APK ? "Checking APK" : "Reading " + format.name(), 0, -1);
        if (format == Format.APK) {
            try (ZipFile apk = new ZipFile(local)) {
                if (apk.getEntry("AndroidManifest.xml") == null) {
                    throw new IOException("Invalid APK. AndroidManifest.xml is missing.");
                }
            } catch (ZipException e) {
                throw new IOException("Invalid APK. Check that the download is complete.", e);
            }
            Part apk = new Part(local.length(), -1, () -> new FileInputStream(local));
            installParts(Collections.singletonList(apk), device, progress);
            return;
        }

        try (ZipFile archive = new ZipFile(local)) {
            List<Part> parts = new ArrayList<>();
            List<ZipEntry> selected = Apkm.select(archive, device, format == Format.XAPK);
            List<Xapk.Expansion> expansions = format == Format.XAPK
                    ? Xapk.expansions(archive, selected.get(0)) : Collections.emptyList();
            for (ZipEntry entry : selected) {
                parts.add(new Part(entry.getSize(), entry.getCrc(), () -> archive.getInputStream(entry)));
            }
            installParts(parts, device, progress);
            if (!expansions.isEmpty()) copyExpansions(archive, expansions, device, progress);
        } catch (ZipException e) {
            throw new IOException("Can't open this " + format.name() + ". Use an unencrypted ZIP-format bundle.", e);
        }
    }

    private static void copyExpansions(ZipFile archive, List<Xapk.Expansion> expansions,
                                       Device device, Progress progress) throws IOException {
        long total = 0;
        for (Xapk.Expansion expansion : expansions) total += expansion.entry.getSize();
        final long bytes = total;
        long sent = 0;
        try {
            for (Xapk.Expansion expansion : expansions) {
                String directory = expansion.directory;
                String target = directory + "/" + expansion.filename;
                String temp = directory + "/.tvrelay-" + UUID.randomUUID() + ".part";
                if (!"OK".equals(device.shell("mkdir -p " + directory + " && echo OK").trim()))
                    throw new IOException("TV denied access to its Android/obb folder.");
                Part data = new Part(expansion.entry.getSize(), expansion.entry.getCrc(),
                        () -> archive.getInputStream(expansion.entry));
                long offset = sent;
                progress.update("Copying XAPK data", offset, bytes);
                try {
                    data.push(device, temp, n -> progress.update("Copying XAPK data", offset + n, bytes));
                    String response = device.shell("[ \"$(stat -c %s " + temp + ")\" = " + data.size
                            + " ] && mv -f " + temp + " " + target + " && [ -f " + target + " ] && echo OK");
                    if (!"OK".equals(response.trim())) throw new IOException("TV could not save the OBB file.");
                } finally { cleanUp(device, "rm -f " + temp); }
                sent += data.size;
            }
        } catch (IOException e) {
            throw new IOException("App installed, but XAPK expansion data could not be copied: " + e.getMessage(), e);
        }
    }

    /** An installed app's base APK and all installed splits form one atomic session. */
    public static void installApp(List<File> apks, Device device, Progress progress)
            throws IOException {
        if (apks.isEmpty()) throw new IOException("Missing base APK.");
        List<Part> parts = new ArrayList<>();
        for (File apk : apks) {
            if (!apk.isFile() || !apk.canRead() || apk.length() == 0) {
                throw new IOException("Cannot read this app. Try selecting its APK, APKM or XAPK instead.");
            }
            parts.add(new Part(apk.length(), -1, () -> new FileInputStream(apk)));
        }
        installParts(parts, device, progress);
    }

    private static void installParts(List<Part> parts, Device device, Progress progress)
            throws IOException {
        long total = 0;
        for (Part part : parts) total += part.size;
        final long bytes = total;
        String result = device.shell("pm install-create -r -S " + bytes).trim();
        Matcher matcher = SESSION.matcher(result);
        if (!matcher.find()) throw failure("start installation", result);
        String id = matcher.group(1);
        boolean committed = false;
        try {
            long sent = 0;
            for (int i = 0; i < parts.size(); i++) {
                Part part = parts.get(i);
                final long offset = sent;
                String stage = parts.size() == 1 ? "Sending APK" :
                        "Sending part " + (i + 1) + " of " + parts.size();
                progress.update(stage, offset, bytes);
                // Only generated names reach the shell. Package Manager reads the split
                // identity from each APK's manifest and verifies the set at commit.
                String name = i == 0 ? "base.apk" : "split_" + i + ".apk";
                String path = "/data/local/tmp/droptv-" + UUID.randomUUID() + ".apk";
                try {
                    part.push(device, path, n -> progress.update(stage, offset + n, bytes));
                    String response = device.shell("pm install-write -S " + part.size + " "
                            + id + " " + name + " " + path);
                    requireSuccess("stage part " + (i + 1), response);
                } finally {
                    cleanUp(device, "rm -f " + path);
                }
                sent += part.size;
            }
            progress.update("Installing on TV", 0, -1);
            requireSuccess("install the app", device.shell("pm install-commit " + id));
            committed = true;
        } finally {
            if (!committed) cleanUp(device, "pm install-abandon " + id);
        }
    }

    private static void cleanUp(Device device, String command) {
        try {
            device.shell(command);
        } catch (IOException ignored) {
            // A lost connection may prevent cleanup. Preserve the initial error.
        }
    }

    private static void requireSuccess(String action, String output) throws IOException {
        if (!SUCCESS.matcher(output.trim()).find()) throw failure(action, output);
    }

    private static IOException failure(String action, String output) {
        String detail = output.trim();
        return new IOException("Couldn't " + action + ". "
                + (detail.isEmpty() ? "No response from Package Manager." : detail));
    }

    private interface Source {
        InputStream open() throws IOException;
    }

    private static final class Part {
        final long size;
        final long crc;
        final Source source;

        Part(long size, long crc, Source source) {
            this.size = size;
            this.crc = crc;
            this.source = source;
        }

        void push(Device device, String path, LongConsumer progress) throws IOException {
            try (InputStream raw = source.open()) {
                if (crc == -1) {
                    device.push(raw, path, progress);
                    return;
                }
                // ZipFile doesn't guarantee CRC verification. Limit inflation even for
                // an entry with a falsified uncompressed size in its central directory.
                CheckedInputStream checked = new CheckedInputStream(raw, new CRC32()) {
                    private long remaining = size;

                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        int n = super.read(b, off, (int) Math.min(remaining + 1, len));
                        if (n > remaining || (n == -1 && remaining > 0)) {
                            throw new IOException("Invalid archive entry size.");
                        }
                        if (n > 0) remaining -= n;
                        return n;
                    }

                    @Override public int read() throws IOException {
                        byte[] b = new byte[1];
                        return read(b, 0, 1) == -1 ? -1 : b[0] & 0xff;
                    }
                };
                device.push(checked, path, progress);
                if (checked.getChecksum().getValue() != crc) {
                    throw new IOException("Damaged bundle entry. Download the bundle again.");
                }
            }
        }
    }
}
