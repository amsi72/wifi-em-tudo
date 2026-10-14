package com.emtudodai.wifi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.app.KeyguardManager;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import android.text.Editable;
import android.text.TextWatcher;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private LinearLayout root, listBox;
    private EditText search;
    private final ArrayList<Net> nets = new ArrayList<>();
    private SharedPreferences prefs;
    private CancellationSignal cancellationSignal;
    private boolean dark = false;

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
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("wifi", MODE_PRIVATE);
        dark = prefs.getBoolean("dark_theme", false);
        load();
        showAuth();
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
                        getResources().openRawResource(id), java.nio.charset.StandardCharsets.UTF_8))) {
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
                if (!ssid.isEmpty()) nets.add(new Net(ssid, sec, obj.optString("password", "")));
            }
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível ler redes.json. Confira o formato do arquivo.", Toast.LENGTH_LONG).show();
        }
    }

    private static final int REQUEST_DEVICE_CREDENTIAL = 7401;
    private static final String APP_PASSWORD = "98074"; // Senha recuperada do HTML original.
    private boolean authFallbackShown = false;

    private void showAuth() {
        if (Build.VERSION.SDK_INT < 28) {
            showFallbackAuth();
            return;
        }
        try {
            BiometricPrompt.AuthenticationCallback callback = new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    runOnUiThread(() -> buildUI());
                }
                @Override public void onAuthenticationFailed() {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Biometria não reconhecida. Tente novamente.", Toast.LENGTH_SHORT).show());
                }
                @Override public void onAuthenticationError(int code, CharSequence message) {
                    runOnUiThread(() -> showFallbackAuth());
                }
            };
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("Em TUDO dai graças")
                    .setSubtitle("Acesso às redes Wi-Fi")
                    .setDescription("Confirme sua identidade para abrir o aplicativo.")
                    .setNegativeButton("Usar outra forma de acesso", getMainExecutor(),
                            (dialog, which) -> showFallbackAuth())
                    .build();
            cancellationSignal = new CancellationSignal();
            prompt.authenticate(cancellationSignal, getMainExecutor(), callback);
        } catch (Exception e) {
            showFallbackAuth();
        }
    }

    private void showFallbackAuth() {
        if (authFallbackShown || isFinishing()) return;
        authFallbackShown = true;
        KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (Build.VERSION.SDK_INT >= 21 && keyguard != null && keyguard.isKeyguardSecure()) {
            try {
                android.content.Intent intent = keyguard.createConfirmDeviceCredentialIntent(
                        "Desbloquear aplicativo", "Confirme o PIN, a senha ou o padrão do aparelho.");
                if (intent != null) {
                    startActivityForResult(intent, REQUEST_DEVICE_CREDENTIAL);
                    return;
                }
            } catch (Exception ignored) { }
        }
        showAppPasswordDialog();
    }

    private void showAppPasswordDialog() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("Senha de acesso");
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Acesso protegido")
                .setMessage("Digite a senha padrão do aplicativo.")
                .setView(input)
                .setCancelable(false)
                .setPositiveButton("Entrar", (dialog, which) -> {
                    if (APP_PASSWORD.equals(input.getText().toString())) {
                        buildUI();
                    } else {
                        authFallbackShown = false;
                        Toast.makeText(this, "Senha incorreta.", Toast.LENGTH_SHORT).show();
                        showAppPasswordDialog();
                    }
                })
                .setNegativeButton("Sair", (dialog, which) -> finish())
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_DEVICE_CREDENTIAL) {
            if (resultCode == RESULT_OK) buildUI();
            else {
                authFallbackShown = false;
                showAppPasswordDialog();
            }
        }
    }

    private void buildUI() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(12));
        root.setBackgroundColor(bg());
        setContentView(root);

        // Logo do app: exige logo_em_tudo.png em res/drawable.
        int logoId = getResources().getIdentifier("logo_em_tudo", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            logo.setAdjustViewBounds(true);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(logo, new LinearLayout.LayoutParams(-1, dp(100)));
        }

        TextView title = text("Em TUDO dai graças", 21, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView subtitle = text("Gerenciador de redes Wi-Fi", 13, false);
        subtitle.setTextColor(muted());
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Digite o nome da rede para pesquisar");
        search.setTextColor(fg());
        search.setHintTextColor(muted());
        search.setCompoundDrawablePadding(dp(8));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable searchPill = new GradientDrawable();
        searchPill.setShape(GradientDrawable.RECTANGLE);
        searchPill.setCornerRadius(dp(999));
        searchPill.setColor(card());
        searchPill.setStroke(dp(1), accent());
        search.setBackground(searchPill);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(52));
        searchParams.setMargins(dp(2), dp(8), dp(2), dp(4));
        root.addView(search, searchParams);

        TextView hint = text("Digite pelo menos parte do nome. A lista aparecerá conforme você pesquisar.", 12, false);
        hint.setTextColor(muted());
        root.addView(hint);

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

        LinearLayout buttons = new LinearLayout(this);
        Button add = new Button(this);
        add.setText("Adicionar rede");
        add.setOnClickListener(v -> editDialog(null));
        Button theme = new Button(this);
        theme.setText(dark ? "Tema claro" : "Tema escuro");
        theme.setOnClickListener(v -> {
            dark = !dark;
            prefs.edit().putBoolean("dark_theme", dark).apply();
            buildUI();
            search.requestFocus();
            search.setText("");
        });
        buttons.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(theme, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(buttons);

        render(""); // Não exibe redes antes de o usuário digitar.
    }

    private void render(String query) {
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;

        int count = 0;
        for (Net net : nets) {
            if (!net.ssid.toLowerCase(Locale.ROOT).contains(q)) continue;
            TextView item = text("🔒  " + net.ssid + "  •  " + net.sec, 16, true);
            item.setBackgroundColor(card());
            item.setOnClickListener(v -> showNetwork(net));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, dp(4), 0, dp(4));
            listBox.addView(item, lp);
            count++;
        }
        if (count == 0) {
            TextView none = text("Nenhuma rede encontrada.", 14, false);
            none.setTextColor(muted());
            listBox.addView(none);
        }
    }

    private void showNetwork(Net net) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.setBackgroundColor(card());

        TextView name = text(net.ssid, 20, true);
        name.setGravity(Gravity.CENTER);
        box.addView(name);
        TextView security = text("Segurança: " + net.sec, 13, false);
        security.setTextColor(muted());
        security.setGravity(Gravity.CENTER);
        box.addView(security);

        TextView password = text("Senha: " + (net.pass.isEmpty() ? "(sem senha)" : net.pass), 16, false);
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
            String value = "WIFI:T:" + type + ";S:" + esc(net.ssid) + ";P:" + esc(net.pass) + ";;";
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
        Button edit = new Button(this);
        edit.setText("Editar");
        edit.setOnClickListener(v -> editDialog(net));
        Button delete = new Button(this);
        delete.setText("Excluir");
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Excluir rede")
                .setMessage("Deseja excluir \"" + net.ssid + "\"?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Excluir", (d, w) -> {
                    nets.remove(net);
                    save();
                    render(search.getText().toString());
                }).show());
        actions.addView(edit, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(delete, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(actions);

        listBox.removeAllViews();
        listBox.addView(box);
    }

    private String esc(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;")
                .replace(",", "\\,").replace(":", "\\:");
    }

    private void editDialog(Net editing) {
        LinearLayout form = new LinearLayout(this);
        form.setPadding(dp(16), 0, dp(16), 0);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText ssid = new EditText(this);
        ssid.setSingleLine(true);
        ssid.setHint("Nome da rede (SSID)");
        EditText password = new EditText(this);
        password.setSingleLine(true);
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
                    if (editing == null) nets.add(new Net(name, sec, pass));
                    else {
                        editing.ssid = name;
                        editing.sec = sec;
                        editing.pass = pass;
                    }
                    save();
                    search.setText(name);
                    render(name);
                }).show();
    }

    private void save() {
        JSONArray array = new JSONArray();
        try {
            for (Net net : nets) {
                JSONObject obj = new JSONObject();
                obj.put("ssid", net.ssid);
                obj.put("security", new JSONArray().put(net.sec));
                obj.put("password", net.pass);
                array.put(obj);
            }
            prefs.edit().putString("nets", array.toString()).apply();
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao salvar as redes.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onDestroy() {
        if (cancellationSignal != null) cancellationSignal.cancel();
        super.onDestroy();
    }

    private static class Net {
        String ssid, sec, pass;
        Net(String ssid, String sec, String pass) {
            this.ssid = ssid;
            this.sec = sec;
            this.pass = pass;
        }
    }
}
