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
import android.widget.PopupMenu;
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
    private SharedPreferences prefs;
    private CancellationSignal cancellationSignal;
    private AlertDialog activeScannerDialog;
    private boolean dark = false;
    private boolean isUnlocked = false;
    private boolean suppressRelock = false;

    private String pendingBackupPassword = "";
    private String pendingExportFormat = "json";

    private static final int REQUEST_DEVICE_CREDENTIAL = 7401;
    private static final int REQUEST_CAMERA_PERMISSION = 7402;
    private static final int REQUEST_SHARE_WIFI = 7403;
    private static final int REQUEST_PICK_GALLERY_QR = 7404;
    private static final int REQUEST_EXPORT_FILE = 7405;
    private static final int REQUEST_CREATE_BACKUP = 7406;
    private static final int REQUEST_IMPORT_BACKUP = 7407;

    private static final String APP_PASSWORD = "98074";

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
    protected void onStop() {
        super.onStop();
        if (activeScannerDialog != null && activeScannerDialog.isShowing()) {
            activeScannerDialog.dismiss();
            activeScannerDialog = null;
        }
        if (!suppressRelock && !isChangingConfigurations()) {
            isUnlocked = false;
            cancelActiveBiometricSignal();
            showAuth(false);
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
            String data = prefs.getString("nets", "");
            if (data.isEmpty()) {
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
                    Net net = new Net(ssid, sec, obj.optString("password", ""));
                    net.hidden = obj.optBoolean("hidden", false);
                    nets.add(net);
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível ler redes.json. Confira o formato do arquivo.", Toast.LENGTH_LONG).show();
        }
    }

    // =========================================================================
    // TELA DE AUTENTICAÇÃO (BIOMETRIA EM PRIMEIRO PLANO + 2 ALTERNATIVAS)
    // =========================================================================

    private void showAuth() {
        showAuth(true);
    }

    private void showAuth(boolean autoPromptBiometric) {
        isUnlocked = false;

        LinearLayout authRoot = new LinearLayout(this);
        authRoot.setOrientation(LinearLayout.VERTICAL);
        authRoot.setGravity(Gravity.CENTER);
        authRoot.setBackgroundColor(bg());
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
        setContentView(authRoot);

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
        cancelActiveBiometricSignal();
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
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(17);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("Senha de acesso");
        input.setPadding(dp(14), dp(12), dp(14), dp(12));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Usar senha do aplicativo")
                .setMessage("Digite a senha padrão do aplicativo.")
                .setView(input)
                .setCancelable(true)
                .setPositiveButton("Entrar", null)
                .setNegativeButton("Cancelar", (d, w) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> {
            Button enterBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            enterBtn.setOnClickListener(v -> {
                String typed = input.getText() != null ? input.getText().toString().trim() : "";
                if (APP_PASSWORD.equals(typed)) {
                    dialog.dismiss();
                    unlockApp();
                } else {
                    input.setText("");
                    Toast.makeText(MainActivity.this, "Senha incorreta. Tente novamente.", Toast.LENGTH_SHORT).show();
                }
            });
        });
        dialog.show();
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

    // =========================================================================
    // INTERFACE PRINCIPAL (MENU HAMBÚRGUER + CHAVE DE TEMA + BUSCA + ADICIONAR)
    // =========================================================================

    private void buildUI() {
        String currentQuery = (search != null && search.getText() != null) ? search.getText().toString() : "";

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg());
        applySafeWindowInsets(root, dp(16), dp(44), dp(16), dp(14));
        setContentView(root);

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

        // Chave de alternância claro/escuro no canto superior direito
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

        // Caixa de pesquisa em formato de pílula
        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(17);
        search.setHint("Digite o nome da rede para pesquisar");
        search.setTextColor(fg());
        search.setHintTextColor(muted());
        search.setCompoundDrawablePadding(dp(8));
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        GradientDrawable searchPill = new GradientDrawable();
        searchPill.setShape(GradientDrawable.RECTANGLE);
        searchPill.setCornerRadius(dp(999));
        searchPill.setColor(card());
        searchPill.setStroke(dp(1), accent());
        search.setBackground(searchPill);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(52));
        searchParams.setMargins(dp(2), dp(6), dp(2), dp(10));
        root.addView(search, searchParams);

        // Botão "Adicionar rede" abaixo da caixa de pesquisa
        Button add = createPillButton("Adicionar rede", 16f, false);
        GradientDrawable addPillBg = new GradientDrawable();
        addPillBg.setShape(GradientDrawable.RECTANGLE);
        addPillBg.setCornerRadius(dp(999));
        addPillBg.setColor(card());
        addPillBg.setStroke(dp(1), accent());
        add.setBackground(addPillBg);
        add.setOnClickListener(v -> showAddNetworkChoiceDialog());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        addParams.setMargins(dp(2), 0, dp(2), dp(12));
        root.addView(add, addParams);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(listBox);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                render(s.toString());
            }
            @Override public void afterTextChanged(Editable e) {}
        });

        if (!currentQuery.isEmpty()) {
            search.setText(currentQuery);
            search.setSelection(currentQuery.length());
        } else {
            render("");
        }
    }

    // =========================================================================
    // MENU HAMBÚRGUER (EXPORTAR, BACKUP COM CRIPTOGRAFIA E SOBRE)
    // =========================================================================

    private void showHamburgerMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, "Exportar");
        popup.getMenu().add(0, 2, 1, "Backup");
        popup.getMenu().add(0, 3, 2, "Sobre");

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                showExportOptionsDialog();
                return true;
            } else if (id == 2) {
                showBackupMenuDialog();
                return true;
            } else if (id == 3) {
                showAboutDialog();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void showExportOptionsDialog() {
        String[] formats = {
                "Exportar em PDF (.pdf)",
                "Exportar em Texto (.txt)",
                "Exportar em JSON (.json)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Exportar redes")
                .setItems(formats, (dialog, which) -> {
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
                })
                .setNegativeButton("Cancelar", null)
                .show();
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
                int pageWidth = 595;  // A4
                int pageHeight = 842; // A4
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
                    canvas.drawText((i + 1) + ". " + n.ssid + " (" + n.sec + ")", 40, y, ssidPaint);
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
                    sb.append("   Segurança:   ").append(n.sec).append("\n");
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
        new AlertDialog.Builder(this)
                .setTitle("Backup")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        showCreateBackupDialog();
                    } else if (which == 1) {
                        launchImportBackupPicker();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showCreateBackupDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView msg = new TextView(this);
        msg.setText("Para criptografar o backup com AES-256, informe uma senha abaixo.\n\nDeixe em branco caso prefira criar um backup sem senha.");
        msg.setTextSize(15);
        box.addView(msg);

        EditText passInput = new EditText(this);
        passInput.setSingleLine(true);
        passInput.setTextSize(16);
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passInput.setHint("Senha de criptografia (opcional)");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(passInput, lp);

        new AlertDialog.Builder(this)
                .setTitle("Criar backup")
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
                .show();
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
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        EditText passInput = new EditText(this);
        passInput.setSingleLine(true);
        passInput.setTextSize(16);
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passInput.setHint("Senha do backup");
        box.addView(passInput);

        new AlertDialog.Builder(this)
                .setTitle("Backup criptografado")
                .setMessage("Digite a senha utilizada na criação deste backup para descriptografar as redes:")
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
                .show();
    }

    private void applyImportedJsonArray(JSONArray array) {
        final ArrayList<Net> parsedList = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) continue;
            JSONArray security = obj.optJSONArray("security");
            String sec = (security != null && security.length() > 0)
                    ? security.optString(0, "WPA2")
                    : obj.optString("security", "WPA2");
            String ssid = obj.optString("ssid", "").trim();
            if (!ssid.isEmpty()) {
                Net net = new Net(ssid, normalizeSecurityType(sec), obj.optString("password", ""));
                net.hidden = obj.optBoolean("hidden", false);
                parsedList.add(net);
            }
        }

        if (parsedList.isEmpty()) {
            Toast.makeText(this, "Nenhuma rede válida encontrada no arquivo.", Toast.LENGTH_LONG).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Importar " + parsedList.size() + " redes")
                .setMessage("Como deseja importar as redes do backup?")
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
                .show();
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
        String versionName = "1.1";
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pInfo.versionName != null && !pInfo.versionName.isEmpty()) {
                versionName = pInfo.versionName;
            }
        } catch (Exception ignored) { }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(20), dp(24), dp(12));

        int hatId = getResources().getIdentifier("chapeu", "drawable", getPackageName());
        if (hatId != 0) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(hatId);
            icon.setAdjustViewBounds(true);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(72), dp(72));
            iconLp.bottomMargin = dp(12);
            box.addView(icon, iconLp);
        }

        TextView appTitle = new TextView(this);
        appTitle.setText("Em TUDO dai graças");
        appTitle.setTextSize(19);
        appTitle.setTypeface(null, Typeface.BOLD);
        appTitle.setGravity(Gravity.CENTER);
        box.addView(appTitle);

        TextView verView = new TextView(this);
        verView.setText("Versão " + versionName);
        verView.setTextSize(15);
        verView.setGravity(Gravity.CENTER);
        verView.setPadding(0, dp(6), 0, dp(14));
        box.addView(verView);

        TextView authorView = new TextView(this);
        authorView.setText("Criado por Amsi72 - © Todos os Direitos Reservados");
        authorView.setTextSize(14);
        authorView.setTypeface(null, Typeface.BOLD);
        authorView.setGravity(Gravity.CENTER);
        box.addView(authorView);

        new AlertDialog.Builder(this)
                .setTitle("Sobre")
                .setView(box)
                .setPositiveButton("OK", null)
                .show();
    }

    // =========================================================================
    // RENDERIZAÇÃO E EXIBIÇÃO DA REDE SELECIONADA
    // =========================================================================

    private void render(String query) {
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;

        int count = 0;
        for (Net net : nets) {
            if (!net.ssid.toLowerCase(Locale.ROOT).contains(q)) continue;
            TextView item = text("🔒  " + net.ssid + "  •  " + net.sec, 18, true);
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
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(14), dp(16), dp(14), dp(16));
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setShape(GradientDrawable.RECTANGLE);
        boxBg.setCornerRadius(dp(18));
        boxBg.setColor(card());
        box.setBackground(boxBg);

        TextView name = text(net.ssid, 22, true);
        name.setGravity(Gravity.CENTER);
        box.addView(name);

        TextView security = text("Segurança: " + net.sec, 15, false);
        security.setTextColor(muted());
        security.setGravity(Gravity.CENTER);
        box.addView(security);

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
            String type = net.sec.equalsIgnoreCase("nopass") ? "nopass" : net.sec;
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
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Excluir rede")
                .setMessage("Deseja excluir \"" + net.ssid + "\"?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, w) -> {
                    nets.remove(net);
                    save();
                    render(search.getText().toString());
                }).show());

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

        listBox.removeAllViews();
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(dp(2), dp(2), dp(2), dp(8));
        listBox.addView(box, boxLp);
    }

    private void shareNetworkPassword(Net net) {
        String passText = net.pass.isEmpty() ? "(sem senha)" : net.pass;
        String shareBody = "Rede Wi-Fi: " + net.ssid
                + "\nSenha: " + passText
                + "\nSegurança: " + net.sec;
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

    // =========================================================================
    // ADIÇÃO DE REDES (MANUAL, LEITOR DE CÂMERA E GALERIA / PRINT)
    // =========================================================================

    private void showAddNetworkChoiceDialog() {
        String[] choices = {
                "Cadastrar manualmente",
                "Ler QR Code (Câmera)",
                "Galeria (Imagem / Print)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Adicionar rede")
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) {
                        editDialog(null);
                    } else if (which == 1) {
                        requestCameraAndStartScanner();
                    } else if (which == 2) {
                        openGalleryForQrImage();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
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
                new AlertDialog.Builder(this)
                        .setTitle("QR Code não identificado")
                        .setMessage("Não foi possível encontrar um QR Code válido nessa imagem.")
                        .setPositiveButton("OK", null)
                        .show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao ler a imagem da galeria.", Toast.LENGTH_LONG).show();
        }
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
        scannerBox.setPadding(dp(16), dp(12), dp(16), dp(12));

        TextView helper = new TextView(this);
        helper.setText("Aponte a câmera para o QR Code ou escolha uma imagem da Galeria.");
        helper.setTextSize(15);
        helper.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams helperLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helperLp.bottomMargin = dp(12);
        scannerBox.addView(helper, helperLp);

        SurfaceView surfaceView = new SurfaceView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(dp(260), dp(260));
        scannerBox.addView(surfaceView, svLp);

        AlertDialog scannerDialog = new AlertDialog.Builder(this)
                .setTitle("Ler QR Code")
                .setView(scannerBox)
                .setNeutralButton("Galeria", (d, w) -> openGalleryForQrImage())
                .setNegativeButton("Cancelar", (d, w) -> d.dismiss())
                .create();
        activeScannerDialog = scannerDialog;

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
            if (activeScannerDialog == scannerDialog) {
                activeScannerDialog = null;
            }
        });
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
            new AlertDialog.Builder(this)
                    .setTitle("QR Code inválido")
                    .setMessage("O código lido não contém dados válidos de uma rede Wi-Fi.")
                    .setPositiveButton("OK", null)
                    .show();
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
        String sec = "";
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
                case "T":
                    sec = normalizeSecurityType(val);
                    break;
                case "H":
                    hidden = "true".equalsIgnoreCase(val.trim()) || "1".equals(val.trim());
                    break;
            }
            idx = cursor + 1;
        }

        if (ssid.isEmpty()) return null;
        if (sec.isEmpty()) {
            sec = pass.isEmpty() ? "nopass" : "WPA2";
        }
        if ("nopass".equalsIgnoreCase(sec)) {
            pass = "";
        }

        Net net = new Net(ssid, sec, pass);
        net.hidden = hidden;
        return net;
    }

    private String normalizeSecurityType(String rawSec) {
        if (rawSec == null) return "WPA2";
        String upper = rawSec.trim().toUpperCase(Locale.ROOT);
        if (upper.isEmpty() || upper.equals("NOPASS") || upper.equals("NONE") || upper.equals("OPEN")) {
            return "nopass";
        }
        if (upper.contains("WPA3") || upper.contains("SAE")) {
            return "WPA3";
        }
        if (upper.contains("WEP")) {
            return "WEP";
        }
        return "WPA2";
    }

    private void showScannedWifiConfirmationDialog(Net scannedNet) {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(16), dp(8), dp(16), dp(4));
        form.setOrientation(LinearLayout.VERTICAL);

        TextView reviewLabel = new TextView(this);
        reviewLabel.setText("Confira os dados identificados no QR Code antes de salvar:");
        reviewLabel.setTextSize(15);
        reviewLabel.setPadding(dp(4), 0, dp(4), dp(8));
        form.addView(reviewLabel);

        EditText ssidInput = new EditText(this);
        ssidInput.setSingleLine(true);
        ssidInput.setTextSize(16);
        ssidInput.setHint("Nome da rede (SSID)");
        ssidInput.setText(scannedNet.ssid);

        EditText passInput = new EditText(this);
        passInput.setSingleLine(true);
        passInput.setTextSize(16);
        passInput.setHint("Senha");
        passInput.setText(scannedNet.pass);

        Spinner securitySpinner = new Spinner(this);
        String[] options = {"WPA2", "WPA3", "WEP", "nopass"};
        securitySpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        for (int i = 0; i < options.length; i++) {
            if (options[i].equalsIgnoreCase(scannedNet.sec)) {
                securitySpinner.setSelection(i);
                break;
            }
        }

        TextView hiddenInfo = new TextView(this);
        hiddenInfo.setText("Rede oculta: " + (scannedNet.hidden ? "Sim" : "Não"));
        hiddenInfo.setTextSize(15);
        hiddenInfo.setPadding(dp(4), dp(8), dp(4), dp(4));

        form.addView(ssidInput);
        form.addView(passInput);
        form.addView(securitySpinner);
        form.addView(hiddenInfo);

        new AlertDialog.Builder(this)
                .setTitle("Confirmar rede lida")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Confirmar e salvar", (dialog, which) -> {
                    String finalSsid = ssidInput.getText().toString().trim();
                    if (finalSsid.isEmpty()) {
                        Toast.makeText(this, "Informe o nome da rede.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String finalPass = passInput.getText().toString();
                    String finalSec = options[securitySpinner.getSelectedItemPosition()];
                    Net confirmed = new Net(finalSsid, finalSec, finalPass);
                    confirmed.hidden = scannedNet.hidden;
                    saveNetworkCheckingDuplicates(confirmed);
                })
                .show();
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
            new AlertDialog.Builder(this)
                    .setTitle("Rede já cadastrada")
                    .setMessage("A rede \"" + newNet.ssid + "\" já está cadastrada. Deseja atualizar os dados existentes ou cancelar?")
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
                    .show();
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
        form.setPadding(dp(16), 0, dp(16), 0);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText ssid = new EditText(this);
        ssid.setSingleLine(true);
        ssid.setTextSize(16);
        ssid.setHint("Nome da rede (SSID)");
        EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setTextSize(16);
        password.setHint("Senha");
        Spinner security = new Spinner(this);
        String[] options = {"WPA2", "WPA3", "WEP", "nopass"};
        security.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        if (editing != null) {
            ssid.setText(editing.ssid);
            password.setText(editing.pass);
            for (int i = 0; i < options.length; i++) if (options[i].equalsIgnoreCase(editing.sec)) security.setSelection(i);
        }
        form.addView(ssid);
        form.addView(password);
        form.addView(security);
        new AlertDialog.Builder(this)
                .setTitle(editing == null ? "Adicionar rede" : "Editar rede")
                .setView(form)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", (dialog, which) -> {
                    String name = ssid.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Informe o nome da rede.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String pass = password.getText().toString();
                    String sec = options[security.getSelectedItemPosition()];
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
                }).show();
    }

    private void save() {
        try {
            JSONArray array = buildNetworksJsonArray();
            prefs.edit().putString("nets", array.toString()).apply();
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao salvar as redes.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelActiveBiometricSignal();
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
