package com.aditya.sendapptotv;

import java.io.IOException;
import java.net.SocketTimeoutException;
import org.junit.Test;
import static org.junit.Assert.*;

public class FriendlyErrorsTest {
    @Test public void screenshotErrorHidesNetworkDetails(){
        String msg=FriendlyErrors.describe("failed to connect to /192.168.50.161 (port 5555) from /192.168.50.208 after 5000ms: EHOSTUNREACH (No route to host)",FriendlyErrors.Area.CONNECTION);
        assertTrue(msg.startsWith("Can't reach your TV."));
        assertTrue(msg.contains("same Wi-Fi"));
        assertFalse(msg.contains("192.168"));assertFalse(msg.contains("EHOSTUNREACH"));assertFalse(msg.contains("5555"));
    }
    @Test public void refusedConnectionOffersDebugging(){
        assertTrue(FriendlyErrors.describe("ECONNREFUSED",FriendlyErrors.Area.CONNECTION).contains("Turn on debugging"));
    }
    @Test public void timeoutChecksWifi(){
        assertTrue(FriendlyErrors.describe(new SocketTimeoutException(),FriendlyErrors.Area.CONNECTION).contains("didn't respond"));
    }
    @Test public void authenticationOffersTvApproval(){
        assertTrue(FriendlyErrors.describe("ADB authentication failed.",FriendlyErrors.Area.CONNECTION).contains("approved this phone"));
    }
    @Test public void incompatibleArchitectureIsFriendly(){
        assertTrue(FriendlyErrors.describe("INSTALL_FAILED_NO_MATCHING_ABIS",FriendlyErrors.Area.INSTALL).contains("not compatible"));
    }
    @Test public void storageErrorsOfferRecovery(){
        assertTrue(FriendlyErrors.describe("ENOSPC",FriendlyErrors.Area.RECEIVE).contains("Free up"));
    }
    @Test public void unknownErrorsNeverExposeRawMessage(){
        String msg=FriendlyErrors.describe("secret.internal.ServerException: 1234",FriendlyErrors.Area.WIFI_SEND);
        assertFalse(msg.contains("secret"));assertTrue(msg.contains("Logs"));
    }
    @Test public void wrappedCauseIsRecognized(){
        assertTrue(FriendlyErrors.describe(new IOException("wrapped",new IOException("EHOSTUNREACH")),FriendlyErrors.Area.CONNECTION).contains("Can't reach"));
    }
    @Test public void installedButExtraFilesFailedIsNotMisreported(){
        assertTrue(FriendlyErrors.describe("APK installed, but expansion data did not complete: ENOSPC",FriendlyErrors.Area.INSTALL).startsWith("The app was installed"));
    }
}
