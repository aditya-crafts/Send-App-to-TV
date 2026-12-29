package com.aditya.sendapptotv;

import java.io.IOException;

/** Transport health and bounded safe-command retry rules, independent of Android UI. */
final class ConnectionRecovery {
    private ConnectionRecovery() { }

    interface Probe { boolean ping() throws IOException; }
    interface Command { String run() throws IOException; }
    interface Reconnect { void run() throws IOException; }

    static boolean healthy(Probe probe) {
        try { return probe != null && probe.ping(); }
        catch (IOException | RuntimeException ignored) { return false; }
    }

    static boolean preflightCommand(String command) {
        return command.startsWith("pm install-create ") || command.startsWith("mkdir -p ");
    }

    /** Never replay commit, install-write, file publish, or user-data-changing commands. */
    static boolean safeToRetry(String command) {
        return preflightCommand(command) || command.startsWith("getprop ")
                || command.equals("wm density") || command.startsWith("settings get ");
    }

    static String once(String command, Command call, java.util.function.BooleanSupplier dropped,
                       Reconnect reconnect) throws IOException {
        try { return call.run(); }
        catch (IOException first) {
            if (!safeToRetry(command) || !dropped.getAsBoolean()) throw first;
            reconnect.run();
            return call.run();
        }
    }
}
