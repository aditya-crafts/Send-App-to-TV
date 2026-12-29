package com.aditya.sendapptotv;

import java.util.ArrayList;
import java.util.List;

/** Rewrap fixed-width notice files for narrow display without editing the original assets. */
final class NoticeFormatting {
    private NoticeFormatting() {}

    static String forDisplay(String raw) {
        List<String> paragraphs = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (String line : raw.split("\\r?\\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                flush(paragraphs, lines);
            } else {
                lines.add(trimmed);
            }
        }
        flush(paragraphs, lines);
        return String.join("\n\n", paragraphs);
    }

    private static void flush(List<String> paragraphs, List<String> lines) {
        if (lines.isEmpty()) return;
        // Preserve the Apache document header's title, version and URL as distinct lines.
        boolean apacheHeader = paragraphs.isEmpty() && lines.get(0).equals("Apache License");
        paragraphs.add(String.join(apacheHeader ? "\n" : " ", lines));
        lines.clear();
    }
}
