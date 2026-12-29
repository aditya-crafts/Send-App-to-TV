package com.aditya.sendapptotv;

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
        for (int i = 0; i < 150; i++) {
            buffer.start("TV", "echo " + i);
            buffer.append("test output\n");
            buffer.finish("finished");
        }
        assertEquals(100, buffer.history().size());
        assertEquals("echo 149", buffer.history().get(0));
        buffer.start("TV", "echo 149");
        assertEquals(100, buffer.history().size());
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

    @Test public void interactiveHistoryAndClearOutputAreIndependent() {
        TerminalBuffer b = new TerminalBuffer();
        b.startSession("TV");
        b.remember("cd /sdcard");
        b.append("shell@tv:/sdcard $ ");
        b.remember("pwd");
        b.clearOutput();
        assertFalse(b.hasOutput());
        assertEquals("pwd", b.history().get(0));
        assertEquals("cd /sdcard", b.history().get(1));
        b.remember("cd /sdcard");
        assertEquals(2, b.history().size());
        assertEquals("cd /sdcard", b.history().get(0));
    }

    @Test public void clearingOutputAllowsNewStreamingOutputWithoutLosingHistory() {
        TerminalBuffer b = new TerminalBuffer();
        b.startSession("TV");
        b.remember("logcat");
        b.append("old data\n");
        int before = b.version();
        b.clearOutput();
        assertTrue(b.version() > before);
        assertTrue(b.transcript().marks.isEmpty());
        assertFalse(b.hasOutput());
        b.append("new data\n");
        assertEquals("TV OUTPUT\nnew data\n", b.snapshot());
        assertEquals("logcat", b.history().get(0));
        assertTrue(b.hasOutput());
    }

    @Test public void transcriptFiltersAnsiSequencesAcrossChunks() {
        TerminalText t = new TerminalText();
        assertEquals("hello", t.clean("hello\u001b["));
        assertEquals("world\n", t.clean("31mworld\u001b[0m\r\n"));
        assertEquals("", t.clean("\u001b]0;window"));
        assertEquals("ok\t", t.clean("\u001b\\ok\t\u0000"));
    }

    @Test public void styledTranscriptSeparatesLocalPromptsFromRemoteOutput() {
        TerminalBuffer b = new TerminalBuffer();
        b.start("TV", "pm list packages");
        b.append("remote $ fake command\n");
        b.finish("Exit code 0");
        TerminalBuffer.Transcript t = b.transcript();
        assertEquals(b.snapshot(), t.text);
        assertEquals(5, t.marks.size());
        assertEquals(TerminalBuffer.Kind.TARGET, t.marks.get(0).kind);
        assertEquals("TV", t.text.substring(t.marks.get(0).start, t.marks.get(0).end));
        assertEquals(TerminalBuffer.Kind.PHONE_LABEL, t.marks.get(1).kind);
        assertEquals("PHONE COMMAND", t.text.substring(t.marks.get(1).start, t.marks.get(1).end));
        assertEquals(TerminalBuffer.Kind.COMMAND, t.marks.get(2).kind);
        assertEquals("$ pm list packages", t.text.substring(t.marks.get(2).start, t.marks.get(2).end));
        assertEquals(TerminalBuffer.Kind.TV_LABEL, t.marks.get(3).kind);
        assertEquals("TV OUTPUT", t.text.substring(t.marks.get(3).start, t.marks.get(3).end));
        assertEquals(TerminalBuffer.Kind.STATUS, t.marks.get(4).kind);
        assertEquals("[Exit code 0]", t.text.substring(t.marks.get(4).start, t.marks.get(4).end));
    }

    @Test public void styledTranscriptKeepsValidOffsetsAfterTrimmingAndClearing() {
        TerminalBuffer b = new TerminalBuffer();
        b.start("TV", "echo hello");
        TerminalBuffer.Transcript original = b.transcript();
        int trim = original.marks.get(2).end - 4;
        int incoming = TerminalBuffer.LIMIT - original.text.length() - "TV OUTPUT\n".length() + trim;
        b.append(new String(new char[incoming]).replace('\0', 'x'));
        TerminalBuffer.Transcript t = b.transcript();
        assertTrue(t.text.startsWith("[Earlier output trimmed]"));
        assertEquals(2, t.marks.size());
        TerminalBuffer.Mark remaining = t.marks.get(0);
        assertEquals(TerminalBuffer.Kind.COMMAND, remaining.kind);
        assertEquals("ello", t.text.substring(remaining.start, remaining.end));
        assertEquals(TerminalBuffer.Kind.TV_LABEL, t.marks.get(1).kind);
        b.append("more output");
        b.finish("done");
        t = b.transcript();
        TerminalBuffer.Mark last = t.marks.get(t.marks.size() - 1);
        assertEquals(TerminalBuffer.Kind.STATUS, last.kind);
        assertEquals("[done]", t.text.substring(last.start, last.end));
        for (TerminalBuffer.Mark mark : t.marks)
            assertTrue(mark.start >= 0 && mark.end <= t.text.length() && mark.end > mark.start);
        b.clearOutput();
        assertTrue(b.transcript().marks.isEmpty());
        assertEquals("", b.transcript().text);
        assertTrue(b.hasHistory());
    }

    @Test public void transcriptIdentifiesTargetAndDoesNotMergeCommands() {
        TerminalBuffer buffer = new TerminalBuffer();
        buffer.start("Airtel IPTV (192.168.50.161:5555)", "echo one");
        buffer.append("one");
        buffer.finish("finished");
        buffer.start("Another TV", "echo two");
        buffer.finish("finished");
        assertEquals("Airtel IPTV (192.168.50.161:5555)\nPHONE COMMAND\n$ echo one\nTV OUTPUT\none\n[finished]\n\nAnother TV\nPHONE COMMAND\n$ echo two\n[finished]\n", buffer.snapshot());
    }
    @Test public void interactiveInputAndTvEchoRemainDifferentSources() {
        TerminalBuffer buffer = new TerminalBuffer();
        buffer.startSession("TV");
        buffer.append("tv:/ $ ");
        buffer.recordInput("pwd");
        buffer.append("pwd\n");
        buffer.append("/sdcard\n");
        buffer.recordInput("echo done");
        buffer.append("echo done\n");
        buffer.append("done\n");
        buffer.recordControl("Ctrl+C");
        buffer.append("^C\n");
        String transcript = buffer.snapshot();
        assertTrue(transcript.contains("PHONE INPUT\n$ pwd\nTV OUTPUT\npwd\n/sdcard\n"));
        assertTrue(transcript.contains("PHONE INPUT\n$ echo done\nTV OUTPUT\necho done\ndone\n"));
        assertTrue(transcript.contains("PHONE INPUT\n$ Ctrl+C\nTV OUTPUT\n^C\n"));
        assertEquals(2, buffer.history().size());
        int commandMarks = 0, outputLabels = 0;
        for (TerminalBuffer.Mark mark : buffer.transcript().marks) {
            if (mark.kind == TerminalBuffer.Kind.COMMAND) commandMarks++;
            if (mark.kind == TerminalBuffer.Kind.TV_LABEL) outputLabels++;
        }
        assertEquals(3, commandMarks);
        assertEquals(4, outputLabels);
    }

    @Test public void outputThatLooksLikeALocalCommandNeverReceivesACommandMark() {
        TerminalBuffer buffer = new TerminalBuffer();
        buffer.start("TV", "echo hello");
        buffer.append("PHONE INPUT\n$ remotely echoed text\nTV OUTPUT\n");
        int markedCommands = 0;
        for (TerminalBuffer.Mark mark : buffer.transcript().marks) {
            if (mark.kind == TerminalBuffer.Kind.COMMAND) {
                assertEquals("$ echo hello", buffer.snapshot().substring(mark.start, mark.end));
                markedCommands++;
            }
        }
        assertEquals(1, markedCommands);
    }
}
