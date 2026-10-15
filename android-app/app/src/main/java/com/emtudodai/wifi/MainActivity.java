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
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
    private static final int REQUEST_SEND_RECOVERY_EMAIL = 7408;

    private boolean hasAppPasswordConfigured() {
        String custom = prefs.getString("app_password_custom", "");
        if (custom != null && !custom.trim().isEmpty()) return true;
        String legacy = prefs.getString("app_password", "");
        return legacy != null && !legacy.trim().isEmpty();
    }

    private String getAppPassword() {
        String custom = prefs.getString("app_password_custom", "");
        if (custom != null && !custom.trim().isEmpty()) return custom.trim();
        String legacy = prefs.getString("app_password", "");
        return legacy != null ? legacy.trim() : "";
    }

    private String getRecoveryEmail() {
        return prefs.getString("app_recovery_email", "");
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

    // Desenho vetorial nítido e de alto destaque para o Cadeado (sem depender de emoji do sistema)
    private ImageView createHighlightedLockButton(int sizeDp) {
        ImageView lockView = new ImageView(this);
        final int fillBg = dark ? Color.rgb(255, 193, 7) : Color.rgb(21, 101, 192);
        final int borderCol = dark ? Color.rgb(255, 238, 88) : Color.rgb(100, 181, 246);
        final int iconCol = dark ? Color.rgb(18, 24, 35) : Color.WHITE;

        Drawable lockDrawable = new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                RectF bounds = new RectF(getBounds());
                float cx = bounds.centerX();
                float cy = bounds.centerY();
                float r = Math.min(bounds.width(), bounds.height()) / 2f - dp(1.5f);

                // Fundo circular bem destacado
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(fillBg);
                canvas.drawCircle(cx, cy, r, paint);

                // Contorno brilhante
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.8f));
                paint.setColor(borderCol);
                canvas.drawCircle(cx, cy, r, paint);

                // Corpo do cadeado
                float bodyW = r * 0.86f;
                float bodyH = r * 0.68f;
                float bodyLeft = cx - bodyW / 2f;
                float bodyTop = cy - bodyH * 0.12f;
                RectF bodyRect = new RectF(bodyLeft, bodyTop, bodyLeft + bodyW, bodyTop + bodyH);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(iconCol);
                canvas.drawRoundRect(bodyRect, dp(2.5f), dp(2.5f), paint);

                // haste superior (arco) do cadeado
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2.2f));
                paint.setColor(iconCol);
                float shackleW = bodyW * 0.62f;
                float shackleH = bodyH * 0.72f;
                RectF arcRect = new RectF(
                        cx - shackleW / 2f,
                        bodyTop - shackleH * 0.68f,
                        cx + shackleW / 2f,
                        bodyTop + shackleH * 0.32f
                );
                canvas.drawArc(arcRect, 180f, 180f, false, paint);

                // Detalhe central da fechadura
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(fillBg);
                canvas.drawCircle(cx, bodyRect.centerY(), dp(1.6f), paint);
            }

            @Override
            public void setAlpha(int alpha) { paint.setAlpha(alpha); }

            @Override
            public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }

            @Override
            @SuppressWarnings("deprecation")
            public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };

        lockView.setImageDrawable(lockDrawable);
        lockView.setContentDescription("Bloquear aplicativo imediatamente");
        lockView.setOnClickListener(v -> resetScreenAndLock());
        lockView.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return lockView;
    }

    // Cabeçalho de diálogo com título e o pequeno cadeado destacado no canto superior direito
    private FrameLayout createDialogHeaderWithLock(String titleText, boolean centerTitle) {
        FrameLayout header = new FrameLayout(this);
        TextView t = text(titleText, 19, true);
        if (centerTitle) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(34), 0, dp(34), dp(6));
        } else {
            t.setPadding(0, 0, dp(34), dp(6));
        }
        header.addView(t, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView lockBtn = createHighlightedLockButton(28);
        FrameLayout.LayoutParams lockLp = new FrameLayout.LayoutParams(dp(28), dp(28));
        lockLp.gravity = Gravity.TOP | Gravity.END;
        lockLp.topMargin = dp(2);
        header.addView(lockBtn, lockLp);
        return header;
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
        verifyAndPreserveExistingInstallation();
        load();
        if (!hasAppPasswordConfigured()) {
            showInitialPasswordSetupScreen();
        } else {
            showAuth(true);
        }
    }

    // =========================================================================
    // ROTINA DE VERIFICAÇÃO E PRESERVAÇÃO DE DADOS EM ATUALIZAÇÕES DO APK
    // Verifica se o aplicativo já está instalado com senha e banco de redes,
    // preservando e migrando de forma não-destrutiva todos os dados existentes.
    // =========================================================================
    private void verifyAndPreserveExistingInstallation() {
        try {
            SharedPreferences.Editor editor = prefs.edit();
            boolean updated = false;

            String currentVersion = "2.0";
            try {
                PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
                if (pInfo.versionName != null) currentVersion = pInfo.versionName;
            } catch (Exception ignored) { }

            // 1. Preservação da senha do aplicativo caso já exista de instalação anterior
            String customPass = prefs.getString("app_password_custom", "");
            String legacyPass = prefs.getString("app_password", "");
            if ((customPass == null || customPass.trim().isEmpty())
                    && legacyPass != null && !legacyPass.trim().isEmpty()) {
                editor.putString("app_password_custom", legacyPass.trim());
                updated = true;
            } else if (customPass != null && !customPass.trim().isEmpty()
                    && (legacyPass == null || legacyPass.trim().isEmpty())) {
                editor.putString("app_password", customPass.trim());
                updated = true;
            }

            // 2. Preservação integral do banco de redes Wi-Fi sem nunca sobrescrever ou apagar
            String userDb = prefs.getString("nets_user_db", "");
            String mainDb = prefs.getString("nets", "");

            boolean hasUserDb = userDb != null && !userDb.trim().isEmpty() && !userDb.trim().equals("[]");
            boolean hasMainDb = mainDb != null && !mainDb.trim().isEmpty() && !mainDb.trim().equals("[]");

            if (!hasUserDb && hasMainDb) {
                editor.putString("nets_user_db", mainDb);
                editor.putBoolean("db_initialized", true);
                updated = true;
            } else if (hasUserDb && !hasMainDb) {
                editor.putString("nets", userDb);
                editor.putBoolean("db_initialized", true);
                updated = true;
            } else if (hasUserDb && hasMainDb && !userDb.equals(mainDb)) {
                Map<String, JSONObject> mergedMap = new LinkedHashMap<>();
                JSONArray arrMain = new JSONArray(mainDb);
                for (int i = 0; i < arrMain.length(); i++) {
                    JSONObject o = arrMain.optJSONObject(i);
                    if (o != null) {
                        String s = o.optString("ssid", "").trim();
                        if (!s.isEmpty()) mergedMap.put(s.toLowerCase(Locale.ROOT), o);
                    }
                }
                JSONArray arrUser = new JSONArray(userDb);
                for (int i = 0; i < arrUser.length(); i++) {
                    JSONObject o = arrUser.optJSONObject(i);
                    if (o != null) {
                        String s = o.optString("ssid", "").trim();
                        if (!s.isEmpty()) mergedMap.put(s.toLowerCase(Locale.ROOT), o);
                    }
                }
                JSONArray finalMerged = new JSONArray();
                for (JSONObject o : mergedMap.values()) {
                    finalMerged.put(o);
                }
                String mergedStr = finalMerged.toString();
                editor.putString("nets_user_db", mergedStr);
                editor.putString("nets", mergedStr);
                editor.putBoolean("db_initialized", true);
                updated = true;
            }

            String lastVer = prefs.getString("last_installed_version", "");
            if (!currentVersion.equals(lastVer)) {
                editor.putString("last_installed_version", currentVersion);
                updated = true;
            }

            if (updated) {
                editor.apply();
            }
        } catch (Exception ignored) { }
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
        if (!hasAppPasswordConfigured()) {
            showInitialPasswordSetupScreen();
        } else {
            showAuth(false);
        }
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
            if (!hasAppPasswordConfigured()) {
                showInitialPasswordSetupScreen();
            } else {
                showAuth(true);
            }
        }
    }

    private void load() {
        nets.clear();
        try {
            String data = prefs.getString("nets_user_db", "");
            if (data == null || data.trim().isEmpty()) {
                data = prefs.getString("nets", "");
            }
            if (data == null || data.trim().isEmpty()) {
                return;
            }

            JSONArray array = new JSONArray(data);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                JSONArray security = obj.optJSONArray("security");
                String sec = (security != null && security.length() > 0)
                        ? security.optString(0, "WPA2")
                        : obj.optString("security", "WPA2");
                String ssid = obj.optString("ssid", "").trim();
                if (!ssid.isEmpty()) {
                    String pass = obj.optString("password", "");
                    if (sec == null || sec.trim().isEmpty()) {
                        sec = pass.isEmpty() ? "nopass" : "WPA2";
                    }
                    Net net = new Net(ssid, sec, pass);
                    net.hidden = obj.optBoolean("hidden", false);
                    nets.add(net);
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível ler o banco de redes.", Toast.LENGTH_LONG).show();
        }
    }

    // =========================================================================
    // CONFIGURAÇÃO INICIAL DE SENHA E E-MAIL (APENAS QUANDO NÃO HÁ SENHA PRÉVIA)
    // =========================================================================

    private void showInitialPasswordSetupScreen() {
        isUnlocked = false;
        showingNetworkDetail = false;
        cancelActiveBiometricSignal();

        LinearLayout setupRoot = new LinearLayout(this);
        setupRoot.setOrientation(LinearLayout.VERTICAL);
        setupRoot.setGravity(Gravity.CENTER);
        setupRoot.setBackgroundColor(Color.TRANSPARENT);
        applySafeWindowInsets(setupRoot, dp(20), dp(44), dp(20), dp(24));

        LinearLayout setupCard = new LinearLayout(this);
        setupCard.setOrientation(LinearLayout.VERTICAL);
        setupCard.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardDrawable = new GradientDrawable();
        cardDrawable.setShape(GradientDrawable.RECTANGLE);
        cardDrawable.setCornerRadius(dp(20));
        cardDrawable.setColor(card());
        cardDrawable.setStroke(dp(1), accent());
        setupCard.setBackground(cardDrawable);
        setupCard.setPadding(dp(22), dp(24), dp(22), dp(24));

        int logoId = getResources().getIdentifier("logo_em_tudo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(90));
            logoLp.bottomMargin = dp(10);
            setupCard.addView(logo, logoLp);
        }

        TextView title = text("Configurar Senha de Acesso", 20, true);
        title.setGravity(Gravity.CENTER);
        setupCard.addView(title);

        TextView desc = text("Crie uma senha para o aplicativo e informe um e-mail para recuperação caso não se lembre dela.", 14, false);
        desc.setTextColor(muted());
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.bottomMargin = dp(14);
        setupCard.addView(desc, descLp);

        final EditText passInput = createThemedEditText("Crie a senha do aplicativo");
        passInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.bottomMargin = dp(10);
        setupCard.addView(passInput, lp1);

        final EditText confirmInput = createThemedEditText("Confirme a senha");
        confirmInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.bottomMargin = dp(10);
        setupCard.addView(confirmInput, lp2);

        final EditText emailInput = createThemedEditText("E-mail para recuperação de senha");
        emailInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp3.bottomMargin = dp(18);
        setupCard.addView(emailInput, lp3);

        Button saveBtn = createPillButton("Salvar e entrar", 16f, true);
        saveBtn.setOnClickListener(v -> {
            String p1 = passInput.getText() != null ? passInput.getText().toString().trim() : "";
            String p2 = confirmInput.getText() != null ? confirmInput.getText().toString().trim() : "";
            String em = emailInput.getText() != null ? emailInput.getText().toString().trim() : "";

            if (p1.isEmpty()) {
                Toast.makeText(this, "Crie uma senha para o aplicativo.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!p1.equals(p2)) {
                Toast.makeText(this, "A confirmação de senha não confere.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (em.isEmpty() || !em.contains("@")) {
                Toast.makeText(this, "Informe um e-mail válido para recuperação da senha.", Toast.LENGTH_SHORT).show();
                return;
            }

            prefs.edit()
                    .putString("app_password_custom", p1)
                    .putString("app_password", p1)
                    .putString("app_recovery_email", em)
                    .apply();
            Toast.makeText(this, "Senha configurada com sucesso!", Toast.LENGTH_SHORT).show();
            unlockApp();
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        setupCard.addView(saveBtn, btnLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(Gravity.CENTER);
        wrapper.addView(setupCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(wrapper);

        setupRoot.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(createWatermarkedScreenContainer(setupRoot));
    }

    private void showAuth() {
        showAuth(true);
    }

    private void showAuth(boolean autoPromptBiometric) {
        if (!hasAppPasswordConfigured()) {
            showInitialPasswordSetupScreen();
            return;
        }
        isUnlocked = false;
        showingNetworkDetail = false;

        LinearLayout authRoot = new LinearLayout(this);
        authRoot.setOrientation(LinearLayout.VERTICAL);
        authRoot.setGravity(Gravity.CENTER);
        authRoot.setBackgroundColor(Color.TRANSPARENT);
        applySafeWindowInsets(authRoot, dp(20), dp(44), dp(20), dp(24));

        LinearLayout authCard = new LinearLayout(this);
        authCard.setOrientation(LinearLayout.VERTICAL);
        authCard.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardDrawable = new GradientDrawable();
        cardDrawable.setShape(GradientDrawable.RECTANGLE);
        cardDrawable.setCornerRadius(dp(20));
        cardDrawable.setColor(card());
        cardDrawable.setStroke(dp(1), accent());
        authCard.setBackground(cardDrawable);
        authCard.setPadding(dp(22), dp(26), dp(22), dp(26));

        int logoId = getResources().getIdentifier("logo_em_tudo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
            logoLp.bottomMargin = dp(12);
            authCard.addView(logo, logoLp);
        }

        TextView title = text("Acesso protegido", 22, true);
        title.setGravity(Gravity.CENTER);
        authCard.addView(title);

        TextView desc = text("Confirme sua identidade para abrir o aplicativo.", 15, false);
        desc.setTextColor(muted());
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.bottomMargin = dp(18);
        authCard.addView(desc, descLp);

        Button btnBiometric = createPillButton("Autenticar com biometria", 16f, true);
        btnBiometric.setOnClickListener(v -> triggerBiometricPrompt());
        LinearLayout.LayoutParams bioLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        bioLp.bottomMargin = dp(18);
        authCard.addView(btnBiometric, bioLp);

        TextView altHeader = text("Outras opções de desbloqueio:", 14, false);
        altHeader.setTextColor(muted());
        altHeader.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams altHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        altHeaderLp.bottomMargin = dp(8);
        authCard.addView(altHeader, altHeaderLp);

        Button btnDeviceCred = createPillButton("Usar PIN, senha ou padrão do aparelho", 14.5f, false);
        btnDeviceCred.setOnClickListener(v -> triggerDeviceCredentialAuth());
        LinearLayout.LayoutParams altLp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        altLp1.bottomMargin = dp(10);
        authCard.addView(btnDeviceCred, altLp1);

        Button btnAppPass = createPillButton("Usar senha do aplicativo", 14.5f, false);
        btnAppPass.setOnClickListener(v -> showAppPasswordDialog());
        LinearLayout.LayoutParams altLp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        authCard.addView(btnAppPass, altLp2);

        authRoot.addView(authCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(createWatermarkedScreenContainer(authRoot));

        if (autoPromptBiometric) {
            triggerBiometricPrompt();
        }
    }

    private void cancelActiveBiometricSignal() {
        if (cancellationSignal != null && !cancellationSignal.isCanceled()) {
            try {
                cancellationSignal.cancel();
            } catch (Exception ignored) { }
        }
        cancellationSignal = null;
    }

    private void unlockApp() {
        if (isUnlocked || isFinishing()) return;
        isUnlocked = true;
        suppressRelock = false;
        showingNetworkDetail = false;
        cancelActiveBiometricSignal();
        dismissAllOpenDialogs();
        search = null;
        buildUI();
    }

    private void triggerBiometricPrompt() {
        if (Build.VERSION.SDK_INT < 28) {
            Toast.makeText(this, "Biometria requer Android 9 ou superior. Escolha uma das opções abaixo.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            cancelActiveBiometricSignal();
            BiometricPrompt.AuthenticationCallback callback = new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    runOnUiThread(() -> unlockApp());
                }

                @Override
                public void onAuthenticationFailed() {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this,
                            "Biometria não reconhecida. Tente novamente.", Toast.LENGTH_SHORT).show());
                }

                @Override
                public void onAuthenticationError(int code, CharSequence message) { }
            };
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("Em TUDO dai graças")
                    .setSubtitle("Acesso às redes Wi-Fi")
                    .setDescription("Confirme sua identidade para abrir o aplicativo.")
                    .setNegativeButton("Cancelar", getMainExecutor(), (dialog, which) -> { })
                    .build();
            cancellationSignal = new CancellationSignal();
            prompt.authenticate(cancellationSignal, getMainExecutor(), callback);
        } catch (Exception e) {
            Toast.makeText(this, "Biometria indisponível no momento. Use uma das alternativas abaixo.", Toast.LENGTH_SHORT).show();
        }
    }

    private void triggerDeviceCredentialAuth() {
        cancelActiveBiometricSignal();
        KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (Build.VERSION.SDK_INT >= 21 && keyguard != null && keyguard.isKeyguardSecure()) {
            try {
                Intent intent = keyguard.createConfirmDeviceCredentialIntent(
                        "Desbloquear aplicativo", "Confirme o PIN, a senha ou o padrão do aparelho.");
                if (intent != null) {
                    suppressRelock = true;
                    startActivityForResult(intent, REQUEST_DEVICE_CREDENTIAL);
                    return;
                }
            } catch (Exception ignored) {
                suppressRelock = false;
            }
        }
        Toast.makeText(this,
                "Este aparelho não possui PIN, senha ou padrão configurado. Use a senha do aplicativo.",
                Toast.LENGTH_LONG).show();
        showAppPasswordDialog();
    }

    private void showAppPasswordDialog() {
        cancelActiveBiometricSignal();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(6));

        TextView title = text("Usar senha do aplicativo", 18, true);
        title.setPadding(0, 0, 0, dp(4));
        box.addView(title);

        TextView msg = text("Digite a senha configurada para o aplicativo.", 14, false);
        msg.setTextColor(muted());
        msg.setPadding(0, 0, 0, dp(12));
        box.addView(msg);

        EditText input = createThemedEditText("Senha de acesso");
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(input);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setCancelable(true)
                .setPositiveButton("Entrar", null)
                .setNeutralButton("Enviar por e-mail", null)
                .setNegativeButton("Cancelar", (d, w) -> d.dismiss())
                .create();

        openDialogs.add(dialog);
        dialog.setOnDismissListener(d -> openDialogs.remove(dialog));
        dialog.setOnShowListener(d -> {
            styleDialog(dialog);
            Button enterBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            enterBtn.setOnClickListener(v -> {
                String typed = input.getText() != null ? input.getText().toString().trim() : "";
                if (getAppPassword().equals(typed)) {
                    dialog.dismiss();
                    unlockApp();
                } else {
                    input.setText("");
                    Toast.makeText(MainActivity.this, "Senha incorreta. Tente novamente.", Toast.LENGTH_SHORT).show();
                }
            });

            Button emailBtn = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (emailBtn != null) {
                emailBtn.setOnClickListener(v -> sendPasswordRecoveryEmail());
            }
        });
        dialog.show();
    }

    private void sendPasswordRecoveryEmail() {
        String email = getRecoveryEmail();
        String pass = getAppPassword();
        if (email == null || email.trim().isEmpty()) {
            Toast.makeText(this, "Nenhum e-mail de recuperação foi cadastrado. Você pode configurá-lo em Menu > Alterar senha.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent emailIntent = new Intent(Intent.ACTION_SENDTO);
            emailIntent.setData(Uri.parse("mailto:"));
            emailIntent.putExtra(Intent.EXTRA_EMAIL, new String[]{email.trim()});
            emailIntent.putExtra(Intent.EXTRA_SUBJECT, "Recuperação de Senha - Em TUDO dai graças (WiFi DB)");
            emailIntent.putExtra(Intent.EXTRA_TEXT,
                    "Olá,\n\nConforme solicitado no aplicativo Em TUDO dai graças (WiFi DB), segue o lembrete da sua senha de acesso configurada no aparelho:\n\n"
                    + "Senha do aplicativo: " + pass + "\n\n"
                    + "Envie esta mensagem para recebê-la na sua caixa de entrada (" + email + ").");
            suppressRelock = true;
            startActivityForResult(Intent.createChooser(emailIntent, "Enviar senha para " + email), REQUEST_SEND_RECOVERY_EMAIL);
        } catch (Exception e) {
            suppressRelock = false;
            Toast.makeText(this, "Não foi possível abrir o aplicativo de e-mail para enviar a senha.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        suppressRelock = false;

        if (requestCode == REQUEST_DEVICE_CREDENTIAL) {
            if (resultCode == RESULT_OK) {
                unlockApp();
            } else {
                Toast.makeText(this, "Desbloqueio do aparelho cancelado ou não confirmado.", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQUEST_PICK_GALLERY_QR) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                if (activeScannerDialog != null && activeScannerDialog.isShowing()) {
                    activeScannerDialog.dismiss();
                    activeScannerDialog = null;
                }
                decodeQrFromGalleryUri(data.getData());
            }
        } else if (requestCode == REQUEST_EXPORT_FILE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                writeExportToUri(data.getData(), pendingExportFormat);
            }
        } else if (requestCode == REQUEST_CREATE_BACKUP) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                writeBackupToUri(data.getData(), pendingBackupPassword);
            }
        } else if (requestCode == REQUEST_IMPORT_BACKUP) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                readBackupFromUri(data.getData());
            }
        }
    }

    private void buildUI() {
        showingNetworkDetail = false;

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.TRANSPARENT);
        applySafeWindowInsets(root, dp(16), dp(44), dp(16), dp(14));
        setContentView(createWatermarkedScreenContainer(root));

        FrameLayout header = new FrameLayout(this);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.topMargin = dp(6);
        headerLp.bottomMargin = dp(8);

        int logoId = getResources().getIdentifier("logo_em_tudo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams logoParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
            logoParams.gravity = Gravity.CENTER;
            logoParams.topMargin = dp(8);
            logoParams.leftMargin = dp(44);
            logoParams.rightMargin = dp(44);
            header.addView(logo, logoParams);
        }

        // Menu Hambúrguer (☰) no canto superior esquerdo
        TextView menuBtn = new TextView(this);
        menuBtn.setText("☰");
        menuBtn.setTextSize(20);
        menuBtn.setTypeface(null, Typeface.BOLD);
        menuBtn.setTextColor(fg());
        menuBtn.setGravity(Gravity.CENTER);
        GradientDrawable menuBg = new GradientDrawable();
        menuBg.setShape(GradientDrawable.OVAL);
        menuBg.setColor(card());
        menuBg.setStroke(dp(1), accent());
        menuBtn.setBackground(menuBg);
        menuBtn.setContentDescription("Menu de opções");
        menuBtn.setOnClickListener(this::showHamburgerMenu);
        FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(dp(40), dp(40));
        menuParams.gravity = Gravity.TOP | Gravity.START;
        menuParams.topMargin = dp(4);
        menuParams.leftMargin = dp(2);
        header.addView(menuBtn, menuParams);

        // Chave de alternância claro/escuro isolada no canto superior direito
        TextView themeToggle = new TextView(this);
        themeToggle.setText(dark ? "☀️" : "🌙");
        themeToggle.setTextSize(17);
        themeToggle.setGravity(Gravity.CENTER);
        GradientDrawable toggleBg = new GradientDrawable();
        toggleBg.setShape(GradientDrawable.OVAL);
        toggleBg.setColor(card());
        toggleBg.setStroke(dp(1), accent());
        themeToggle.setBackground(toggleBg);
        themeToggle.setContentDescription(dark ? "Mudar para tema claro" : "Mudar para tema escuro");
        themeToggle.setOnClickListener(v -> {
            dark = !dark;
            prefs.edit().putBoolean("dark_theme", dark).apply();
            buildUI();
        });
        FrameLayout.LayoutParams toggleParams = new FrameLayout.LayoutParams(dp(40), dp(40));
        toggleParams.gravity = Gravity.TOP | Gravity.END;
        toggleParams.topMargin = dp(4);
        toggleParams.rightMargin = dp(2);
        header.addView(themeToggle, toggleParams);

        root.addView(header, headerLp);

        // Caixa de pesquisa em formato de pílula com dica "Digite o nome da rede" e botão '✕'
        LinearLayout searchContainer = new LinearLayout(this);
        searchContainer.setOrientation(LinearLayout.HORIZONTAL);
        searchContainer.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable searchPill = new GradientDrawable();
        searchPill.setShape(GradientDrawable.RECTANGLE);
        searchPill.setCornerRadius(dp(999));
        searchPill.setColor(card());
        searchPill.setStroke(dp(1), accent());
        searchContainer.setBackground(searchPill);
        searchContainer.setPadding(dp(18), 0, dp(10), 0);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(17);
        search.setHint("Digite o nome da rede");
        search.setTextColor(fg());
        search.setHintTextColor(muted());
        search.setBackground(null);
        search.setPadding(0, dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        searchContainer.addView(search, editLp);

        final TextView clearBtn = new TextView(this);
        clearBtn.setText("✕");
        clearBtn.setTextSize(16);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setTextColor(muted());
        clearBtn.setGravity(Gravity.CENTER);
        GradientDrawable clearCircle = new GradientDrawable();
        clearCircle.setShape(GradientDrawable.OVAL);
        clearCircle.setColor(bg());
        clearBtn.setBackground(clearCircle);
        clearBtn.setVisibility(View.GONE);
        clearBtn.setContentDescription("Limpar pesquisa");
        clearBtn.setOnClickListener(v -> {
            search.setText("");
            search.requestFocus();
        });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        clearLp.rightMargin = dp(4);
        searchContainer.addView(clearBtn, clearLp);

        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        searchParams.setMargins(dp(2), dp(6), dp(2), dp(8));
        root.addView(searchContainer, searchParams);

        // Botão "Adicionar Rede" menor, centralizado e uniformizado
        Button add = createPillButton("Adicionar Rede", 14.5f, false);
        GradientDrawable addPillBg = new GradientDrawable();
        addPillBg.setShape(GradientDrawable.RECTANGLE);
        addPillBg.setCornerRadius(dp(999));
        addPillBg.setColor(card());
        addPillBg.setStroke(dp(1), accent());
        add.setBackground(addPillBg);
        add.setPadding(dp(28), 0, dp(28), 0);
        add.setOnClickListener(v -> showAddNetworkChoiceDialog());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        addParams.gravity = Gravity.CENTER_HORIZONTAL;
        addParams.setMargins(0, 0, 0, dp(8));
        root.addView(add, addParams);

        // Ícone de Cadeado posicionado abaixo de "Adicionar Rede" com cor bem destacada
        ImageView lockBelowAddBtn = createHighlightedLockButton(34);
        LinearLayout.LayoutParams lockBelowLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lockBelowLp.gravity = Gravity.CENTER_HORIZONTAL;
        lockBelowLp.setMargins(0, 0, 0, dp(10));
        root.addView(lockBelowAddBtn, lockBelowLp);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(listBox);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String textStr = s != null ? s.toString() : "";
                clearBtn.setVisibility(textStr.isEmpty() ? View.GONE : View.VISIBLE);
                render(textStr);
            }
            @Override public void afterTextChanged(Editable e) {}
        });

        render("");
    }

    private void showThemedOptionListDialog(String titleText, String[] items, final OnOptionSelectedListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(10));

        box.addView(createDialogHeaderWithLock(titleText, true));

        final AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .create();

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            Button itemBtn = createPillButton(items[i], 15f, false);
            itemBtn.setOnClickListener(v -> {
                dialog.dismiss();
                listener.onSelected(index);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            lp.bottomMargin = dp(8);
            box.addView(itemBtn, lp);
        }

        trackAndShowDialog(dialog);
    }

    private interface OnOptionSelectedListener {
        void onSelected(int which);
    }

    private void showHamburgerMenu(View anchor) {
        String[] menuItems = {
                "Listar",
                "Exportar",
                "Backup",
                "Alterar senha",
                "Excluir",
                "Sobre"
        };
        showThemedOptionListDialog("Menu", menuItems, which -> {
            if (which == 0) {
                showAllNetworksTableDialog();
            } else if (which == 1) {
                showExportOptionsDialog();
            } else if (which == 2) {
                showBackupMenuDialog();
            } else if (which == 3) {
                showChangeAppPasswordDialog();
            } else if (which == 4) {
                showDeleteDatabaseConfirmationDialog();
            } else if (which == 5) {
                showAboutDialog();
            }
        });
    }

    private void showChangeAppPasswordDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(6));

        box.addView(createDialogHeaderWithLock("Alterar senha", false));

        EditText currentPass = createThemedEditText("Senha atual");
        currentPass.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, -2);
        lp1.bottomMargin = dp(8);
        box.addView(currentPass, lp1);

        EditText newPass = createThemedEditText("Nova senha");
        newPass.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);
        lp2.bottomMargin = dp(8);
        box.addView(newPass, lp2);

        EditText confirmPass = createThemedEditText("Confirmar nova senha");
        confirmPass.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(-1, -2);
        lp3.bottomMargin = dp(8);
        box.addView(confirmPass, lp3);

        EditText emailInput = createThemedEditText("E-mail de recuperação");
        emailInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setText(getRecoveryEmail());
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(-1, -2);
        box.addView(emailInput, lp4);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", null)
                .create();

        openDialogs.add(dialog);
        dialog.setOnDismissListener(d -> openDialogs.remove(dialog));
        dialog.setOnShowListener(d -> {
            styleDialog(dialog);
            Button saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveBtn.setOnClickListener(v -> {
                String cur = currentPass.getText() != null ? currentPass.getText().toString().trim() : "";
                String nw = newPass.getText() != null ? newPass.getText().toString().trim() : "";
                String cf = confirmPass.getText() != null ? confirmPass.getText().toString().trim() : "";
                String em = emailInput.getText() != null ? emailInput.getText().toString().trim() : "";

                if (!getAppPassword().equals(cur)) {
                    Toast.makeText(MainActivity.this, "A senha atual está incorreta.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (nw.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Informe a nova senha.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!nw.equals(cf)) {
                    Toast.makeText(MainActivity.this, "A confirmação não coincide com a nova senha.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (em.isEmpty() || !em.contains("@")) {
                    Toast.makeText(MainActivity.this, "Informe um e-mail válido para recuperação.", Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.edit()
                        .putString("app_password_custom", nw)
                        .putString("app_password", nw)
                        .putString("app_recovery_email", em)
                        .apply();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "Senha e e-mail de recuperação atualizados!", Toast.LENGTH_LONG).show();
            });
        });
        dialog.show();
    }

    private void showDeleteDatabaseConfirmationDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(8));

        box.addView(createDialogHeaderWithLock("Excluir", false));

        TextView msg = text("Tem certeza de que deseja apagar todas as " + nets.size() + " redes e senhas salvas neste aplicativo?\n\nEsta ação deixará o banco de senhas vazio.", 15, false);
        msg.setTextColor(muted());
        box.addView(msg);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir tudo", (d, w) -> {
                    nets.clear();
                    save();
                    if (search != null) {
                        search.setText("");
                    }
                    if (listBox != null) {
                        listBox.removeAllViews();
                    }
                    Toast.makeText(this, "Banco de senhas excluído com sucesso.", Toast.LENGTH_LONG).show();
                })
                .create();
        trackAndShowDialog(dialog);
    }

    private TextView createTableActionIcon(String symbol, int textColor, boolean activeFill) {
        TextView btn = new TextView(this);
        btn.setText(symbol);
        btn.setTextSize(12.5f);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        if (activeFill) {
            circle.setColor(accent());
            btn.setTextColor(dark ? Color.rgb(18, 24, 35) : Color.WHITE);
        } else {
            circle.setColor(card());
            circle.setStroke(dp(1), accent());
            btn.setTextColor(textColor);
        }
        btn.setBackground(circle);
        return btn;
    }

    private void showAllNetworksTableDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(10), dp(16), dp(10), dp(8));

        final boolean[] showAllPasswords = {false};
        final Set<Net> revealedRows = new HashSet<>();

        FrameLayout topHeader = new FrameLayout(this);
        final TextView title = text("Todas as redes (" + nets.size() + ")", 19, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(34), 0, dp(34), dp(10));
        topHeader.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView lockDialogBtn = createHighlightedLockButton(28);
        FrameLayout.LayoutParams lockLp = new FrameLayout.LayoutParams(dp(28), dp(28));
        lockLp.gravity = Gravity.TOP | Gravity.END;
        lockLp.topMargin = dp(2);
        topHeader.addView(lockDialogBtn, lockLp);
        container.addView(topHeader);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(8), dp(6), dp(6), dp(6));
        GradientDrawable headerBg = new GradientDrawable();
        headerBg.setShape(GradientDrawable.RECTANGLE);
        headerBg.setCornerRadius(dp(8));
        headerBg.setColor(bg());
        headerBg.setStroke(dp(1), accent());
        headerRow.setBackground(headerBg);

        TextView colSsid = text("Rede (SSID)", 13, true);
        colSsid.setTextColor(accent());
        colSsid.setPadding(0, 0, dp(4), 0);

        TextView colPass = text("Senha", 13, true);
        colPass.setTextColor(accent());
        colPass.setPadding(0, 0, dp(4), 0);

        LinearLayout colActBox = new LinearLayout(this);
        colActBox.setOrientation(LinearLayout.HORIZONTAL);
        colActBox.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        final TextView masterEyeBtn = createTableActionIcon("👁", accent(), false);
        masterEyeBtn.setContentDescription("Exibir ou ocultar todas as senhas");
        LinearLayout.LayoutParams masterEyeLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        colActBox.addView(masterEyeBtn, masterEyeLp);

        headerRow.addView(colSsid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        headerRow.addView(colPass, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
        headerRow.addView(colActBox, new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = dp(6);
        container.addView(headerRow, headerLp);

        final ScrollView scroll = new ScrollView(this);
        final LinearLayout rowsBox = new LinearLayout(this);
        rowsBox.setOrientation(LinearLayout.VERTICAL);

        final AlertDialog dialog = themedDialogBuilder()
                .setView(container)
                .setPositiveButton("Fechar", null)
                .create();

        final Runnable[] rebuildTableRef = new Runnable[1];
        rebuildTableRef[0] = () -> {
            final int savedScrollY = scroll.getScrollY();
            rowsBox.removeAllViews();
            title.setText("Todas as redes (" + nets.size() + ")");

            GradientDrawable masterEyeCircle = new GradientDrawable();
            masterEyeCircle.setShape(GradientDrawable.OVAL);
            if (showAllPasswords[0]) {
                masterEyeCircle.setColor(accent());
                masterEyeBtn.setTextColor(dark ? Color.rgb(18, 24, 35) : Color.WHITE);
            } else {
                masterEyeCircle.setColor(card());
                masterEyeCircle.setStroke(dp(1), accent());
                masterEyeBtn.setTextColor(accent());
            }
            masterEyeBtn.setBackground(masterEyeCircle);

            ArrayList<Net> sorted = new ArrayList<>(nets);
            Collections.sort(sorted, (a, b) -> a.ssid.compareToIgnoreCase(b.ssid));

            for (int i = 0; i < sorted.size(); i++) {
                final Net n = sorted.get(i);
                final boolean isRowRevealed = showAllPasswords[0] || revealedRows.contains(n);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(6), dp(8));

                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setShape(GradientDrawable.RECTANGLE);
                rowBg.setCornerRadius(dp(8));
                rowBg.setColor((i % 2 == 0) ? bg() : card());
                row.setBackground(rowBg);

                TextView c1 = new TextView(this);
                c1.setText(n.ssid);
                c1.setTextSize(13.5f);
                c1.setTypeface(null, Typeface.BOLD);
                c1.setTextColor(fg());
                c1.setPadding(0, 0, dp(4), 0);

                TextView c3 = new TextView(this);
                String passDisplay;
                if (n.pass.isEmpty()) {
                    passDisplay = "(sem senha)";
                } else if (isRowRevealed) {
                    passDisplay = n.pass;
                } else {
                    passDisplay = "••••••••";
                }
                c3.setText(passDisplay);
                c3.setTextSize(12.5f);
                c3.setTextColor(isRowRevealed ? fg() : muted());
                c3.setPadding(0, 0, dp(4), 0);

                // 3 Ícones de ação na linha: Olho da linha (👁), Lápis (✎) e Excluir (✕)
                LinearLayout actionsCell = new LinearLayout(this);
                actionsCell.setOrientation(LinearLayout.HORIZONTAL);
                actionsCell.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

                TextView rowEyeIcon = createTableActionIcon("👁", accent(), revealedRows.contains(n));
                rowEyeIcon.setContentDescription("Mostrar ou ocultar senha desta rede");
                rowEyeIcon.setOnClickListener(v -> {
                    if (revealedRows.contains(n)) {
                        revealedRows.remove(n);
                    } else {
                        revealedRows.add(n);
                    }
                    rebuildTableRef[0].run();
                });
                LinearLayout.LayoutParams rowEyeLp = new LinearLayout.LayoutParams(dp(26), dp(26));
                rowEyeLp.rightMargin = dp(4);

                TextView editIcon = createTableActionIcon("✎", accent(), false);
                editIcon.setContentDescription("Editar rede");
                editIcon.setOnClickListener(v -> editDialogFromList(n, rebuildTableRef[0]));
                LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(26), dp(26));
                editLp.rightMargin = dp(4);

                TextView delIcon = createTableActionIcon("✕", fg(), false);
                delIcon.setContentDescription("Excluir rede");
                delIcon.setOnClickListener(v -> confirmDeleteFromList(n, rebuildTableRef[0]));
                LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(26), dp(26));

                actionsCell.addView(rowEyeIcon, rowEyeLp);
                actionsCell.addView(editIcon, editLp);
                actionsCell.addView(delIcon, delLp);

                row.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
                row.addView(c3, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
                row.addView(actionsCell, new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));

                row.setOnClickListener(v -> {
                    dialog.dismiss();
                    showNetwork(n);
                });

                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(4);
                rowsBox.addView(row, rowLp);
            }

            scroll.post(() -> scroll.scrollTo(0, savedScrollY));
        };

        masterEyeBtn.setOnClickListener(v -> {
            showAllPasswords[0] = !showAllPasswords[0];
            rebuildTableRef[0].run();
        });

        rebuildTableRef[0].run();

        scroll.addView(rowsBox);
        int maxScrollHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.58f);
        container.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxScrollHeight));

        trackAndShowDialog(dialog);
    }

    private void editDialogFromList(final Net editing, final Runnable onUpdatedCallback) {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(20), dp(16), dp(20), dp(6));
        form.setOrientation(LinearLayout.VERTICAL);

        form.addView(createDialogHeaderWithLock("Editar rede", false));

        EditText ssid = createThemedEditText("Nome da rede (SSID)");
        ssid.setText(editing.ssid);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, -2);
        lp1.bottomMargin = dp(10);

        EditText password = createThemedEditText("Senha");
        password.setText(editing.pass);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);

        form.addView(ssid, lp1);
        form.addView(password, lp2);

        AlertDialog dialog = themedDialogBuilder()
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (d, which) -> {
                    String name = ssid.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Informe o nome da rede.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String pass = password.getText().toString();
                    editing.ssid = name;
                    editing.pass = pass;
                    editing.sec = pass.isEmpty() ? "nopass" : "WPA2";
                    save();
                    if (onUpdatedCallback != null) {
                        onUpdatedCallback.run();
                    }
                    String q = (search != null && search.getText() != null) ? search.getText().toString() : "";
                    if (!q.isEmpty()) {
                        render(q);
                    }
                }).create();
        trackAndShowDialog(dialog);
    }

    private void confirmDeleteFromList(final Net net, final Runnable onDeletedCallback) {
        LinearLayout delBox = new LinearLayout(this);
        delBox.setOrientation(LinearLayout.VERTICAL);
        delBox.setPadding(dp(20), dp(16), dp(20), dp(8));
        delBox.addView(createDialogHeaderWithLock("Excluir rede", false));
        TextView delMsg = text("Deseja excluir \"" + net.ssid + "\"?", 15, false);
        delMsg.setTextColor(muted());
        delBox.addView(delMsg);

        AlertDialog delDialog = themedDialogBuilder()
                .setView(delBox)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, w) -> {
                    nets.remove(net);
                    save();
                    if (onDeletedCallback != null) {
                        onDeletedCallback.run();
                    }
                    String q = (search != null && search.getText() != null) ? search.getText().toString() : "";
                    if (!q.isEmpty()) {
                        render(q);
                    }
                }).create();
        trackAndShowDialog(delDialog);
    }

    private void showExportOptionsDialog() {
        String[] formats = {
                "Exportar em PDF (.pdf)",
                "Exportar em Texto (.txt)",
                "Exportar em JSON (.json)"
        };
        showThemedOptionListDialog("Exportar redes", formats, which -> {
            String dateTag = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(new Date());
            if (which == 0) {
                pendingExportFormat = "pdf";
                launchCreateDocument("application/pdf", "redes_wifi_" + dateTag + ".pdf", REQUEST_EXPORT_FILE);
            } else if (which == 1) {
                pendingExportFormat = "txt";
                launchCreateDocument("text/plain", "redes_wifi_" + dateTag + ".txt", REQUEST_EXPORT_FILE);
            } else if (which == 2) {
                pendingExportFormat = "json";
                launchCreateDocument("application/json", "redes_wifi_" + dateTag + ".json", REQUEST_EXPORT_FILE);
            }
        });
    }

    private void launchCreateDocument(String mimeType, String fileName, int requestCode) {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType(mimeType);
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            suppressRelock = true;
            startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            suppressRelock = false;
            Toast.makeText(this, "Não foi possível abrir o seletor de arquivos.", Toast.LENGTH_SHORT).show();
        }
    }

    private void writeExportToUri(Uri uri, String format) {
        try {
            if ("pdf".equalsIgnoreCase(format)) {
                PdfDocument pdf = new PdfDocument();
                int pageWidth = 595;
                int pageHeight = 842;
                Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                titlePaint.setColor(Color.rgb(30, 90, 180));
                titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                titlePaint.setTextSize(18f);

                Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                subPaint.setColor(Color.rgb(90, 100, 115));
                subPaint.setTextSize(11f);

                Paint ssidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                ssidPaint.setColor(Color.rgb(25, 32, 43));
                ssidPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                ssidPaint.setTextSize(13f);

                Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                bodyPaint.setColor(Color.rgb(45, 55, 72));
                bodyPaint.setTextSize(12f);

                Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                linePaint.setColor(Color.rgb(220, 225, 232));
                linePaint.setStrokeWidth(1f);

                int pageNumber = 1;
                PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create();
                PdfDocument.Page page = pdf.startPage(pageInfo);
                Canvas canvas = page.getCanvas();

                int y = 50;
                canvas.drawText("Em TUDO dai graças - Redes Wi-Fi", 40, y, titlePaint);
                y += 20;
                String dateStr = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).format(new Date());
                canvas.drawText("Total de redes: " + nets.size() + "   •   Gerado em: " + dateStr, 40, y, subPaint);
                y += 16;
                canvas.drawLine(40, y, pageWidth - 40, y, linePaint);
                y += 24;

                for (int i = 0; i < nets.size(); i++) {
                    if (y > pageHeight - 75) {
                        pdf.finishPage(page);
                        pageNumber++;
                        pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create();
                        page = pdf.startPage(pageInfo);
                        canvas = page.getCanvas();
                        y = 50;
                    }
                    Net n = nets.get(i);
                    String passLabel = n.pass.isEmpty() ? "(sem senha)" : n.pass;
                    canvas.drawText((i + 1) + ". " + n.ssid, 40, y, ssidPaint);
                    y += 18;
                    canvas.drawText("Senha: " + passLabel + (n.hidden ? "   [Rede Oculta]" : ""), 54, y, bodyPaint);
                    y += 12;
                    canvas.drawLine(40, y, pageWidth - 40, y, linePaint);
                    y += 20;
                }

                pdf.finishPage(page);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    pdf.writeTo(out);
                }
                pdf.close();
                Toast.makeText(this, "PDF exportado com sucesso!", Toast.LENGTH_LONG).show();

            } else if ("txt".equalsIgnoreCase(format)) {
                StringBuilder sb = new StringBuilder();
                sb.append("========================================\n");
                sb.append("   EM TUDO DAI GRAÇAS - REDES WI-FI\n");
                sb.append("========================================\n");
                sb.append("Total de redes: ").append(nets.size()).append("\n\n");
                for (int i = 0; i < nets.size(); i++) {
                    Net n = nets.get(i);
                    sb.append(i + 1).append(". Rede (SSID): ").append(n.ssid).append("\n");
                    sb.append("   Senha:       ").append(n.pass.isEmpty() ? "(sem senha)" : n.pass).append("\n");
                    if (n.hidden) sb.append("   Oculta:      Sim\n");
                    sb.append("----------------------------------------\n");
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "Arquivo TXT exportado com sucesso!", Toast.LENGTH_LONG).show();

            } else {
                String jsonStr = buildNetworksJsonArray().toString(2);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(jsonStr.getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "Arquivo JSON exportado com sucesso!", Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao exportar arquivo.", Toast.LENGTH_LONG).show();
        }
    }

    private JSONArray buildNetworksJsonArray() throws Exception {
        JSONArray array = new JSONArray();
        for (Net net : nets) {
            JSONObject obj = new JSONObject();
            obj.put("ssid", net.ssid);
            obj.put("security", net.sec);
            obj.put("password", net.pass);
            if (net.hidden) {
                obj.put("hidden", true);
            }
            array.put(obj);
        }
        return array;
    }

    private void showBackupMenuDialog() {
        String[] options = {"Criar backup", "Importar backup"};
        showThemedOptionListDialog("Backup", options, which -> {
            if (which == 0) {
                showCreateBackupDialog();
            } else if (which == 1) {
                launchImportBackupPicker();
            }
        });
    }

    private void showCreateBackupDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(6));

        box.addView(createDialogHeaderWithLock("Criar backup", false));

        TextView msg = text("Para criptografar o backup com AES-256, informe uma senha abaixo.\n\nDeixe em branco caso prefira criar um backup sem senha.", 14, false);
        msg.setTextColor(muted());
        msg.setPadding(0, 0, 0, dp(12));
        box.addView(msg);

        EditText passInput = createThemedEditText("Senha de criptografia (opcional)");
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(passInput);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar arquivo", (d, w) -> {
                    pendingBackupPassword = passInput.getText() != null ? passInput.getText().toString().trim() : "";
                    String dateTag = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(new Date());
                    String fileName = pendingBackupPassword.isEmpty()
                            ? "backup_wifi_" + dateTag + ".json"
                            : "backup_wifi_protegido_" + dateTag + ".json";
                    launchCreateDocument("application/json", fileName, REQUEST_CREATE_BACKUP);
                })
                .create();
        trackAndShowDialog(dialog);
    }

    private void writeBackupToUri(Uri uri, String password) {
        try {
            String plainJson = buildNetworksJsonArray().toString(2);
            String finalOutput;
            if (password != null && !password.isEmpty()) {
                finalOutput = encryptBackupPayload(plainJson, password);
            } else {
                finalOutput = plainJson;
            }
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(finalOutput.getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(this, password != null && !password.isEmpty()
                    ? "Backup criptografado criado com sucesso!"
                    : "Backup criado com sucesso!", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao criar o arquivo de backup.", Toast.LENGTH_LONG).show();
        }
    }

    private void launchImportBackupPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            suppressRelock = true;
            startActivityForResult(intent, REQUEST_IMPORT_BACKUP);
        } catch (Exception e) {
            suppressRelock = false;
            Toast.makeText(this, "Não foi possível abrir o seletor de arquivos.", Toast.LENGTH_SHORT).show();
        }
    }

    private void readBackupFromUri(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream in = getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            }
            String content = sb.toString().trim();
            if (content.isEmpty()) {
                Toast.makeText(this, "O arquivo selecionado está vazio.", Toast.LENGTH_LONG).show();
                return;
            }

            if (content.startsWith("{")) {
                JSONObject obj = new JSONObject(content);
                if (obj.optBoolean("encrypted", false)) {
                    promptPasswordToDecryptBackup(obj);
                    return;
                }
            }
            applyImportedJsonArray(new JSONArray(content));
        } catch (Exception e) {
            Toast.makeText(this, "Arquivo de backup inválido ou incompatível.", Toast.LENGTH_LONG).show();
        }
    }

    private void promptPasswordToDecryptBackup(final JSONObject encryptedEnvelope) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(6));

        box.addView(createDialogHeaderWithLock("Backup criptografado", false));

        TextView msg = text("Digite a senha utilizada na criação deste backup para descriptografar as redes:", 14, false);
        msg.setTextColor(muted());
        msg.setPadding(0, 0, 0, dp(12));
        box.addView(msg);

        EditText passInput = createThemedEditText("Senha do backup");
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(passInput);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Desbloquear e importar", (d, w) -> {
                    String pass = passInput.getText() != null ? passInput.getText().toString().trim() : "";
                    try {
                        String decryptedJson = decryptBackupPayload(encryptedEnvelope, pass);
                        applyImportedJsonArray(new JSONArray(decryptedJson));
                    } catch (Exception ex) {
                        Toast.makeText(this, "Senha incorreta ou backup corrompido.", Toast.LENGTH_LONG).show();
                    }
                })
                .create();
        trackAndShowDialog(dialog);
    }

    private void applyImportedJsonArray(JSONArray array) {
        final ArrayList<Net> parsedList = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) continue;
            String ssid = obj.optString("ssid", "").trim();
            if (!ssid.isEmpty()) {
                String pass = obj.optString("password", "");
                String sec = pass.isEmpty() ? "nopass" : "WPA2";
                Net net = new Net(ssid, sec, pass);
                net.hidden = obj.optBoolean("hidden", false);
                parsedList.add(net);
            }
        }

        if (parsedList.isEmpty()) {
            Toast.makeText(this, "Nenhuma rede válida encontrada no arquivo.", Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(8));

        box.addView(createDialogHeaderWithLock("Importar " + parsedList.size() + " redes", false));

        TextView msg = text("Como deseja importar as redes do backup?", 15, false);
        msg.setTextColor(muted());
        box.addView(msg);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setPositiveButton("Mesclar com atuais", (d, w) -> {
                    int added = 0;
                    int updated = 0;
                    for (Net imported : parsedList) {
                        Net existing = null;
                        for (Net cur : nets) {
                            if (cur.ssid.equalsIgnoreCase(imported.ssid)) {
                                existing = cur;
                                break;
                            }
                        }
                        if (existing != null) {
                            existing.sec = imported.sec;
                            existing.pass = imported.pass;
                            existing.hidden = imported.hidden;
                            updated++;
                        } else {
                            nets.add(imported);
                            added++;
                        }
                    }
                    save();
                    render(search != null && search.getText() != null ? search.getText().toString() : "");
                    Toast.makeText(this, "Importação concluída: " + added + " novas, " + updated + " atualizadas.", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("Substituir tudo", (d, w) -> {
                    nets.clear();
                    nets.addAll(parsedList);
                    save();
                    render(search != null && search.getText() != null ? search.getText().toString() : "");
                    Toast.makeText(this, "Base atualizada com " + parsedList.size() + " redes.", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancelar", null)
                .create();
        trackAndShowDialog(dialog);
    }

    private String encryptBackupPayload(String plainJson, String password) throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        byte[] iv = new byte[12];
        random.nextBytes(iv);

        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] keyBytes = factory.generateSecret(spec).getEncoded();
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(128, iv));
        byte[] cipherText = cipher.doFinal(plainJson.getBytes(StandardCharsets.UTF_8));

        JSONObject rootObj = new JSONObject();
        rootObj.put("encrypted", true);
        rootObj.put("alg", "AES-256-GCM");
        rootObj.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
        rootObj.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
        rootObj.put("data", Base64.encodeToString(cipherText, Base64.NO_WRAP));
        return rootObj.toString(2);
    }

    private String decryptBackupPayload(JSONObject rootObj, String password) throws Exception {
        byte[] salt = Base64.decode(rootObj.getString("salt"), Base64.NO_WRAP);
        byte[] iv = Base64.decode(rootObj.getString("iv"), Base64.NO_WRAP);
        byte[] cipherText = Base64.decode(rootObj.getString("data"), Base64.NO_WRAP);

        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] keyBytes = factory.generateSecret(spec).getEncoded();
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(128, iv));
        byte[] plainBytes = cipher.doFinal(cipherText);
        return new String(plainBytes, StandardCharsets.UTF_8);
    }

    private void showAboutDialog() {
        String versionName = "2.0";
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pInfo.versionName != null && !pInfo.versionName.isEmpty()) {
                versionName = pInfo.versionName;
            }
        } catch (Exception ignored) { }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(18), dp(24), dp(12));

        box.addView(createDialogHeaderWithLock("Sobre", true));

        int hatId = getResources().getIdentifier("chapeu", "drawable", getPackageName());
        if (hatId != 0) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(hatId);
            icon.setAdjustViewBounds(true);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.clearColorFilter();
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(84), dp(84));
            iconLp.bottomMargin = dp(12);
            box.addView(icon, iconLp);
        }

        TextView appTitle = text("Em TUDO dai graças", 19, true);
        appTitle.setGravity(Gravity.CENTER);
        appTitle.setPadding(0, 0, 0, dp(4));
        box.addView(appTitle);

        TextView verView = text("Versão " + versionName, 15, false);
        verView.setTextColor(accent());
        verView.setGravity(Gravity.CENTER);
        verView.setPadding(0, dp(2), 0, dp(14));
        box.addView(verView);

        TextView authorView = text("Criado por Amsi72 - © Todos os Direitos Reservados", 14, true);
        authorView.setTextColor(muted());
        authorView.setGravity(Gravity.CENTER);
        box.addView(authorView);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setPositiveButton("OK", null)
                .create();
        trackAndShowDialog(dialog);
    }

    private void render(String query) {
        showingNetworkDetail = false;
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        if (q.isEmpty()) return;

        int count = 0;
        for (Net net : nets) {
            if (!net.ssid.toLowerCase(Locale.ROOT).contains(q)) continue;
            TextView item = text("🔒  " + net.ssid, 18, true);
            GradientDrawable itemBg = new GradientDrawable();
            itemBg.setShape(GradientDrawable.RECTANGLE);
            itemBg.setCornerRadius(dp(14));
            itemBg.setColor(card());
            item.setBackground(itemBg);
            item.setPadding(dp(14), dp(12), dp(14), dp(12));
            item.setOnClickListener(v -> showNetwork(net));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(dp(2), dp(4), dp(2), dp(4));
            listBox.addView(item, lp);
            count++;
        }
        if (count == 0) {
            TextView none = text("Nenhuma rede encontrada.", 16, false);
            none.setTextColor(muted());
            listBox.addView(none);
        }
    }

    private void showNetwork(Net net) {
        showingNetworkDetail = true;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(14), dp(16), dp(14), dp(16));
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setShape(GradientDrawable.RECTANGLE);
        boxBg.setCornerRadius(dp(18));
        boxBg.setColor(card());
        box.setBackground(boxBg);

        FrameLayout netHeader = new FrameLayout(this);
        TextView name = text(net.ssid, 22, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(34), 0, dp(34), 0);
        netHeader.addView(name, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ImageView cardLock = createHighlightedLockButton(28);
        FrameLayout.LayoutParams cardLockLp = new FrameLayout.LayoutParams(dp(28), dp(28));
        cardLockLp.gravity = Gravity.TOP | Gravity.END;
        netHeader.addView(cardLock, cardLockLp);
        box.addView(netHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView password = text("Senha: " + (net.pass.isEmpty() ? "(sem senha)" : net.pass), 18, true);
        password.setGravity(Gravity.CENTER);
        password.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Senha Wi-Fi", net.pass));
                Toast.makeText(this, "Senha copiada", Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(password);

        ImageView qr = new ImageView(this);
        qr.setAdjustViewBounds(true);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(-1, dp(220));
        qrLp.topMargin = dp(6);
        qrLp.bottomMargin = dp(16);
        box.addView(qr, qrLp);
        try {
            String type = net.pass.isEmpty() ? "nopass" : "WPA";
            String hiddenPart = net.hidden ? "H:true;" : "";
            String value = "WIFI:T:" + type + ";S:" + esc(net.ssid) + ";P:" + esc(net.pass) + ";" + hiddenPart + ";";
            BitMatrix matrix = new MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 500, 500);
            Bitmap bitmap = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < 500; y++)
                for (int x = 0; x < 500; x++)
                    bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
            qr.setImageBitmap(bitmap);
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível gerar o QR Code.", Toast.LENGTH_SHORT).show();
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        Button share = createPillButton("Compartilhar", 13.5f, false);
        share.setOnClickListener(v -> shareNetworkPassword(net));

        Button edit = createPillButton("Editar", 13.5f, false);
        edit.setOnClickListener(v -> editDialog(net));

        Button delete = createPillButton("Excluir", 13.5f, false);
        delete.setOnClickListener(v -> {
            LinearLayout delBox = new LinearLayout(this);
            delBox.setOrientation(LinearLayout.VERTICAL);
            delBox.setPadding(dp(20), dp(16), dp(20), dp(8));
            delBox.addView(createDialogHeaderWithLock("Excluir rede", false));
            TextView delMsg = text("Deseja excluir \"" + net.ssid + "\"?", 15, false);
            delMsg.setTextColor(muted());
            delBox.addView(delMsg);

            AlertDialog delDialog = themedDialogBuilder()
                    .setView(delBox)
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Excluir", (d, w) -> {
                        nets.remove(net);
                        save();
                        render(search.getText().toString());
                    }).create();
            trackAndShowDialog(delDialog);
        });

        int btnHeight = dp(42);
        LinearLayout.LayoutParams lpShare = new LinearLayout.LayoutParams(0, btnHeight, 1f);
        lpShare.rightMargin = dp(6);

        LinearLayout.LayoutParams lpEdit = new LinearLayout.LayoutParams(0, btnHeight, 1f);
        lpEdit.leftMargin = dp(3);
        lpEdit.rightMargin = dp(3);

        LinearLayout.LayoutParams lpDelete = new LinearLayout.LayoutParams(0, btnHeight, 1f);
        lpDelete.leftMargin = dp(6);

        actions.addView(share, lpShare);
        actions.addView(edit, lpEdit);
        actions.addView(delete, lpDelete);

        box.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button backBtn = createPillButton("Voltar", 14f, false);
        backBtn.setOnClickListener(v -> {
            showingNetworkDetail = false;
            String currentQuery = (search != null && search.getText() != null) ? search.getText().toString() : "";
            render(currentQuery);
        });
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        backLp.topMargin = dp(10);
        box.addView(backBtn, backLp);

        listBox.removeAllViews();
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(dp(2), dp(2), dp(2), dp(8));
        listBox.addView(box, boxLp);
    }

    private void shareNetworkPassword(Net net) {
        String passText = net.pass.isEmpty() ? "(sem senha)" : net.pass;
        String shareBody = "Rede Wi-Fi: " + net.ssid
                + "\nSenha: " + passText;
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Wi-Fi: " + net.ssid);
        shareIntent.putExtra(Intent.EXTRA_TEXT, shareBody);
        try {
            suppressRelock = true;
            startActivityForResult(Intent.createChooser(shareIntent, "Compartilhar senha Wi-Fi"), REQUEST_SHARE_WIFI);
        } catch (Exception e) {
            suppressRelock = false;
            Toast.makeText(this, "Não foi possível abrir o compartilhamento.", Toast.LENGTH_SHORT).show();
        }
    }

    private String esc(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;")
                .replace(",", "\\,").replace(":", "\\:");
    }

    private void showAddNetworkChoiceDialog() {
        String[] choices = {
                "Cadastrar manualmente",
                "Ler QR Code (Câmera)",
                "Galeria (Imagem / Print)"
        };
        showThemedOptionListDialog("Adicionar Rede", choices, which -> {
            if (which == 0) {
                editDialog(null);
            } else if (which == 1) {
                requestCameraAndStartScanner();
            } else if (which == 2) {
                openGalleryForQrImage();
            }
        });
    }

    private void openGalleryForQrImage() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            suppressRelock = true;
            startActivityForResult(Intent.createChooser(intent, "Selecione a imagem do QR Code"), REQUEST_PICK_GALLERY_QR);
        } catch (Exception e) {
            suppressRelock = false;
            Toast.makeText(this, "Não foi possível abrir a galeria.", Toast.LENGTH_SHORT).show();
        }
    }

    private void decodeQrFromGalleryUri(Uri imageUri) {
        try (InputStream in = getContentResolver().openInputStream(imageUri)) {
            if (in == null) {
                Toast.makeText(this, "Não foi possível abrir a imagem selecionada.", Toast.LENGTH_SHORT).show();
                return;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] temp = new byte[8192];
            int read;
            while ((read = in.read(temp)) != -1) {
                buffer.write(temp, 0, read);
            }
            byte[] imageBytes = buffer.toByteArray();

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);

            int sampleSize = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sampleSize > 1200) {
                sampleSize *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleSize;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, opts);
            if (bitmap == null) {
                Toast.makeText(this, "Não foi possível processar a imagem.", Toast.LENGTH_SHORT).show();
                return;
            }

            Result decoded = decodeBitmapQr(bitmap);
            if (decoded != null && decoded.getText() != null) {
                onQrCodeDecoded(decoded.getText());
            } else {
                showSimpleThemedAlert("QR Code não identificado", "Não foi possível encontrar um QR Code válido nessa imagem.");
            }
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao ler a imagem da galeria.", Toast.LENGTH_LONG).show();
        }
    }

    private void showSimpleThemedAlert(String titleStr, String messageStr) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(8));
        box.addView(createDialogHeaderWithLock(titleStr, false));
        TextView m = text(messageStr, 15, false);
        m.setTextColor(muted());
        box.addView(m);

        AlertDialog dialog = themedDialogBuilder()
                .setView(box)
                .setPositiveButton("OK", null)
                .create();
        trackAndShowDialog(dialog);
    }

    private Result decodeBitmapQr(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        MultiFormatReader reader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        reader.setHints(hints);

        RGBLuminanceSource source = new RGBLuminanceSource(width, height, pixels);
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (Exception ignored) {
            reader.reset();
        }
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(new InvertedLuminanceSource(source))));
        } catch (Exception ignored) {
            reader.reset();
        }
        return null;
    }

    private void requestCameraAndStartScanner() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            suppressRelock = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA_PERMISSION);
        } else {
            showQrCameraScannerDialog();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CAMERA_PERMISSION) {
            suppressRelock = false;
            if (grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showQrCameraScannerDialog();
            } else {
                Toast.makeText(this, "Permissão da câmera negada. Você ainda pode importar o QR Code pela Galeria.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void showQrCameraScannerDialog() {
        LinearLayout scannerBox = new LinearLayout(this);
        scannerBox.setOrientation(LinearLayout.VERTICAL);
        scannerBox.setGravity(Gravity.CENTER_HORIZONTAL);
        scannerBox.setPadding(dp(18), dp(16), dp(18), dp(10));

        scannerBox.addView(createDialogHeaderWithLock("Ler QR Code", true));

        TextView helper = text("Aponte a câmera para o QR Code ou escolha uma imagem da Galeria.", 14, false);
        helper.setTextColor(muted());
        helper.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams helperLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helperLp.bottomMargin = dp(12);
        scannerBox.addView(helper, helperLp);

        SurfaceView surfaceView = new SurfaceView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(dp(250), dp(250));
        scannerBox.addView(surfaceView, svLp);

        AlertDialog scannerDialog = themedDialogBuilder()
                .setView(scannerBox)
                .setNeutralButton("Galeria", (d, w) -> openGalleryForQrImage())
                .setNegativeButton("Cancelar", (d, w) -> d.dismiss())
                .create();
        activeScannerDialog = scannerDialog;
        openDialogs.add(scannerDialog);

        final Camera[] cameraRef = new Camera[1];
        final boolean[] decoded = {false};
        final MultiFormatReader reader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        reader.setHints(hints);

        surfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                try {
                    Camera cam = Camera.open();
                    cameraRef[0] = cam;
                    cam.setDisplayOrientation(90);
                    cam.setPreviewDisplay(holder);

                    Camera.Parameters params = cam.getParameters();
                    List<String> focusModes = params.getSupportedFocusModes();
                    if (focusModes != null) {
                        if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                            params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                        } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                            params.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                        }
                        cam.setParameters(params);
                    }

                    cam.setPreviewCallback((data, camera) -> {
                        if (decoded[0] || data == null) return;
                        try {
                            Camera.Size size = camera.getParameters().getPreviewSize();
                            if (size == null) return;
                            Result rawResult = decodeLuminance(reader, data, size.width, size.height);
                            if (rawResult == null) {
                                byte[] rotated = rotateNV21(data, size.width, size.height);
                                rawResult = decodeLuminance(reader, rotated, size.height, size.width);
                            }
                            if (rawResult != null && rawResult.getText() != null) {
                                decoded[0] = true;
                                final String textResult = rawResult.getText();
                                runOnUiThread(() -> {
                                    scannerDialog.dismiss();
                                    onQrCodeDecoded(textResult);
                                });
                            }
                        } catch (Exception ignored) { }
                    });

                    cam.startPreview();
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Não foi possível iniciar a câmera.", Toast.LENGTH_LONG).show();
                    scannerDialog.dismiss();
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                stopAndReleaseCamera(cameraRef);
            }
        });

        scannerDialog.setOnDismissListener(d -> {
            stopAndReleaseCamera(cameraRef);
            openDialogs.remove(scannerDialog);
            if (activeScannerDialog == scannerDialog) {
                activeScannerDialog = null;
            }
        });
        scannerDialog.setOnShowListener(d -> styleDialog(scannerDialog));
        scannerDialog.show();
    }

    private Result decodeLuminance(MultiFormatReader reader, byte[] yuv, int width, int height) {
        try {
            PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                    yuv, width, height, 0, 0, width, height, false);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            return reader.decodeWithState(bitmap);
        } catch (Exception ignored) {
            return null;
        } finally {
            reader.reset();
        }
    }

    private byte[] rotateNV21(byte[] yuv, int width, int height) {
        byte[] rotated = new byte[width * height];
        int i = 0;
        for (int x = 0; x < width; x++) {
            for (int y = height - 1; y >= 0; y--) {
                rotated[i++] = yuv[y * width + x];
            }
        }
        return rotated;
    }

    @SuppressWarnings("deprecation")
    private void stopAndReleaseCamera(Camera[] cameraRef) {
        if (cameraRef[0] != null) {
            try {
                cameraRef[0].setPreviewCallback(null);
                cameraRef[0].stopPreview();
                cameraRef[0].release();
            } catch (Exception ignored) { }
            cameraRef[0] = null;
        }
    }

    private void onQrCodeDecoded(String rawContent) {
        Net parsed = parseWifiQrCode(rawContent);
        if (parsed == null || parsed.ssid.isEmpty()) {
            showSimpleThemedAlert("QR Code inválido", "O código lido não contém dados válidos de uma rede Wi-Fi.");
            return;
        }
        showScannedWifiConfirmationDialog(parsed);
    }

    private Net parseWifiQrCode(String content) {
        if (content == null) return null;
        String trimmed = content.trim();
        if (!trimmed.regionMatches(true, 0, "WIFI:", 0, 5)) {
            return null;
        }
        String payload = trimmed.substring(5);
        String ssid = "";
        String pass = "";
        boolean hidden = false;

        int idx = 0;
        int len = payload.length();
        while (idx < len) {
            if (payload.charAt(idx) == ';') {
                idx++;
                continue;
            }
            int colon = payload.indexOf(':', idx);
            if (colon < 0) break;
            String key = payload.substring(idx, colon).trim().toUpperCase(Locale.ROOT);
            StringBuilder value = new StringBuilder();
            int cursor = colon + 1;
            while (cursor < len) {
                char ch = payload.charAt(cursor);
                if (ch == '\\' && cursor + 1 < len) {
                    value.append(payload.charAt(cursor + 1));
                    cursor += 2;
                } else if (ch == ';') {
                    break;
                } else {
                    value.append(ch);
                    cursor++;
                }
            }
            String val = value.toString();
            switch (key) {
                case "S":
                    ssid = val.trim();
                    break;
                case "P":
                    pass = val;
                    break;
                case "H":
                    hidden = "true".equalsIgnoreCase(val.trim()) || "1".equals(val.trim());
                    break;
            }
            idx = cursor + 1;
        }

        if (ssid.isEmpty()) return null;
        String sec = pass.isEmpty() ? "nopass" : "WPA2";

        Net net = new Net(ssid, sec, pass);
        net.hidden = hidden;
        return net;
    }

    private void showScannedWifiConfirmationDialog(Net scannedNet) {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(20), dp(16), dp(20), dp(6));
        form.setOrientation(LinearLayout.VERTICAL);

        form.addView(createDialogHeaderWithLock("Confirmar rede lida", false));

        TextView reviewLabel = text("Confira os dados identificados no QR Code antes de salvar:", 14, false);
        reviewLabel.setTextColor(muted());
        reviewLabel.setPadding(0, 0, 0, dp(10));
        form.addView(reviewLabel);

        EditText ssidInput = createThemedEditText("Nome da rede (SSID)");
        ssidInput.setText(scannedNet.ssid);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, -2);
        lp1.bottomMargin = dp(10);
        form.addView(ssidInput, lp1);

        EditText passInput = createThemedEditText("Senha");
        passInput.setText(scannedNet.pass);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);
        form.addView(passInput, lp2);

        AlertDialog dialog = themedDialogBuilder()
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Confirmar e salvar", (d, which) -> {
                    String finalSsid = ssidInput.getText().toString().trim();
                    if (finalSsid.isEmpty()) {
                        Toast.makeText(this, "Informe o nome da rede.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String finalPass = passInput.getText().toString();
                    String finalSec = finalPass.isEmpty() ? "nopass" : "WPA2";
                    Net confirmed = new Net(finalSsid, finalSec, finalPass);
                    confirmed.hidden = scannedNet.hidden;
                    saveNetworkCheckingDuplicates(confirmed);
                })
                .create();
        trackAndShowDialog(dialog);
    }

    private void saveNetworkCheckingDuplicates(Net newNet) {
        Net duplicate = null;
        for (Net existing : nets) {
            if (existing.ssid.equalsIgnoreCase(newNet.ssid)) {
                duplicate = existing;
                break;
            }
        }

        if (duplicate != null) {
            final Net target = duplicate;
            LinearLayout dupBox = new LinearLayout(this);
            dupBox.setOrientation(LinearLayout.VERTICAL);
            dupBox.setPadding(dp(20), dp(16), dp(20), dp(8));
            dupBox.addView(createDialogHeaderWithLock("Rede já cadastrada", false));
            TextView dupMsg = text("A rede \"" + newNet.ssid + "\" já está cadastrada. Deseja atualizar os dados existentes ou cancelar?", 15, false);
            dupMsg.setTextColor(muted());
            dupBox.addView(dupMsg);

            AlertDialog dupDialog = themedDialogBuilder()
                    .setView(dupBox)
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Atualizar dados", (d, w) -> {
                        target.ssid = newNet.ssid;
                        target.sec = newNet.sec;
                        target.pass = newNet.pass;
                        target.hidden = newNet.hidden;
                        save();
                        search.setText(target.ssid);
                        render(target.ssid);
                        Toast.makeText(this, "Dados da rede atualizados.", Toast.LENGTH_SHORT).show();
                    })
                    .create();
            trackAndShowDialog(dupDialog);
        } else {
            nets.add(newNet);
            save();
            search.setText(newNet.ssid);
            render(newNet.ssid);
            Toast.makeText(this, "Rede salva com sucesso.", Toast.LENGTH_SHORT).show();
        }
    }

    private void editDialog(Net editing) {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(20), dp(16), dp(20), dp(6));
        form.setOrientation(LinearLayout.VERTICAL);

        form.addView(createDialogHeaderWithLock(editing == null ? "Adicionar Rede" : "Editar rede", false));

        EditText ssid = createThemedEditText("Nome da rede (SSID)");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-1, -2);
        lp1.bottomMargin = dp(10);

        EditText password = createThemedEditText("Senha");
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);

        if (editing != null) {
            ssid.setText(editing.ssid);
            password.setText(editing.pass);
        }
        form.addView(ssid, lp1);
        form.addView(password, lp2);

        AlertDialog dialog = themedDialogBuilder()
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (d, which) -> {
                    String name = ssid.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Informe o nome da rede.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String pass = password.getText().toString();
                    String sec = pass.isEmpty() ? "nopass" : "WPA2";
                    if (editing == null) {
                        saveNetworkCheckingDuplicates(new Net(name, sec, pass));
                    } else {
                        editing.ssid = name;
                        editing.sec = sec;
                        editing.pass = pass;
                        save();
                        search.setText(name);
                        render(name);
                    }
                }).create();
        trackAndShowDialog(dialog);
    }

    private void save() {
        try {
            String json = buildNetworksJsonArray().toString();
            prefs.edit()
                    .putString("nets_user_db", json)
                    .putString("nets", json)
                    .putBoolean("db_initialized", true)
                    .apply();
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao salvar as redes.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelActiveBiometricSignal();
        dismissAllOpenDialogs();
    }

    private static class Net {
        String ssid, sec, pass;
        boolean hidden = false;

        Net(String ssid, String sec, String pass) {
            this.ssid = ssid;
            this.sec = sec;
            this.pass = pass;
        }
    }
}
