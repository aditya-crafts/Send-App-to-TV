package com.aditya.sendapptotv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.style.LineBackgroundSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class TerminalPanel {
    static final int EXPORT = 105;
    private final Activity screen;
    private final TextView output, target, status;
    private final ScrollView scroll;
    private final EditText input, search;
    private final Button run, history, shell, shortcuts, prev, next, interrupt, eof;
    private final View copy, clearOutput, options, empty, find, searchBar;
    private final TerminalBuffer buffer = TransferService.TERMINAL_OUTPUT;
    private final Consumer<String> execute;
    private final Runnable openShell, stop;
    private TransferService service;
    private int rendered = -1, historyIndex = -1, searchIndex = -1;
    private String historyDraft = "";
    private boolean running, interactive, ready, scheduled;
    private List<Integer> matches = new ArrayList<>();
    private static final String[] COMMANDS = {
        "getprop ro.product.model", "getprop ro.build.version.release", "pm list packages -3",
        "pm list packages -s", "dumpsys meminfo -s", "cat /proc/meminfo", "df -h",
        "top -b -n 1", "wm size", "wm density", "ip addr", "logcat -d -t 100",
        "ls -la /sdcard/Download", "id", "uptime"
    };
    private static final String[] LABELS = {
        "TV model", "Android version", "Installed user apps", "System apps",
        "Memory use by app", "Total RAM", "Storage usage", "CPU / processes",
        "Screen resolution", "Display density", "Network addresses", "Recent system logs",
        "Downloads", "Shell permissions", "TV uptime"
    };

    TerminalPanel(Activity screen, Consumer<String> execute, Runnable openShell, Runnable stop) {
        this.screen = screen;
        this.execute = execute;
        this.openShell = openShell;
        this.stop = stop;
        output = screen.findViewById(R.id.terminal_output);
        target = screen.findViewById(R.id.terminal_target);
        status = screen.findViewById(R.id.terminal_status);
        scroll = screen.findViewById(R.id.terminal_scroll);
        input = screen.findViewById(R.id.terminal_command);
        run = screen.findViewById(R.id.terminal_run);
        shell = screen.findViewById(R.id.terminal_shell);
        shortcuts = screen.findViewById(R.id.terminal_shortcuts);
        history = screen.findViewById(R.id.terminal_history);
        prev = screen.findViewById(R.id.terminal_prev);
        next = screen.findViewById(R.id.terminal_next);
        interrupt = screen.findViewById(R.id.terminal_interrupt);
        eof = screen.findViewById(R.id.terminal_eof);
        copy = screen.findViewById(R.id.terminal_copy);
        clearOutput = screen.findViewById(R.id.terminal_clear);
        options = screen.findViewById(R.id.terminal_options);
        empty = screen.findViewById(R.id.terminal_empty);
        find = screen.findViewById(R.id.terminal_find);
        searchBar = screen.findViewById(R.id.terminal_search_bar);
        search = screen.findViewById(R.id.terminal_search);
        output.setTypeface(Typeface.MONOSPACE);
        input.setTypeface(Typeface.MONOSPACE);
        output.setTextSize(screen.getPreferences(Activity.MODE_PRIVATE).getInt("terminal_font", 12));

        run.setOnClickListener(v -> submit());
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            if (run.isEnabled() && (!running || interactive)) submit();
            return true;
        });
        shell.setOnClickListener(v -> {
            try {
                if (interactive) stop.run();
                else {
                    this.openShell.run();
                    setEnabled(shell, false);
                    setEnabled(run, false);
                }
            } catch (IllegalArgumentException error) { toast(error.getMessage()); }
        });
        interrupt.setOnClickListener(v -> sendControl((char)3));
        eof.setOnClickListener(v -> sendControl((char)4));
        history.setOnClickListener(v -> showHistory());
        prev.setOnClickListener(v -> recall(1));
        next.setOnClickListener(v -> recall(-1));
        shortcuts.setOnClickListener(v -> showCommands());
        copy.setOnClickListener(v -> {
            ClipboardManager clipboard = screen.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("TV shell output", buffer.snapshot()));
            if (Build.VERSION.SDK_INT < 33) toast("Terminal output copied");
        });
        clearOutput.setOnClickListener(v -> {
            // Only the transcript is cleared. An open shell, typed command and history stay intact.
            buffer.clearOutput();
            searchIndex = -1;
            renderOutput();
            scroll.scrollTo(0, 0);
        });
        options.setOnClickListener(this::showOptions);
        find.setOnClickListener(v -> {
            searchBar.setVisibility(View.VISIBLE);
            search.requestFocus();
            screen.getSystemService(InputMethodManager.class).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
        });
        screen.findViewById(R.id.terminal_search_close).setOnClickListener(v -> {
            search.setText("");
            searchBar.setVisibility(View.GONE);
            screen.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
        });
        screen.findViewById(R.id.terminal_search_next).setOnClickListener(v -> findNext());
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            findNext();
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchIndex = -1; rendered = -1; renderOutput();
            }
            @Override public void afterTextChanged(Editable e) {}
        });
    }

    private void showCommands() {
        new AlertDialog.Builder(screen).setTitle("Common TV commands")
                .setAdapter(new CommandAdapter(COMMANDS, LABELS),
                        (dialog, index) -> fill(COMMANDS[index]))
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void showHistory() {
        List<String> entries = buffer.history();
        if (entries.isEmpty()) return;
        String[] commands = entries.toArray(new String[0]);
        new AlertDialog.Builder(screen).setTitle("Command history")
                .setAdapter(new CommandAdapter(commands, null),
                        (dialog, index) -> fill(commands[index]))
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** Separate accessible labels from monospace commands; the prompt is display-only. */
    private final class CommandAdapter extends BaseAdapter {
        private final String[] commands, labels;
        CommandAdapter(String[] commands, String[] labels) {
            this.commands = commands;
            this.labels = labels;
        }
        @Override public int getCount() { return commands.length; }
        @Override public String getItem(int position) { return commands[position]; }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled == null ? LayoutInflater.from(screen)
                    .inflate(R.layout.terminal_command_item, parent, false) : recycled;
            TextView heading = row.findViewById(R.id.command_heading);
            heading.setVisibility(labels == null ? View.GONE : View.VISIBLE);
            heading.setText(labels == null ? "" : labels[position]);
            TextView code = row.findViewById(R.id.command_code);
            code.setTypeface(Typeface.MONOSPACE);
            code.setText(commands[position]);
            ((TextView)row.findViewById(R.id.command_prompt)).setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            return row;
        }
    }

    private void fill(String command) {
        historyIndex = -1;
        input.setText(command);
        input.setSelection(input.length());
        input.requestFocus();
        updateActions();
    }

    private void recall(int step) {
        List<String> commands = buffer.history();
        if (historyIndex == -1 && step > 0) historyDraft = input.getText().toString();
        historyIndex = Math.max(-1, Math.min(commands.size() - 1, historyIndex + step));
        input.setText(historyIndex < 0 ? historyDraft : commands.get(historyIndex));
        input.setSelection(input.length());
        input.requestFocus();
        updateActions();
    }

    private void sendControl(char control) {
        try {
            if (service != null) service.shellControl(control);
        } catch (IllegalArgumentException error) { toast(error.getMessage()); }
    }

    private void submit() {
        if (running && !interactive) { stop.run(); return; }
        if (!run.isEnabled()) return;
        try {
            String typed = input.getText().toString();
            if (!interactive && typed.trim().equals("adb shell")) {
                openShell.run();
                setEnabled(shell, false);
                setEnabled(run, false);
                input.setText("");
                return;
            }
            String command = interactive ? typed : TerminalBuffer.normalize(typed);
            execute.accept(command);
            if (!interactive) setEnabled(run, false);
            input.setText("");
            input.setError(null);
            historyIndex = -1;
            updateActions();
        } catch (IllegalArgumentException error) {
            input.setError(error.getMessage());
        }
    }

    void render(TransferService service) {
        this.service = service;
        boolean connected = service != null && service.connected();
        boolean busy = service != null && service.busy();
        running = service != null && service.terminalBusy();
        interactive = service != null && service.shellSession();
        ready = interactive && service.shellReady();
        String address = connected ? service.model + " • " + service.address : "Connect to a TV from Home.";
        if (connected && !service.online) address += " • Reconnecting";
        if (!address.contentEquals(target.getText())) target.setText(address);
        target.setTextColor(ThemePrefs.color(screen, connected && service.online ? R.color.teal : R.color.muted));
        boolean cancelling = running && service.stage.equals("Cancelling…");
        run.setText(interactive ? "Send" : running ? "Stop" : "Run");
        shell.setText(interactive ? "End shell" : "Open shell");
        setEnabled(run, !cancelling && (interactive ? ready : running || (connected && !busy)));
        setEnabled(shell, !cancelling && (interactive || (connected && !busy)));
        input.setEnabled(!busy || ready);
        input.setHint(interactive ? "Send a shell line" : "e.g. pm list packages");
        interrupt.setVisibility(interactive ? View.VISIBLE : View.GONE);
        eof.setVisibility(interactive ? View.VISIBLE : View.GONE);
        setEnabled(interrupt, ready);
        setEnabled(eof, ready);
        String info = cancelling ? "Stopping…" : interactive ? (ready ? "Live shell" : "Opening…")
                : running ? "Running…" : busy ? "TV busy" : connected ? "TV shell" : "Not connected";
        if (!info.contentEquals(status.getText())) status.setText(info);
        updateActions();
        if (output.isShown()) scheduleRefresh();
    }

    private void showOptions(View view) {
        PopupMenu menu = new PopupMenu(screen, view);
        menu.getMenu().add(0, 1, 0, "Export transcript").setEnabled(buffer.hasOutput());
        menu.getMenu().add(0, 3, 1, "Clear output and history").setEnabled(buffer.hasOutput() || buffer.hasHistory());
        menu.getMenu().add(0, 4, 2, "Text size");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    screen.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                            .putExtra(Intent.EXTRA_TITLE, "Send-App-to-TV-terminal.txt"), EXPORT);
                    return true;
                case 3:
                    new AlertDialog.Builder(screen).setTitle("Clear terminal and history?")
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton("Clear", (d, w) -> {
                                historyIndex = -1; buffer.clear(); renderOutput();
                            }).show();
                    return true;
                case 4:
                    int[] sizes = {10, 12, 14, 16, 18};
                    new AlertDialog.Builder(screen).setTitle("Terminal text size")
                            .setItems(new String[]{"10 sp", "12 sp", "14 sp", "16 sp", "18 sp"}, (d, n) -> {
                                output.setTextSize(sizes[n]);
                                screen.getPreferences(Activity.MODE_PRIVATE).edit().putInt("terminal_font", sizes[n]).apply();
                            }).show();
                    return true;
                default: return false;
            }
        });
        menu.show();
    }

    void export(Uri uri) {
        String content = buffer.snapshot();
        new Thread(() -> {
            try (OutputStream stream = screen.getContentResolver().openOutputStream(uri, "wt")) {
                if (stream == null) throw new java.io.IOException("No output stream");
                stream.write(content.getBytes(StandardCharsets.UTF_8));
                screen.runOnUiThread(() -> toast("Transcript exported"));
            } catch (Exception error) { screen.runOnUiThread(() -> toast("Could not export transcript")); }
        }, "Export terminal").start();
    }

    private void scheduleRefresh() {
        if (scheduled || rendered == buffer.version()) return;
        scheduled = true;
        output.postDelayed(() -> {
            scheduled = false;
            if (output.isShown()) renderOutput();
        }, 100);
    }

    private void findNext() {
        if (matches.isEmpty()) { toast("No matches"); return; }
        searchIndex = (searchIndex + 1) % matches.size();
        int offset = matches.get(searchIndex);
        output.post(() -> {
            if (output.getLayout() != null) scroll.smoothScrollTo(0,
                    output.getLayout().getLineTop(output.getLayout().getLineForOffset(
                            Math.min(offset, output.length()))) + output.getPaddingTop());
        });
        toast((searchIndex + 1) + " / " + matches.size() + " matches");
    }

    void renderOutput() {
        int version = buffer.version();
        if (version != rendered) {
            rendered = version;
            TerminalBuffer.Transcript transcript = buffer.transcript();
            String content = transcript.text;
            String needle = search.getText().toString();
            boolean follow = needle.isEmpty() && !scroll.canScrollVertically(1);
            SpannableString styled = new SpannableString(content);
            for (TerminalBuffer.Mark mark : transcript.marks) {
                if (mark.kind == TerminalBuffer.Kind.PHONE_LABEL || mark.kind == TerminalBuffer.Kind.COMMAND) {
                    styled.setSpan(new ForegroundColorSpan(ThemePrefs.color(screen, R.color.terminal_command_ink)),
                            mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new StyleSpan(Typeface.BOLD), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new CommandBand(ThemePrefs.color(screen, R.color.terminal_command_surface)),
                            mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (mark.kind == TerminalBuffer.Kind.PHONE_LABEL)
                        styled.setSpan(new RelativeSizeSpan(.86f), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (mark.kind == TerminalBuffer.Kind.TV_LABEL) {
                    styled.setSpan(new ForegroundColorSpan(ThemePrefs.color(screen, R.color.terminal_output_label)),
                            mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new StyleSpan(Typeface.BOLD), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new RelativeSizeSpan(.86f), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    styled.setSpan(new ForegroundColorSpan(ThemePrefs.color(screen, R.color.muted)),
                            mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    styled.setSpan(new RelativeSizeSpan(.88f), mark.start, mark.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            matches.clear();
            if (!needle.isEmpty()) {
                for (int i = 0; i + needle.length() <= content.length() && matches.size() < 1000; i++) {
                    if (content.regionMatches(true, i, needle, 0, needle.length())) {
                        matches.add(i);
                        styled.setSpan(new BackgroundColorSpan(0x66E0A125), i, i + needle.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        i += needle.length() - 1;
                    }
                }
                if (searchIndex >= matches.size()) searchIndex = -1;
            }
            output.setText(styled);
            empty.setVisibility(content.isEmpty() ? View.VISIBLE : View.GONE);
            if (follow) scroll.post(() -> scroll.scrollTo(0, output.getBottom()));
        }
        updateActions();
    }

    private static final class CommandBand implements LineBackgroundSpan {
        private final int color;
        CommandBand(int color) { this.color = color; }

        @Override public void drawBackground(Canvas canvas, Paint paint, int left, int right,
                int top, int baseline, int bottom, CharSequence text, int start, int end, int lineNumber) {
            int oldColor = paint.getColor();
            Paint.Style oldStyle = paint.getStyle();
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(left, top, right, bottom, paint);
            paint.setStyle(oldStyle);
            paint.setColor(oldColor);
        }
    }

    private void updateActions() {
        setEnabled(clearOutput, buffer.hasOutput());
        setEnabled(copy, buffer.hasOutput());
        setEnabled(find, buffer.hasOutput());
        setEnabled(shortcuts, input.isEnabled());
        boolean recall = input.isEnabled() && buffer.hasHistory();
        setEnabled(history, recall);
        setEnabled(prev, recall && historyIndex < buffer.history().size() - 1);
        setEnabled(next, recall && historyIndex >= 0);
    }

    private void toast(String message) { Toast.makeText(screen, message, Toast.LENGTH_SHORT).show(); }
    private static void setEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : .45f);
    }

    String draft() { return input.getText().toString(); }
    void restoreDraft(String draft) { if (draft != null) input.setText(draft); }
}
