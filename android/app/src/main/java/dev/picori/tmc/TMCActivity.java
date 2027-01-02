package dev.picori.tmc;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Color;

import org.libsdl.app.SDLActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/**
 * Project Picori — Android shell plus an optional on-screen diagnostics panel.
 * The panel is intentionally collapsed by default so it never obstructs play.
 */
public class TMCActivity extends SDLActivity {
    private static final int IMMERSIVE_FLAGS =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
    private static final int REQUEST_EXPORT_LOG = 7401;

    private final Handler diagnosticHandler = new Handler(Looper.getMainLooper());
    private TextView diagnosticText;
    private TextView diagnosticToggle;
    private File activeLogFile;
    private String exportStatus = "Export has not been requested.";

    private final Runnable diagnosticRefresh = new Runnable() {
        @Override public void run() {
            refreshDiagnostics();
            diagnosticHandler.postDelayed(this, 1500);
        }
    };

    @Override
    protected String[] getLibraries() {
        return new String[] { "main" };
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setSystemUiVisibility(IMMERSIVE_FLAGS);
        mFullscreenModeActive = true;
        installDiagnosticsPanel();
        diagnosticHandler.post(diagnosticRefresh);
    }

    private void installDiagnosticsPanel() {
        View decor = getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(12, 8, 12, 8);
        panel.setBackgroundColor(Color.argb(225, 12, 18, 28));

        diagnosticText = new TextView(this);
        diagnosticText.setTextColor(Color.WHITE);
        diagnosticText.setTextSize(11);
        diagnosticText.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagnosticText.setMaxLines(12);
        panel.addView(diagnosticText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button export = new Button(this);
        export.setText("Export diagnostic log");
        export.setOnClickListener(v -> beginLogExport());
        panel.addView(export, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button close = new Button(this);
        close.setText("Hide diagnostics");
        close.setOnClickListener(v -> {
            panel.setVisibility(View.GONE);
            diagnosticToggle.setVisibility(View.VISIBLE);
        });
        panel.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        ((ViewGroup) decor).addView(panel, panelParams);
        panel.setVisibility(View.GONE);

        diagnosticToggle = new TextView(this);
        diagnosticToggle.setText("PICORI DIAG");
        diagnosticToggle.setTextColor(Color.WHITE);
        diagnosticToggle.setTextSize(12);
        diagnosticToggle.setPadding(14, 9, 14, 9);
        diagnosticToggle.setBackgroundColor(Color.argb(210, 12, 18, 28));
        diagnosticToggle.setOnClickListener(v -> {
            panel.setVisibility(View.VISIBLE);
            diagnosticToggle.setVisibility(View.GONE);
            refreshDiagnostics();
        });
        FrameLayout.LayoutParams toggleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        ((ViewGroup) decor).addView(diagnosticToggle, toggleParams);
    }

    private File findDiagnosticLog() {
        File downloads = new File("/sdcard/Download/picori-diagnostic.log");
        if (downloads.isFile() && downloads.canRead()) return downloads;

        File external = getExternalFilesDir(null);
        if (external != null) {
            File appExternal = new File(external, "picori-diagnostic.log");
            if (appExternal.isFile() && appExternal.canRead()) return appExternal;
        }

        File privateFile = new File(getFilesDir(), "picori-diagnostic.log");
        if (privateFile.isFile() && privateFile.canRead()) return privateFile;

        File working = new File("picori-diagnostic.log");
        if (working.isFile() && working.canRead()) return working;
        return null;
    }

    private String readLogTail(File file) {
        if (file == null) return "No diagnostic file found yet.\nStart the app and open a ROM to record the failing transition.";
        ArrayDeque<String> tail = new ArrayDeque<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (tail.size() == 10) tail.removeFirst();
                tail.addLast(line);
            }
        } catch (Exception e) {
            return "Log found but could not be read:\n" + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        StringBuilder out = new StringBuilder();
        for (String line : tail) out.append(line).append('\n');
        return out.length() == 0 ? "Log file exists but is currently empty." : out.toString();
    }

    private void refreshDiagnostics() {
        if (diagnosticText == null) return;
        activeLogFile = findDiagnosticLog();
        String path = activeLogFile == null ? "not found" : activeLogFile.getAbsolutePath();
        String size = activeLogFile == null ? "—" : activeLogFile.length() + " bytes";
        diagnosticText.setText(
                "PROJECT PICORI — DIAGNOSTICS\n"
                + "Device: " + Build.MANUFACTURER + " " + Build.MODEL + "\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Log: " + path + "\n"
                + "Size: " + size + "\n"
                + "Export: " + exportStatus + "\n"
                + "------------------------------\n"
                + readLogTail(activeLogFile));
    }

    private void beginLogExport() {
        activeLogFile = findDiagnosticLog();
        if (activeLogFile == null) {
            exportStatus = "No log file exists yet.";
            refreshDiagnostics();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, "picori-diagnostic.log");
        try {
            startActivityForResult(intent, REQUEST_EXPORT_LOG);
        } catch (Exception e) {
            exportStatus = "Could not open save dialog: " + e.getMessage();
            refreshDiagnostics();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_EXPORT_LOG) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            exportStatus = "Export cancelled.";
            refreshDiagnostics();
            return;
        }
        Uri destination = data.getData();
        activeLogFile = findDiagnosticLog();
        if (activeLogFile == null) {
            exportStatus = "Log disappeared before export.";
            refreshDiagnostics();
            return;
        }
        try (InputStream in = new FileInputStream(activeLogFile);
             OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
            if (out == null) throw new java.io.IOException("Could not open selected destination.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.flush();
            exportStatus = "Saved successfully.";
        } catch (Exception e) {
            exportStatus = "Export failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        refreshDiagnostics();
    }

    @Override
    protected void onDestroy() {
        diagnosticHandler.removeCallbacks(diagnosticRefresh);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) getWindow().getDecorView().setSystemUiVisibility(IMMERSIVE_FLAGS);
    }
}
