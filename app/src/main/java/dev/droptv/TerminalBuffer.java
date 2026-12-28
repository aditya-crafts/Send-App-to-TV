package dev.droptv;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bounded, process-local transcript and command history, shared across Activity recreation. */
final class TerminalBuffer {
    static final int LIMIT = 128 * 1024;
    static final int HISTORY_LIMIT = 100;
    private final StringBuilder text = new StringBuilder();
    private final List<String> history = new ArrayList<>();
    private int version;
    private boolean truncated;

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
        if (text.length() != 0 && text.charAt(text.length() - 1) != '\n') append("\n");
        append((text.length() == 0 ? "" : "\n") + target + " $ " + command + "\n");
    }

    synchronized void remember(String command) {
        if (command.trim().isEmpty()) return;
        history.remove(command);
        history.add(0, command);
        if (history.size() > HISTORY_LIMIT) history.remove(history.size() - 1);
    }

    synchronized void startSession(String target) {
        if (text.length() != 0 && text.charAt(text.length() - 1) != '\n') append("\n");
        append((text.length() == 0 ? "" : "\n") + target + " • Interactive shell\n");
    }

    synchronized void append(String output) {
        if (output.isEmpty()) return;
        text.append(output);
        if (text.length() > LIMIT) {
            int remove = text.length() - LIMIT;
            if (Character.isLowSurrogate(text.charAt(remove))) remove++;
            text.delete(0, remove);
            truncated = true;
        }
        version++;
    }

    synchronized void finish(String status) {
        if (text.length() != 0 && text.charAt(text.length() - 1) != '\n') append("\n");
        append("[" + status + "]\n");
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
        truncated = false;
        version++;
    }

    synchronized void clear() {
        text.setLength(0);
        history.clear();
        truncated = false;
        version++;
    }
}
