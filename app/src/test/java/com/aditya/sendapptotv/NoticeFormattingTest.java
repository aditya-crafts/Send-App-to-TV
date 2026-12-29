package com.aditya.sendapptotv;

import org.junit.Test;
import static org.junit.Assert.*;

public class NoticeFormattingTest {
    @Test public void apacheHeaderAndBodyReflow() {
        String input="\n      Apache License\n   Version 2.0, January 2004\n  http://www.apache.org/licenses/\n\n  1. Definitions.\n\n    A long paragraph\n    continues here.\n";
        assertEquals("Apache License\nVersion 2.0, January 2004\nhttp://www.apache.org/licenses/\n\n1. Definitions.\n\nA long paragraph continues here.",NoticeFormatting.forDisplay(input));
    }
    @Test public void paragraphsAndLegalTokensAreRetained() {
        String input="  4. Redistribution.\r\n\r\n  (a) You must give\r\n      recipients a copy.\r\n\r\n  (b) Keep notices.\r\n";
        String output=NoticeFormatting.forDisplay(input);
        assertEquals("4. Redistribution.\n\n(a) You must give recipients a copy.\n\n(b) Keep notices.",output);
        assertEquals(input.trim().replaceAll("\\s+"," "),output.replaceAll("\\s+"," "));
    }
    @Test public void plainNoticesAndEmptyInput() {
        assertEquals("MIT License\n\nCopyright (c) 2026\n\nAll terms remain.",NoticeFormatting.forDisplay("MIT License\n\nCopyright (c) 2026\n\nAll terms\nremain."));
        assertEquals("",NoticeFormatting.forDisplay(" \n\t\n"));
    }
}
