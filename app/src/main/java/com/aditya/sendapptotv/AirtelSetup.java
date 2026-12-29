package com.aditya.sendapptotv;

/** Local, manually executed setup instructions; never sent over ADB by Send App to TV. */
final class AirtelSetup {
    static final String SOURCE = "https://github.com/naviyanka/EnableGreyedADB/blob/master/uiw4078atl/README.md";
    static final String MODEL = "UIW4078ATL";
    static final String NEW_BUILD = "14.48.048-261126";
    static final String OLD_BUILD = "14.46.046-251113";

    // The documented OEM broadcast, to be entered by the authorized user on the box.
    static final String METHOD_A =
            "am broadcast -W -a oem.intent.action.DEVELOPER_ENABLE "
                    + "-p com.technicolor.enableServices --ez toggle_value true";
    // Equivalent ordered sequence, keeping all component names explicit via shell variables.
    static final String METHOD_B =
            "PKG=com.technicolor.enableServices\n"
                    + "SVC=\"$PKG/.EnableService\"\n"
                    + "DEV=com.android.tv.settings/.system.development.DevelopmentActivity\n\n"
                    + "am start-foreground-service -n \"$SVC\"\n"
                    + "am startservice -n \"$SVC\"\n"
                    + "am start -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS -n \"$DEV\"\n"
                    + "sleep 3\n"
                    + "am broadcast -W -a oem.intent.action.DEVELOPER_ENABLE -p \"$PKG\" --ez toggle_value true\n"
                    + "am startservice -n \"$SVC\"\n"
                    + "sleep 2";
    static final String VERIFY = "getprop init.svc.adbd\ngetprop service.adb.tcp.port";

    private AirtelSetup() {}
}
