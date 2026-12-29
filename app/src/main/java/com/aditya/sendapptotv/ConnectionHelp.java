package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;

/** Compact guide cards keep connection instructions off the Home screen. */
final class ConnectionHelp {
    private ConnectionHelp() {}

    static void show(Activity screen) {
        View content = LayoutInflater.from(screen).inflate(R.layout.connection_help, null, false);
        AlertDialog dialog = new AlertDialog.Builder(screen)
                .setTitle(R.string.help).setView(content).setPositiveButton("Got it", null).create();
        content.findViewById(R.id.standard_guide_card).setOnClickListener(v -> {
            dialog.dismiss();
            showStandard(screen);
        });
        content.findViewById(R.id.airtel_guide_card).setOnClickListener(v -> {
            dialog.dismiss();
            AirtelGuide.show(screen, () -> show(screen));
        });
        content.findViewById(R.id.remote_guide_card).setOnClickListener(v -> {
            dialog.dismiss();
            new AlertDialog.Builder(screen).setTitle("TV Keyboard over Wi-Fi")
                .setMessage("Connect your phone and Android TV to the same Wi-Fi. Open the Keyboard tab, tap Connect TV, then Find TVs or enter the TV IP address. Pair using the six-character code shown on your TV.\n\nAndroid TV Remote Service v5 or later must be enabled; no ADB or developer options are needed. Some operator boxes do not support the service. Open a text field on the TV using its normal remote. The keyboard is available only when the TV reports an open text field.")
                .setNegativeButton("Back",(d,w)->show(screen)).setPositiveButton("Done",null).show();
        });
        dialog.show();
    }

    private static void showStandard(Activity screen) {
        View content = LayoutInflater.from(screen).inflate(R.layout.standard_guide, null, false);
        new AlertDialog.Builder(screen).setTitle("Standard Android TV connection")
                .setView(content)
                .setNegativeButton("Back", (dialog, which) -> show(screen))
                .setPositiveButton("Done", null).show();
    }
}
