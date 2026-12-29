package com.aditya.sendapptotv;

import org.junit.Test;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ConnectionRecoveryTest {
    @Test public void brokenSocketIsNotAHealthyConnection() {
        assertFalse(ConnectionRecovery.healthy(null));
        assertFalse(ConnectionRecovery.healthy(() -> { throw new IOException("Software caused connection abort"); }));
        assertTrue(ConnectionRecovery.healthy(() -> true));
    }

    @Test public void staleConnectionBeforeInstallCreateReconnectsAndRetriesOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger(), reconnects = new AtomicInteger();
        String response = ConnectionRecovery.once("pm install-create -r -S 100",
                () -> {
                    if (calls.incrementAndGet() == 1) throw new IOException("connection abort");
                    return "Success: created install session [42]";
                }, () -> true, reconnects::incrementAndGet);
        assertEquals("Success: created install session [42]", response);
        assertEquals(2, calls.get());
        assertEquals(1, reconnects.get());
    }

    @Test public void neverReplaysCommitOrFilePublishWhenOutcomeIsUnknown() {
        for (String command : new String[]{"pm install-commit 42", "pm install-write -S 10 42 base.apk /tmp/a",
                "cd /sdcard/Download; mv -n temp final", "[ -f temp ] && mv -f temp target"}) {
            AtomicInteger calls = new AtomicInteger();
            assertThrows(IOException.class, () -> ConnectionRecovery.once(command, () -> {
                calls.incrementAndGet();
                throw new IOException("socket abort");
            }, () -> true, () -> fail("must not reconnect and replay")));
            assertEquals(1, calls.get());
        }
    }

    @Test public void packageManagerRejectionDoesNotTriggerReconnect() {
        AtomicInteger calls = new AtomicInteger();
        assertThrows(IOException.class, () -> ConnectionRecovery.once("pm install-create -r -S 100",
                () -> { calls.incrementAndGet(); throw new IOException("rejected"); },
                () -> false, () -> fail("connection is still alive")));
        assertEquals(1, calls.get());
    }

    @Test public void retryIsBoundedEvenWhenSecondAttemptFails() {
        AtomicInteger calls = new AtomicInteger(), reconnects = new AtomicInteger();
        assertThrows(IOException.class, () -> ConnectionRecovery.once("pm install-create -r -S 100",
                () -> { calls.incrementAndGet(); throw new IOException("still disconnected"); },
                () -> true, reconnects::incrementAndGet));
        assertEquals(2, calls.get());
        assertEquals(1, reconnects.get());
    }
}
