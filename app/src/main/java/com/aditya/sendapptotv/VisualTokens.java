package com.aditya.sendapptotv;

/** Shared typography for native, programmatically constructed screens. */
public final class VisualTokens {
    private VisualTokens() {}
    public static int textSize(int requested) {
        if (requested <= 14) return 12;
        if (requested <= 17) return 16;
        if (requested <= 20) return 20;
        return 24;
    }
}
