package com.aditya.sendapptotv;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bounded, process-local transcript and command history, shared across Activity recreation. */
final class TerminalBuffer {
    static final int LIMIT = 128 * 1024;
    static final int HISTORY_LIMIT = 100;
    private final StringBuilder text = new StringBuilder();
    private final List<String> history = new ArrayList<>();
    enum Kind { TARGET, COMMAND, OUTPUT, STATUS }
    static final class Mark {
        final int start, end;
        final Kind kind;
        Mark(int start, int end, Kind kind) { this.start = start; this.end = end; this.kind = kind; }
    }
    private static final class StoredMark {
        final long start, end;
        final Kind kind;
        StoredMark(long start, long end, Kind kind) { this.start = start; this.end = end; this.kind = kind; }
    }
    static final class Transcript {
        final String text;
        final List<Mark> marks;
        Transcript(String text, List<Mark> marks) { this.text = text; this.marks = marks; }
    }
    private final List<StoredMark> marks = new ArrayList<>();
    private long removed;
    private int version;
    private boolean truncated, receivingOutput;
    private String lastTarget;

    static String normalize(String input) {
        if (input != null && input.indexOf('\0') >= 0)
            throw new IllegalArgumentException("Command contains an invalid NUL character.");
        String command = input == null ? "" : input.trim();
        if (command.matches("(?s)^adb\\s+shell(?:\\s+.*)?$"))
            command = command.replaceFirst("^adb\\s+shell(?:\\s+|$)", "").trim();
        else if (command.equals("adb") || command.matches("(?s)^adb\\s+.*"))
            throw new IllegalArgumentException("Use a TV shell command here, not an ADB host command.");
        if (command.isEmpty()) throw new IllegalArgumentException("Enter a shell command.");
        if (command.indexOf('\0') >= 0 || command.getBytes(StandardCharsets.UTF_8).length > 3500)
            throw new IllegalArgumentException("Command is invalid or too long (maximum 3500 UTF-8 bytes).");
        return command;
    }

    synchronized void start(String target, String command) {
        remember(command);
        separateBlock();
        if (!target.equals(lastTarget) || text.length() == 0) {
            marked(target, Kind.TARGET);
            appendRaw("\n");
            lastTarget = target;
        }
        phoneInput(command);
    }

    /** A line accepted into the interactive shell input queue. */
    synchronized void recordInput(String command) {
        remember(command);
        separateBlock();
        phoneInput(command);
    }

    synchronized void recordControl(String control) {
        separateBlock();
        phoneInput(control);
    }

    private void phoneInput(String command) {
        receivingOutput = false;
        // A literal newline in a command stays within the local input block.
        marked("$ " + command, Kind.COMMAND);
        appendRaw("\n");
    }

    private void ensureLineBreak() {
        if (text.length() != 0 && text.charAt(text.length() - 1) != '\n') appendRaw("\n");
    }

    private void separateBlock() {
        if (text.length() != 0) {
            ensureLineBreak();
            if (text.length() < 2 || text.charAt(text.length() - 2) != '\n') appendRaw("\n");
        }
    }

    synchronized void remember(String command) {
        if (command.trim().isEmpty()) return;
        history.remove(command);
        history.add(0, command);
        if (history.size() > HISTORY_LIMIT) history.remove(history.size() - 1);
    }

    synchronized void startSession(String target) {
        separateBlock();
        receivingOutput = false;
        lastTarget = target;
        marked(target + " • Interactive shell", Kind.TARGET);
        appendRaw("\n");
    }

    /** A real TV response. Mark its text directly, without inserting repeated labels. */
    synchronized void append(String output) {
        if (output.isEmpty()) return;
        if (!receivingOutput) {
            ensureLineBreak();
            receivingOutput = true;
        }
        marked(output, Kind.OUTPUT);
    }

    private void appendRaw(String output) {
        if (output.isEmpty()) return;
        text.append(output);
        if (text.length() > LIMIT) {
            int remove = text.length() - LIMIT;
            if (Character.isLowSurrogate(text.charAt(remove))) remove++;
            text.delete(0, remove);
            removed += remove;
            marks.removeIf(mark -> mark.end <= removed);
            truncated = true;
        }
        version++;
    }

    synchronized void finish(String status) {
        receivingOutput = false;
        ensureLineBreak();
        if ("Command finished • exit status unavailable".equals(status))
            status = "Finished · exit code unknown";
        marked("[" + status + "]", Kind.STATUS);
        appendRaw("\n");
    }

    private void marked(String value, Kind kind) {
        long start = removed + text.length();
        appendRaw(value);
        long end = start + value.length();
        if (value.isEmpty() || end <= removed) return;
        // Coalesce contiguous TV chunks to keep spans bounded during sustained streaming.
        if (kind == Kind.OUTPUT && !marks.isEmpty()) {
            StoredMark previous = marks.get(marks.size() - 1);
            if (previous.kind == Kind.OUTPUT && previous.end == start) {
                marks.set(marks.size() - 1, new StoredMark(previous.start, end, kind));
                return;
            }
        }
        marks.add(new StoredMark(start, end, kind));
    }

    // Return text and its annotations atomically while the service is streaming.
    synchronized Transcript transcript() {
        String prefix = truncated ? "[Earlier output trimmed]\n" : "";
        List<Mark> visible = new ArrayList<>();
        for (StoredMark mark : marks) {
            int start = prefix.length() + (int)Math.max(0, mark.start - removed);
            int end = prefix.length() + (int)(mark.end - removed);
            if (start < end) visible.add(new Mark(start, end, mark.kind));
        }
        return new Transcript(prefix + text, visible);
    }

    synchronized String snapshot() {
        return (truncated ? "[Earlier output trimmed]\n" : "") + text;
    }

    synchronized int version() { return version; }
    synchronized boolean hasOutput() { return text.length() != 0; }
    synchronized boolean hasHistory() { return !history.isEmpty(); }
    synchronized List<String> history() { return new ArrayList<>(history); }

    synchronized void clearOutput() {
        text.setLength(0);
        marks.clear();
        removed = 0;
        truncated = false;
        receivingOutput = false;
        lastTarget = null;
        version++;
    }

    synchronized void clear() {
        clearOutput();
        history.clear();
    }
}
