package com.aditya.sendapptotv;

/** A readable transcript, not a screen emulator: remove ANSI escapes across chunks. */
final class TerminalText {
    private int state;
    String clean(String chunk) {
        StringBuilder result = new StringBuilder(chunk.length());
        for (int i = 0; i < chunk.length(); i++) {
            char c = chunk.charAt(i);
            switch (state) {
                case 1: // ESC
                    if (c == '[') state = 2;
                    else if (c == ']' || c == 'P' || c == '^' || c == '_') state = 3;
                    else if (c >= 0x20 && c <= 0x2f) state = 5;
                    else state = 0;
                    break;
                case 2: // CSI
                    if (c >= 0x40 && c <= 0x7e) state = 0;
                    break;
                case 3: // OSC/DCS string
                    if (c == 7) state = 0;
                    else if (c == 27) state = 4;
                    break;
                case 4:
                    state = c == '\\' ? 0 : 3;
                    break;
                case 5:
                    if (c >= 0x30 && c <= 0x7e) state = 0;
                    break;
                default:
                    if (c == 27) state = 1;
                    else if (c == 0x9b) state = 2;
                    else if (c == '\n' || c == '\t' || (c >= 32 && (c < 127 || c >= 160)))
                        result.append(c);
            }
        }
        return result.toString();
    }
}
