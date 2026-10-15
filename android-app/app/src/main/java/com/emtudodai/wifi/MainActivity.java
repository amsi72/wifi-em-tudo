package com.emtudodai.wifi;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfDocument;
import android.hardware.Camera;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.InvertedLuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

public class MainActivity extends Activity {
    private LinearLayout root, listBox;
    private EditText search;
    private final ArrayList<Net> nets = new ArrayList<>();
    private final ArrayList<AlertDialog> openDialogs = new ArrayList<>();
    private SharedPreferences prefs;
    private CancellationSignal cancellationSignal;
    private AlertDialog activeScannerDialog;
    private boolean dark = false;
    private boolean isUnlocked = false;
    private boolean suppressRelock = false;
    private boolean showingNetworkDetail = false;

    private String pendingBackupPassword = "";
    private String pendingExportFormat = "json";

    private static final int REQUEST_DEVICE_CREDENTIAL = 7401;
    private static final int REQUEST_CAMERA_PERMISSION = 7402;
    private static final int REQUEST_SHARE_WIFI = 7403;
    private static final int REQUEST_PICK_GALLERY_QR = 7404;
    private static final int REQUEST_EXPORT_FILE = 7405;
    private static final int REQUEST_CREATE_BACKUP = 7406;
    private static final int REQUEST_IMPORT_BACKUP = 7407;

    private static final String DEFAULT_APP_PASSWORD = "98074";

    private String getAppPassword() {
        return prefs.getString("app_password", DEFAULT_APP_PASSWORD);
    }

    private int bg() { return dark ? Color.rgb(18, 24, 35) : Color.rgb(247, 248, 250); }
    private int card() { return dark ? Color.rgb(35, 43, 57) : Color.WHITE; }
    private int fg() { return dark ? Color.rgb(245, 247, 250) : Color.rgb(25, 32, 43); }
    private int muted() { return dark ? Color.rgb(190, 199, 212) : Color.rgb(90, 100, 115); }
    private int accent() { return dark ? Color.rgb(130, 180, 255) : Color.rgb(30, 90, 180); }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String value, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(fg());
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    @SuppressWarnings("deprecation")
    private AlertDialog.Builder themedDialogBuilder() {
        int themeRes = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        return new AlertDialog.Builder(this, themeRes);
    }

    private void trackAndShowDialog(final AlertDialog dialog) {
        if (dialog == null) return;
        openDialogs.add(dialog);
        dialog.setOnShowListener(d -> styleDialog(dialog));
        dialog.setOnDismissListener(d -> openDialogs.remove(dialog));
        dialog.show();
    }

