package dev.droptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;

/** Keeps model-specific troubleshooting in the connection help dialog, not on Home. */
final class ConnectionHelp {
    private ConnectionHelp() {}

    static void show(Activity screen) {
        View content = LayoutInflater.from(screen).inflate(R.layout.connection_help, null, false);
        AlertDialog dialog = new AlertDialog.Builder(screen)
                .setTitle(R.string.help).setView(content).setPositiveButton("Got it", null).create();
        content.findViewById(R.id.airtel_guide_card).setOnClickListener(v -> {
            dialog.dismiss();
            AirtelGuide.show(screen, () -> show(screen));
        });
        dialog.show();
    }
}
