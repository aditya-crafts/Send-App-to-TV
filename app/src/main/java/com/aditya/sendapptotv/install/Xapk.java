package com.aditya.sendapptotv.install;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** XAPK ZIP variants: base.apk or package-name.apk plus splits and optional standard OBB data. */
final class Xapk {
    private static final Pattern OBB = Pattern.compile(
            "Android/obb/([A-Za-z][A-Za-z0-9_.]*)/((?:main|patch)\\.[0-9]{1,12}\\.[A-Za-z][A-Za-z0-9_.]*\\.obb)");
    private static final long LIMIT = 8L * 1024 * 1024 * 1024;

    static ZipEntry chooseBase(ZipFile archive, List<ZipEntry> candidates) throws IOException {
        if (candidates.size() == 1) return candidates.get(0);
        ZipEntry base = null;
        for (ZipEntry candidate : candidates) {
            ApkManifest manifest = ApkManifest.read(archive, candidate);
            if (manifest.split.isEmpty()) {
                if (base != null) throw new IOException("XAPK contains more than one base APK.");
                base = candidate;
            }
        }
        if (base == null) throw new IOException("XAPK has no base APK.");
        return base;
    }

    static final class Expansion {
        final ZipEntry entry;
        final String directory, filename;
        Expansion(ZipEntry entry, String pkg, String filename) {
            this.entry = entry; this.directory = "/sdcard/Android/obb/" + pkg; this.filename = filename;
        }
    }

    static List<Expansion> expansions(ZipFile archive, ZipEntry base) throws IOException {
        List<Expansion> list = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = archive.entries();
        Set<String> names = new HashSet<>();
        String pkg = null;
        long remaining = LIMIT;
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String path = entry.getName();
            if (entry.isDirectory() || !path.toLowerCase(Locale.ROOT).endsWith(".obb")) continue;
            Matcher m = OBB.matcher(path);
            if (!m.matches()) throw new IOException("Unsupported or unsafe XAPK OBB path.");
            if (pkg == null) {
                ApkManifest manifest = ApkManifest.read(archive, base);
                if (!manifest.split.isEmpty()) throw new IOException("XAPK base is a split APK.");
                pkg = manifest.packageName;
            }
            String filename = m.group(2);
            if (!pkg.equals(m.group(1)) || !filename.matches("(?:main|patch)\\.[0-9]{1,12}\\." + Pattern.quote(pkg) + "\\.obb"))
                throw new IOException("XAPK OBB does not belong to the base APK package.");
            if (!names.add(filename) || list.size() >= 16 || entry.getSize() <= 0
                    || entry.getSize() > remaining || entry.getCrc() < 0)
                throw new IOException("Invalid, duplicate, or oversized XAPK OBB data.");
            remaining -= entry.getSize();
            list.add(new Expansion(entry, pkg, filename));
        }
        return list;
    }
}