    private void dismissAllOpenDialogs() {
        for (AlertDialog d : new ArrayList<>(openDialogs)) {
            try {
                if (d != null && d.isShowing()) {
                    d.dismiss();
                }
            } catch (Exception ignored) { }
        }
        openDialogs.clear();
        if (activeScannerDialog != null && activeScannerDialog.isShowing()) {
            try {
                activeScannerDialog.dismiss();
            } catch (Exception ignored) { }
            activeScannerDialog = null;
        }
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog == null) return;
        try {
            if (dialog.getWindow() != null) {
                GradientDrawable winBg = new GradientDrawable();
                winBg.setShape(GradientDrawable.RECTANGLE);
                winBg.setCornerRadius(dp(18));
                winBg.setColor(card());
                winBg.setStroke(dp(1), accent());
                dialog.getWindow().setBackgroundDrawable(winBg);
            }
            Button pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                pos.setTextColor(accent());
                pos.setAllCaps(false);
                pos.setTextSize(15);
            }
            Button neg = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) {
                neg.setTextColor(muted());
                neg.setAllCaps(false);
                neg.setTextSize(15);
            }
            Button neu = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (neu != null) {
                neu.setTextColor(accent());
                neu.setAllCaps(false);
                neu.setTextSize(15);
            }
        } catch (Exception ignored) { }
    }

    private EditText createThemedEditText(String hint) {
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setTextSize(16);
        et.setHint(hint);
        et.setTextColor(fg());
        et.setHintTextColor(muted());
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(10));
        bg.setColor(bg());
        bg.setStroke(dp(1), accent());
        et.setBackground(bg);
        et.setPadding(dp(14), dp(10), dp(14), dp(10));
        return et;
    }

    private Spinner createThemedSpinner(String[] options) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, options) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(fg());
                    ((TextView) v).setTextSize(16);
                    v.setPadding(dp(10), dp(8), dp(10), dp(8));
                }
                return v;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                View v = super.getDropDownView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(fg());
                    ((TextView) v).setTextSize(16);
                    v.setBackgroundColor(card());
                    v.setPadding(dp(14), dp(12), dp(14), dp(12));
                }
                return v;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        GradientDrawable spBg = new GradientDrawable();
        spBg.setShape(GradientDrawable.RECTANGLE);
        spBg.setCornerRadius(dp(10));
        spBg.setColor(bg());
        spBg.setStroke(dp(1), accent());
        spinner.setBackground(spBg);
        return spinner;
    }

    private Button createPillButton(String label, float textSizeSp, boolean filledAccent) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setTextSize(textSizeSp);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setIncludeFontPadding(false);

        GradientDrawable pill = new GradientDrawable();
        pill.setShape(GradientDrawable.RECTANGLE);
        pill.setCornerRadius(dp(999));
        if (filledAccent) {
            pill.setColor(accent());
            btn.setTextColor(dark ? Color.rgb(18, 24, 35) : Color.WHITE);
        } else {
            pill.setColor(bg());
            pill.setStroke(dp(1), accent());
            btn.setTextColor(fg());
        }
        btn.setBackground(pill);
        btn.setPadding(dp(6), 0, dp(6), 0);
        return btn;
    }

    private FrameLayout createWatermarkedScreenContainer(View foregroundContent) {
        FrameLayout container = new FrameLayout(this);
        container.setBackgroundColor(bg());

        int hatId = getResources().getIdentifier("chapeu", "drawable", getPackageName());
        if (hatId != 0) {
            ImageView watermark = new ImageView(this);
            watermark.setImageResource(hatId);
            watermark.setScaleType(ImageView.ScaleType.FIT_CENTER);
            watermark.clearColorFilter();
            watermark.setAlpha(dark ? 0.04f : 0.05f);
            FrameLayout.LayoutParams wmParams = new FrameLayout.LayoutParams(dp(340), dp(340));
            wmParams.gravity = Gravity.CENTER;
            wmParams.topMargin = dp(40);
            container.addView(watermark, wmParams);
        }

        container.addView(foregroundContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return container;
    }

    private void applySafeWindowInsets(final View targetView, final int baseLeft, final int baseTop, final int baseRight, final int baseBottom) {
        targetView.setPadding(baseLeft, baseTop, baseRight, baseBottom);
        if (Build.VERSION.SDK_INT >= 23) {
            targetView.setOnApplyWindowInsetsListener((v, insets) -> {
                int sysTop = insets.getSystemWindowInsetTop();
                int sysBottom = insets.getSystemWindowInsetBottom();
                int finalTop = Math.max(baseTop, sysTop + dp(16));
                int finalBottom = baseBottom + (sysBottom > 0 ? sysBottom : 0);
                v.setPadding(baseLeft, finalTop, baseRight, finalBottom);
                return insets;
            });
        }
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("wifi", MODE_PRIVATE);
        dark = prefs.getBoolean("dark_theme", false);
        load();
        showAuth(true);
    }

    @Override
    public void onBackPressed() {
        if (isUnlocked && showingNetworkDetail) {
            showingNetworkDetail = false;
            String q = (search != null && search.getText() != null) ? search.getText().toString() : "";
            render(q);
            return;
        }
        super.onBackPressed();
    }

    private void resetScreenAndLock() {
        isUnlocked = false;
        showingNetworkDetail = false;
        cancelActiveBiometricSignal();
        dismissAllOpenDialogs();
        if (search != null) {
            search.setText("");
            search.clearFocus();
        }
        if (listBox != null) {
            listBox.removeAllViews();
        }
        showAuth(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!suppressRelock && !isChangingConfigurations()) {
            resetScreenAndLock();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!suppressRelock && !isChangingConfigurations()) {
            resetScreenAndLock();
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (!isUnlocked && !suppressRelock) {
            showAuth(true);
        }
    }

    private void load() {
        nets.clear();
        try {
            boolean alreadyInitialized = prefs.getBoolean("db_initialized", false) || prefs.contains("nets");
            String data = prefs.getString("nets", "");

            if (!alreadyInitialized) {
                int id = getResources().getIdentifier("redes", "raw", getPackageName());
                if (id == 0) {
                    Toast.makeText(this, "Arquivo redes.json não encontrado em res/raw.", Toast.LENGTH_LONG).show();
                    return;
                }
                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        getResources().openRawResource(id), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                }
                data = sb.toString();
                prefs.edit()
                        .putString("nets", data)
                        .putBoolean("db_initialized", true)
                        .apply();
            }

            if (data == null || data.trim().isEmpty()) {
                return;
            }

            JSONArray array = new JSONArray(data);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                JSONArray security = obj.optJSONArray("security");
                String sec = (security != null && security.length() >
