package com.aditya.sendapptotv;

import org.junit.Test;
import static org.junit.Assert.*;

public class AirtelSetupTest {
    @Test public void guideMatchesDocumentedFirmwareAndLocalTermuxCommands() {
        assertEquals("UIW4078ATL", AirtelSetup.MODEL);
        assertEquals("14.48.048-261126", AirtelSetup.NEW_BUILD);
        assertEquals("14.46.046-251113", AirtelSetup.OLD_BUILD);
        assertEquals("am broadcast -W -a oem.intent.action.DEVELOPER_ENABLE "
                + "-p com.technicolor.enableServices --ez toggle_value true", AirtelSetup.METHOD_A);
        assertFalse(AirtelSetup.METHOD_B.contains("adb shell"));
        assertEquals("getprop init.svc.adbd\ngetprop service.adb.tcp.port", AirtelSetup.VERIFY);
        assertTrue(AirtelSetup.SOURCE.endsWith("/uiw4078atl/README.md"));
    }

    @Test public void orderedMethodStartsServiceAndActivityBeforeBroadcast() {
        String script = AirtelSetup.METHOD_B;
        int foreground = script.indexOf("am start-foreground-service");
        int service = script.indexOf("am startservice");
        int activity = script.indexOf("am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS");
        int delay = script.indexOf("sleep 3");
        int broadcast = script.indexOf("am broadcast -W");
        int restart = script.lastIndexOf("am startservice");
        assertTrue(foreground >= 0 && foreground < service && service < activity &&
                activity < delay && delay < broadcast && broadcast < restart);
        assertTrue(script.endsWith("sleep 2"));
    }
}
