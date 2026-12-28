package dev.droptv;

import org.junit.Test;
import static org.junit.Assert.*;

public class TerminalBufferTest {
    @Test public void acceptsShellCommandsAndOptionalPrefix() {
        assertEquals("pm list packages", TerminalBuffer.normalize("  adb shell pm list packages "));
        assertEquals("getprop ro.product.model", TerminalBuffer.normalize("getprop ro.product.model"));
        assertEquals("echo 'a b' | cat", TerminalBuffer.normalize("adb\tshell  echo 'a b' | cat"));
    }

    @Test public void rejectsEmptyHostAndOversizedCommands() {
        for (String bad : new String[]{"", "adb shell", "adb install example.apk", "adb connect 1.2.3.4",
                "echo \0", new String(new char[3501]).replace('\0', 'a')}) {
            assertThrows(IllegalArgumentException.class, () -> TerminalBuffer.normalize(bad));
        }
    }

    @Test public void transcriptAndHistoryAreBoundedAndClearable() {
        TerminalBuffer buffer = new TerminalBuffer();
        for (int i = 0; i < 100; i++) {
            buffer.start("TV", "echo " + i);
            buffer.append("test output\n");
            buffer.finish("finished");
        }
        assertEquals(40, buffer.history().size());
        assertEquals("echo 99", buffer.history().get(0));
        buffer.start("TV", "echo 99");
        assertEquals(40, buffer.history().size());
        buffer.append(new String(new char[TerminalBuffer.LIMIT * 2]).replace('\0', 'x'));
        buffer.append("latest ✓");
        assertTrue(buffer.snapshot().startsWith("[Earlier output trimmed]"));
        assertTrue(buffer.snapshot().endsWith("latest ✓"));
        assertTrue(buffer.snapshot().length() <= TerminalBuffer.LIMIT + 30);
        buffer.clear();
        assertFalse(buffer.hasOutput());
        assertFalse(buffer.hasHistory());
        assertEquals("", buffer.snapshot());
    }

    @Test public void transcriptIdentifiesTargetAndDoesNotMergeCommands() {
        TerminalBuffer buffer = new TerminalBuffer();
        buffer.start("Airtel IPTV (192.168.50.161:5555)", "echo one");
        buffer.append("one");
        buffer.finish("finished");
        buffer.start("Another TV", "echo two");
        buffer.finish("finished");
        assertEquals("Airtel IPTV (192.168.50.161:5555) $ echo one\none\n[finished]\n\nAnother TV $ echo two\n[finished]\n", buffer.snapshot());
    }
}
