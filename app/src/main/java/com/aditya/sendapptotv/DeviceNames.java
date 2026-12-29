package com.aditya.sendapptotv;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Friendly names are presentation data; ADB identity is stored separately. */
final class DeviceNames {
    static final int ADB_NAME = 10, ADB_BANNER = 30, DIAL = 50,
            CAST_INSTANCE = 40, CAST_NAME = 70, REMOTE = 80;
    private DeviceNames() { }

    static String clean(String raw) {
        if (raw == null) return "";
        String name = raw.replaceAll("[\\p{Cc}\\p{Cf}]", " ").replaceAll("\\s+", " ").trim();
        String low = name.toLowerCase(Locale.ROOT);
        if (name.isEmpty() || low.equals("null") || low.equals("unknown")
                || low.startsWith("adb-") || low.startsWith("adb_")
                || low.matches("[0-9a-f]{12,}")
                || low.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                || low.matches("([0-9a-f]{2}[:-]){5}[0-9a-f]{2}")
                || low.matches("[0-9.]+")
                || (name.matches("[A-Z0-9]{16,}") && name.matches(".*[0-9].*"))) return "";
        return name.length() > 70 ? name.substring(0, 67).trim() + "…" : name;
    }

    static boolean generic(String name) {
        String low = clean(name).toLowerCase(Locale.ROOT);
        return low.isEmpty() || low.equals("android") || low.equals("android tv")
                || low.equals("google tv") || low.equals("adb device") || low.equals("tv")
                || low.equals("android device") || low.equals("android tv box");
    }

    static String adbId(String raw) {
        if (raw == null) return "";
        String id = raw.trim();
        return id.matches("(?i)adb[-_][a-z0-9._-]{1,100}") ? id.toLowerCase(Locale.ROOT) : "";
    }

    static String txt(Map<String, byte[]> attributes, String... keys) {
        if (attributes == null) return "";
        for (String key : keys) {
            for (Map.Entry<String, byte[]> entry : attributes.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(key) && entry.getValue() != null) {
                    String name = clean(new String(entry.getValue(), StandardCharsets.UTF_8));
                    if (!name.isEmpty()) return name;
                }
            }
        }
        return "";
    }

    static String first(String... values) {
        for (String raw : values) {
            String name = clean(raw);
            if (!name.isEmpty() && !generic(name)) return name;
        }
        for (String raw : values) {
            String name = clean(raw);
            if (!name.isEmpty()) return name;
        }
        return "";
    }

    static String bannerName(byte[] data) {
        String banner = new String(data, StandardCharsets.UTF_8).replace("\0", "");
        String model = "";
        for (String property : banner.split(";")) {
            int i = property.indexOf("ro.product.model=");
            if (i >= 0) model = clean(property.substring(i + "ro.product.model=".length()));
        }
        return model;
    }

    static final class Candidate {
        final String name;
        final int score;
        Candidate(String name, int priority) {
            this.name = clean(name);
            this.score = priority - (generic(this.name) ? 100 : 0);
        }
    }

    static Candidate prefer(Candidate old, String raw, int priority) {
        Candidate next = new Candidate(raw, priority);
        if (next.name.isEmpty()) return old;
        return old == null || next.score > old.score ? next : old;
    }
}
