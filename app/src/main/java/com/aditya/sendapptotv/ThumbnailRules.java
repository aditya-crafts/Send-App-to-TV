package com.aditya.sendapptotv;

import java.util.Locale;

/** Bounded archive-preview selection, independent of Android. */
final class ThumbnailRules {
    static final long MAX_COPY = 128L * 1024 * 1024;
    static int rankApk(String path) {
        String name = path.replace('\\','/').toLowerCase(Locale.ROOT);
        if (name.startsWith("/") || name.contains("../") || name.contains("/..") || !name.endsWith(".apk")) return 0;
        String leaf = name.substring(name.lastIndexOf('/')+1);
        if (leaf.equals("base.apk")) return 3;
        if (leaf.startsWith("split") || leaf.startsWith("config.") || leaf.startsWith("config_")) return 0;
        return name.indexOf('/') < 0 ? 2 : 1;
    }
    static boolean copyable(long size) { return size >= 0 && size <= MAX_COPY; }
    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot+1).toLowerCase(Locale.ROOT);
    }
    private ThumbnailRules() {}
}
