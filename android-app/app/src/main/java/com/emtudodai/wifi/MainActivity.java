package com.emtudodai.wifi;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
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
import com.google.zxing.MultiFormatReader;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    private static final int REQUEST_DEVICE_CREDENTIAL = 7401;
    private static final int REQUEST_CAMERA_PERMISSION = 7402;
    private static final int REQUEST_SHARE_WIFI = 7403;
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
        // Bloqueio imediato ao sair da tela do aplicativo (exceto durante fluxos internos de permissão/PIN/compartilhamento)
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
        authRoot.setPadding(dp(20), dp(20), dp(20), dp(20));

        LinearLayout authCard = new LinearLayout(this);
        authCard.setOrientation(LinearLayout.VERTICAL);
        authCard.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardDrawable = new GradientDrawable();
        cardDrawable.setShape(GradientDrawable.RECTANGLE);
        cardDrawable.setCornerRadius(dp(18));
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

        // Opção Principal: Biometria
        Button btnBiometric = new Button(this);
        btnBiometric.setText("Autenticar com biometria");
        btnBiometric.setAllCaps(false);
        btnBiometric.setTextSize(17);
        btnBiometric.setTypeface(null, Typeface.BOLD);
        btnBiometric.setTextColor(dark ? Color.rgb(18, 24, 35) : Color.WHITE);
        GradientDrawable bioBg = new GradientDrawable();
        bioBg.setShape(GradientDrawable.RECTANGLE);
        bioBg.setCornerRadius(dp(12));
        bioBg.setColor(accent());
        btnBiometric.setBackground(bioBg);
        btnBiometric.setPadding(dp(16), dp(14), dp(16), dp(14));
        btnBiometric.setOnClickListener(v -> triggerBiometricPrompt());
        LinearLayout.LayoutParams bioLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bioLp.bottomMargin = dp(18);
        authCard.addView(btnBiometric, bioLp);

        TextView altHeader = text("Outras opções de desbloqueio:", 14, false);
        altHeader.setTextColor(muted());
        altHeader.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams altHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        altHeaderLp.bottomMargin = dp(6);
        authCard.addView(altHeader, altHeaderLp);

        // Alternativa 1: PIN, senha ou padrão do aparelho
        Button btnDeviceCred = new Button(this);
        btnDeviceCred.setText("Usar PIN, senha ou padrão do aparelho");
        btnDeviceCred.setAllCaps(false);
        btnDeviceCred.setTextSize(15);
        btnDeviceCred.setTextColor(fg());
        GradientDrawable altBg1 = new GradientDrawable();
        altBg1.setShape(GradientDrawable.RECTANGLE);
        altBg1.setCornerRadius(dp(10));
        altBg1.setColor(bg());
        altBg1.setStroke(dp(1), accent());
        btnDeviceCred.setBackground(altBg1);
        btnDeviceCred.setPadding(dp(14), dp(12), dp(14), dp(12));
        btnDeviceCred.setOnClickListener(v -> triggerDeviceCredentialAuth());
        LinearLayout.LayoutParams altLp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        altLp1.bottomMargin = dp(10);
        authCard.addView(btnDeviceCred, altLp1);

        // Alternativa 2: Senha do aplicativo (98074)
        Button btnAppPass = new Button(this);
        btnAppPass.setText("Usar senha do aplicativo");
        btnAppPass.setAllCaps(false);
        btnAppPass.setTextSize(15);
        btnAppPass.setTextColor(fg());
        GradientDrawable altBg2 = new GradientDrawable();
        altBg2.setShape(GradientDrawable.RECTANGLE);
        altBg2.setCornerRadius(dp(10));
        altBg2.setColor(bg());
        altBg2.setStroke(dp(1), accent());
        btnAppPass.setBackground(altBg2);
        btnAppPass.setPadding(dp(14), dp(12), dp(14), dp(12));
        btnAppPass.setOnClickListener(v -> showAppPasswordDialog());
        LinearLayout.LayoutParams altLp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
                public void onAuthenticationError(int code, CharSequence message) {
                    // Nunca libera o acesso em erro ou cancelamento
                }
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
        if (requestCode == REQUEST_DEVICE_CREDENTIAL) {
            suppressRelock = false;
            if (resultCode == RESULT_OK) {
                unlockApp();
            } else {
                Toast.makeText(this, "Desbloqueio do aparelho cancelado ou não confirmado.", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQUEST_SHARE_WIFI) {
            suppressRelock = false;
        }
    }

    // =========================================================================
    // INTERFACE PRINCIPAL (CHAVE DE TEMA NO TOPO, ADICIONAR ABAIXO DA BUSCA)
    // =========================================================================

    private void buildUI() {
        String currentQuery = (search != null && search.getText() != null) ? search.getText().toString() : "";

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.setBackgroundColor(bg());
        setContentView(root);

        // Cabeçalho com FrameLayout: mantém a logo centralizada intacta e sobrepõe o ícone de tema no canto superior direito
        FrameLayout header = new FrameLayout(this);
        int logoId = getResources().getIdentifier("logo_em_tudo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams logoParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
            logoParams.gravity = Gravity.CENTER;
            header.addView(logo, logoParams);
        }

        // Chave de tema claro/escuro em formato de ícone no topo direito (sem interferir no leiaute)
        TextView themeToggle = new TextView(this);
        themeToggle.setText(dark ? "☀️" : "🌙");
        themeToggle.setTextSize(18);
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
        header.addView(themeToggle, toggleParams);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Caixa de pesquisa em formato de pílula com contorno visível e fonte levemente maior (17sp)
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
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(54));
        searchParams.setMargins(dp(2), dp(8), dp(2), dp(6));
        root.addView(search, searchParams);

        // Botão "Adicionar rede" posicionado imediatamente abaixo da caixa de pesquisa
        Button add = new Button(this);
        add.setText("Adicionar rede");
        add.setAllCaps(false);
        add.setTextSize(16);
        add.setTypeface(null, Typeface.BOLD);
        add.setTextColor(fg());
        GradientDrawable addBg = new GradientDrawable();
        addBg.setShape(GradientDrawable.RECTANGLE);
        addBg.setCornerRadius(dp(999));
        addBg.setColor(card());
        addBg.setStroke(dp(1), accent());
        add.setBackground(addBg);
        add.setPadding(dp(16), dp(10), dp(16), dp(10));
        add.setOnClickListener(v -> showAddNetworkChoiceDialog());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        addParams.setMargins(dp(2), 0, dp(2), dp(8));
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
            render(""); // Busca começa vazia na abertura
        }
    }

    private void render(String query) {
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;

        int count = 0;
        for (Net net : nets) {
            if (!net.ssid.toLowerCase(Locale.ROOT).contains(q)) continue;
            TextView item = text("🔒  " + net.ssid + "  •  " + net.sec, 18, true);
            item.setBackgroundColor(card());
            item.setPadding(dp(12), dp(12), dp(12), dp(12));
            item.setOnClickListener(v -> showNetwork(net));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(4), 0, dp(4));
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
        box.setPadding(dp(12), dp(12), dp(12), dp(12));
        box.setBackgroundColor(card());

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
        box.addView(qr, new LinearLayout.LayoutParams(-1, dp(220)));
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

        // Botões de Ação: Compartilhar, Editar e Excluir
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        Button share = new Button(this);
        share.setText("Compartilhar");
        share.setAllCaps(false);
        share.setTextSize(15);
        share.setOnClickListener(v -> shareNetworkPassword(net));

        Button edit = new Button(this);
        edit.setText("Editar");
        edit.setAllCaps(false);
        edit.setTextSize(15);
        edit.setOnClickListener(v -> editDialog(net));

        Button delete = new Button(this);
        delete.setText("Excluir");
        delete.setAllCaps(false);
        delete.setTextSize(15);
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Excluir rede")
                .setMessage("Deseja excluir \"" + net.ssid + "\"?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, w) -> {
                    nets.remove(net);
                    save();
                    render(search.getText().toString());
                }).show());

        actions.addView(share, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(edit, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(delete, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listBox.removeAllViews();
        listBox.addView(box);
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
    // ADIÇÃO DE REDES VIA LEITURA DE QR CODE E CADASTRO MANUAL
    // =========================================================================

    private void showAddNetworkChoiceDialog() {
        String[] choices = {"Cadastrar manualmente", "Ler QR Code"};
        new AlertDialog.Builder(this)
                .setTitle("Adicionar rede")
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) {
                        editDialog(null);
                    } else if (which == 1) {
                        requestCameraAndStartScanner();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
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
                Toast.makeText(this, "Permissão da câmera negada. Não foi possível iniciar a leitura do QR Code.", Toast.LENGTH_LONG).show();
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
        helper.setText("Aponte a câmera para o QR Code da rede Wi-Fi.");
        helper.setTextSize(15);
        helper.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams helperLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helperLp.bottomMargin = dp(12);
        scannerBox.addView(helper, helperLp);

        SurfaceView surfaceView = new SurfaceView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(dp(270), dp(270));
        scannerBox.addView(surfaceView, svLp);

        AlertDialog scannerDialog = new AlertDialog.Builder(this)
                .setTitle("Ler QR Code")
                .setView(scannerBox)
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
