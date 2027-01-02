package com.aditya.sendapptotv;

/** The ongoing TV notification represents connection state, not a finished task. */
final class ConnectionNotice {
    private ConnectionNotice() {}
    static String text(boolean selected, boolean online, boolean busy, String model, String stage) {
        if (busy) return stage == null || stage.isEmpty() ? "Connecting…" : stage;
        if (selected) {
            String name = model == null || model.trim().isEmpty() ? "Android TV" : model;
            return name + " • " + (online ? "Connected" : "Connection unavailable");
        }
        if (stage != null && (stage.startsWith("Error:") || stage.equals("Cancelled")
                || stage.equals("Disconnected"))) return stage;
        return "Ready for TV connection";
    }
}
