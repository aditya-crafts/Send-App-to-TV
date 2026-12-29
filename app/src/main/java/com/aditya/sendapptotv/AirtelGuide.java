package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

/** The offline guide is available through Connection help before or after connecting to a TV. */
final class AirtelGuide {
    private AirtelGuide() {}

    static void show(Activity screen, Runnable back) {
        View view = LayoutInflater.from(screen).inflate(R.layout.airtel_guide, null, false);
        ((TextView)view.findViewById(R.id.airtel_model)).setText(
                "Vantiva / Technicolor " + AirtelSetup.MODEL + " • Android 14 IPTV");
        ((TextView)view.findViewById(R.id.airtel_build_a)).setText("Reported on " + AirtelSetup.NEW_BUILD);
        ((TextView)view.findViewById(R.id.airtel_build_b)).setText("Reported on " + AirtelSetup.OLD_BUILD);
        block(screen, view, R.id.airtel_code_a, R.id.airtel_copy_a, "Method A", AirtelSetup.METHOD_A);
        block(screen, view, R.id.airtel_code_b, R.id.airtel_copy_b, "Method B", AirtelSetup.METHOD_B);
        block(screen, view, R.id.airtel_code_verify, R.id.airtel_copy_verify, "Verify ADB", AirtelSetup.VERIFY);
        view.findViewById(R.id.airtel_source).setOnClickListener(v -> {
            try {
                screen.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AirtelSetup.SOURCE)));
            } catch (RuntimeException failure) {
                Toast.makeText(screen, "Couldn't open the source in a browser.", Toast.LENGTH_SHORT).show();
            }
        });
        new AlertDialog.Builder(screen).setTitle("Enable ADB on Airtel Xstream")
                .setView(view).setNegativeButton("Back", (dialog, which) -> back.run())
                .setPositiveButton("Done", null).show();
    }

    private static void block(Activity screen, View parent, int textId, int copyId,
                              String label, String command) {
        TextView text = parent.findViewById(textId);
        text.setTypeface(Typeface.MONOSPACE);
        text.setText(command);
        parent.findViewById(copyId).setOnClickListener(v -> {
            ClipboardManager clipboard = screen.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText(label, command));
            if (Build.VERSION.SDK_INT < 33)
                Toast.makeText(screen, label + " copied", Toast.LENGTH_SHORT).show();
        });
    }
}
