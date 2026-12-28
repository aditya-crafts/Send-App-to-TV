package dev.droptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Build;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.function.Consumer;

final class TerminalPanel {
    private final Activity screen;
    private final TextView output, target, status;
    private final ScrollView scroll;
    private final EditText input;
    private final Button run, history;
    private final View copy, clear, empty;
    private final TerminalBuffer buffer = TransferService.TERMINAL_OUTPUT;
    private final Consumer<String> execute;
    private final Runnable stop;
    private int rendered = -1;
    private boolean running, scheduled;

    TerminalPanel(Activity screen, Consumer<String> execute, Runnable stop) {
        this.screen = screen;
        this.execute = execute;
        this.stop = stop;
        output = screen.findViewById(R.id.terminal_output);
        target = screen.findViewById(R.id.terminal_target);
        status = screen.findViewById(R.id.terminal_status);
        scroll = screen.findViewById(R.id.terminal_scroll);
        input = screen.findViewById(R.id.terminal_command);
        run = screen.findViewById(R.id.terminal_run);
        history = screen.findViewById(R.id.terminal_history);
        copy = screen.findViewById(R.id.terminal_copy);
        clear = screen.findViewById(R.id.terminal_clear);
        empty = screen.findViewById(R.id.terminal_empty);

        run.setOnClickListener(v -> submit());
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            if (run.isEnabled() && !running) submit();
            return true;
        });
        history.setOnClickListener(v -> {
            List<String> commands = buffer.history();
            if (commands.isEmpty()) return;
            new AlertDialog.Builder(screen).setTitle("Command history")
                    .setItems(commands.toArray(new String[0]), (dialog, index) -> {
                        input.setText(commands.get(index));
                        input.setSelection(input.length());
                        input.requestFocus();
                    }).setNegativeButton(R.string.cancel, null).show();
        });
        copy.setOnClickListener(v -> {
            ClipboardManager clipboard = screen.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("TV shell output", buffer.snapshot()));
            if (Build.VERSION.SDK_INT < 33)
                Toast.makeText(screen, "Terminal output copied", Toast.LENGTH_SHORT).show();
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(screen)
                .setTitle("Clear terminal?")
                .setMessage("Clear the transcript and command history.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Clear", (dialog, which) -> {
                    buffer.clear();
                    renderOutput();
                }).show());
    }

    private void submit() {
        if (running) { stop.run(); return; }
        if (!run.isEnabled()) return;
        try {
            String command = TerminalBuffer.normalize(input.getText().toString());
            execute.accept(command);
            run.setEnabled(false);
            run.setAlpha(.45f);
            input.setText("");
            input.setError(null);
        } catch (IllegalArgumentException error) {
            input.setError(error.getMessage());
        }
    }

    void render(TransferService service) {
        boolean connected = service != null && service.connected();
        boolean busy = service != null && service.busy();
        running = service != null && service.terminalBusy();
        String address = connected ? service.model + " • " + service.address : "Connect to a TV from Home.";
        if (connected && !service.online) address += " • Reconnecting";
        if (!address.contentEquals(target.getText())) target.setText(address);
        target.setTextColor(screen.getColor(connected && service.online ? R.color.teal : R.color.muted));
        run.setText(running ? "Stop" : "Run");
        boolean cancelling = running && service.stage.equals("Cancelling…");
        run.setEnabled(!cancelling && (running || (connected && !busy)));
        run.setAlpha(run.isEnabled() ? 1f : .45f);
        input.setEnabled(!busy);
        String info = running ? (cancelling ? "Stopping command…" : "Running on TV…")
                : busy ? "Wait for the current TV operation."
                : "Commands run with the TV’s ADB shell permissions.";
        if (!info.contentEquals(status.getText())) status.setText(info);
        updateActions();
        if (output.isShown()) scheduleRefresh();
    }

    private void scheduleRefresh() {
        if (scheduled || rendered == buffer.version()) return;
        scheduled = true;
        output.postDelayed(() -> {
            scheduled = false;
            if (output.isShown()) renderOutput();
        }, 100);
    }

    void renderOutput() {
        // A running command may be returning output quickly; bound UI updates.
        int version = buffer.version();
        if (version != rendered) {
            rendered = version;
            boolean follow = !scroll.canScrollVertically(1);
            String content = buffer.snapshot();
            output.setText(content);
            empty.setVisibility(content.isEmpty() ? View.VISIBLE : View.GONE);
            if (follow) scroll.post(() -> scroll.scrollTo(0, output.getBottom()));
        }
        updateActions();
    }

    private void updateActions() {
        boolean hasOutput = buffer.hasOutput();
        setEnabled(copy, hasOutput);
        setEnabled(clear, hasOutput && !running);
        setEnabled(history, !running && input.isEnabled() && buffer.hasHistory());
    }

    private static void setEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : .45f);
    }

    // Rotation retains the in-memory draft without persisting a potentially sensitive command.
    String draft() { return input.getText().toString(); }
    void restoreDraft(String draft) { if (draft != null) input.setText(draft); }
}
