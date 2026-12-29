package com.aditya.sendapptotv;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Pure Java rules shared by the browser and its read-only local file provider. */
final class FileBrowserRules {
    static final int MAX_SELECTION = 100;
    static final int NAME = 0, NEWEST = 1, SIZE = 2;

    static boolean isPackage(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".apk") || lower.endsWith(".apkm") || lower.endsWith(".xapk");
    }

    // Canonical paths prevent escape through a symlink or a sibling with a similar prefix.
    static boolean within(File root, File candidate) throws IOException {
        String base = root.getCanonicalPath(), path = candidate.getCanonicalPath();
        return path.equals(base) || path.startsWith(base + File.separator);
    }

    static boolean allowed(File root, File candidate) throws IOException {
        if (!within(root, candidate)) return false;
        String relative = candidate.getCanonicalPath().substring(root.getCanonicalPath().length());
        String[] parts = relative.split(java.util.regex.Pattern.quote(File.separator));
        for (String part : parts) if (part.startsWith(".") && !part.isEmpty()) return false;
        if (parts.length >= 3 && "Android".equalsIgnoreCase(parts[1]) &&
                ("data".equalsIgnoreCase(parts[2]) || "obb".equalsIgnoreCase(parts[2]))) return false;
        return true;
    }

    static boolean visible(File root, File file, boolean packagesOnly) throws IOException {
        return !file.getName().startsWith(".") && allowed(root, file) &&
                (file.isDirectory() || (file.isFile() && (!packagesOnly || isPackage(file.getName()))));
    }

    static boolean matches(String name, String query) {
        return name.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
    }

    static int compare(String a, boolean aFolder, long aSize, long aDate,
                       String b, boolean bFolder, long bSize, long bDate, int sort) {
        if (aFolder != bFolder) return aFolder ? -1 : 1;
        // Directory order is stable by name; sizes are meaningful for files only.
        int result = 0;
        if (!aFolder && sort == NEWEST) result = Long.compare(bDate, aDate);
        if (!aFolder && sort == SIZE) result = Long.compare(bSize, aSize);
        if (result != 0) return result;
        result = a.compareToIgnoreCase(b);
        return result == 0 ? a.compareTo(b) : result;
    }

    private FileBrowserRules() {}
}
