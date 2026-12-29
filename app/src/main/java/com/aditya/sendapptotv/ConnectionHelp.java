package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;

/** Two compact guide cards keep connection instructions off the Home screen. */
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
