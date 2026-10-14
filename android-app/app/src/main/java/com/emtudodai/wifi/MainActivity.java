
package com.emtudodai.wifi;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.os.CancellationSignal;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.biometrics.BiometricPrompt;
import android.view.Gravity;
import android.widget.*;
import android.text.TextWatcher;
import android.text.Editable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private LinearLayout root, listBox;
    private EditText search;
    private final ArrayList<Net> nets = new ArrayList<>();
    private SharedPreferences prefs;
    private Executor executor;
    private CancellationSignal cancellationSignal;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView tv(String text, int size) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        return t;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences("wifi", MODE_PRIVATE);
        executor = Executors.newSingleThreadExecutor();

        load();
        showAuth();
    }

    private void load() {
        nets.clear();

        try {
            String data = prefs.getString("nets", "");

            if (data.isEmpty()) {
                int resourceId = getResources().getIdentifier(
                    "redes", "raw", getPackageName()
                );

                if (resourceId == 0) {
                    return;
                }

                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                        getResources().openRawResource(resourceId),
                        java.nio.charset.StandardCharsets.UTF_8
                    )
                )) {
                    StringBuilder content = new StringBuilder();
                    String line;

                    while ((line = reader.readLine()) != null) {
                        content.append(line);
                    }

                    data = content.toString();
                }
            }

            JSONArray array = new JSONArray(data);

            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                JSONArray security = obj.optJSONArray("security");

                String sec = (security != null && security.length() > 0)
                    ? security.optString(0, "WPA2")
                    : "WPA2";

                nets.add(new Net(
                    obj.optString("ssid", ""),
                    sec,
                    obj.optString("password", "")
                ));
            }

        } catch (Exception e) {
            Toast.makeText(
                this,
                "Não foi possível carregar as redes.",
                Toast.LENGTH_LONG
            ).show();
        }
    }

    private void showAuth() {
        if (Build.VERSION.SDK_INT < 28) {
            buildUI();
            return;
        }

        try {
            BiometricPrompt.AuthenticationCallback callback =
                new BiometricPrompt.AuthenticationCallback() {

                    @Override
                    public void onAuthenticationSucceeded(
                        BiometricPrompt.AuthenticationResult result
                    ) {
                        runOnUiThread(() -> buildUI());
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        // Permite tentar novamente.
                    }

                    @Override
                    public void onAuthenticationError(
                        int errorCode,
                        CharSequence errString
                    ) {
                        runOnUiThread(() -> {
                            Toast.makeText(
                                MainActivity.this,
                                "Autenticação: " + errString,
                                Toast.LENGTH_LONG
                            ).show();

                            finish();
                        });
                    }
                };

            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Em TUDO dai graças")
                .setSubtitle("Acesso às redes Wi-Fi")
                .setDescription(
                    "Confirme sua identidade para abrir o aplicativo."
                )
                .setNegativeButton(
                    "Cancelar",
                    getMainExecutor(),
                    (dialog, which) -> finish()
                )
                .build();

            cancellationSignal = new CancellationSignal();

            // Correção: fornece um CancellationSignal válido.
            prompt.authenticate(
                cancellationSignal,
                getMainExecutor(),
                callback
            );

        } catch (Exception e) {
            Toast.makeText(
                this,
                "Erro ao iniciar a autenticação.",
                Toast.LENGTH_LONG
            ).show();
            finish();
        }
    }

    private void buildUI() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(16));
        root.setBackgroundColor(Color.rgb(245, 247, 250));
        setContentView(root);

        TextView title = tv("🙏 Em TUDO dai graças", 21);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = tv(
            "Gerenciador de redes Wi-Fi • offline", 13
        );
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle);

        search = new EditText(this);
        search.setHint("Digite o nome da rede...");
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(listBox);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                CharSequence s, int start, int count, int after
            ) {}

            @Override
            public void onTextChanged(
                CharSequence s, int start, int before, int count
            ) {
                render(s.toString());
            }

            @Override
            public void afterTextChanged(Editable e) {}
        });

        LinearLayout buttons = new LinearLayout(this);

        Button add = new Button(this);
        add.setText("➕ Adicionar rede");
        add.setOnClickListener(v -> dialog(null));

        Button theme = new Button(this);
        theme.setText("🌙 Tema");
        theme.setOnClickListener(v -> toggleTheme());

        buttons.addView(add, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(theme, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(buttons);

        render("");
    }

    private void render(String query) {
        if (listBox == null) return;

        listBox.removeAllViews();
        String normalized = query.toLowerCase(Locale.ROOT);

        for (Net net : nets) {
            if (!normalized.isEmpty()
                && !net.ssid.toLowerCase(Locale.ROOT).contains(normalized)) {
                continue;
            }

            TextView item = tv("🔒 " + net.ssid + " • " + net.sec, 16);
            item.setBackgroundColor(Color.WHITE);
            item.setOnClickListener(v -> showNetwork(net));
            listBox.addView(item);
        }
    }

    private void showNetwork(Net net) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);

        ImageView qr = new ImageView(this);
        box.addView(qr, new LinearLayout.LayoutParams(-1, dp(240)));

        TextView name = tv(net.ssid, 19);
        name.setGravity(Gravity.CENTER);
        box.addView(name);

        TextView password = tv("Senha: " + net.pass, 15);
        password.setGravity(Gravity.CENTER);
        password.setOnClickListener(v -> {
            ClipboardManager clipboard =
                (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);

            if (clipboard != null) {
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("Senha Wi-Fi", net.pass)
                );
                Toast.makeText(
                    this, "Senha copiada", Toast.LENGTH_SHORT
                ).show();
            }
        });
        box.addView(password);

        TextView security = tv("Segurança: " + net.sec, 13);
        security.setGravity(Gravity.CENTER);
        box.addView(security);

        LinearLayout actions = new LinearLayout(this);

        Button edit = new Button(this);
        edit.setText("✏️ Editar");
        edit.setOnClickListener(v -> dialog(net));

        Button delete = new Button(this);
        delete.setText("🗑️ Excluir");
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Excluir rede")
            .setMessage("Deseja excluir " + net.ssid + "?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir", (d, w) -> {
                nets.remove(net);
                save();
                render(search.getText().toString());
            })
            .show());

        actions.addView(edit, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(delete, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(actions);

        listBox.removeAllViews();
        listBox.addView(box);

        try {
            String wifi = "WIFI:T:" + net.sec
                + ";S:" + esc(net.ssid)
                + ";P:" + esc(net.pass) + ";;";

            BitMatrix matrix = new MultiFormatWriter().encode(
                wifi, BarcodeFormat.QR_CODE, 700, 700
            );

            Bitmap bitmap = Bitmap.createBitmap(
                700, 700, Bitmap.Config.ARGB_8888
            );

            for (int y = 0; y < 700; y++) {
                for (int x = 0; x < 700; x++) {
                    bitmap.setPixel(
                        x, y,
                        matrix.get(x, y) ? Color.BLACK : Color.WHITE
                    );
                }
            }

            qr.setImageBitmap(bitmap);

        } catch (Exception e) {
            Toast.makeText(
                this, "Erro ao gerar QR Code.", Toast.LENGTH_SHORT
            ).show();
        }
    }

    private String esc(String value) {
        return value.replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:");
    }

    private void dialog(Net edit) {
        LinearLayout layout = new LinearLayout(this);
        layout.setPadding(dp(16), 0, dp(16), 0);
        layout.setOrientation(LinearLayout.VERTICAL);

        EditText ssid = new EditText(this);
        ssid.setHint("Nome da rede");

        EditText password = new EditText(this);
        password.setHint("Senha");

        Spinner security = new Spinner(this);
        String[] options = {"WPA2", "WPA3", "WEP", "nopass"};
        security.setAdapter(new ArrayAdapter<>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            options
        ));

        if (edit != null) {
            ssid.setText(edit.ssid);
            password.setText(edit.pass);

            for (int i = 0; i < options.length; i++) {
                if (options[i].equals(edit.sec)) {
                    security.setSelection(i);
                    break;
                }
            }
        }

        layout.addView(ssid);
        layout.addView(password);
        layout.addView(security);

        new AlertDialog.Builder(this)
            .setTitle(edit == null ? "Adicionar rede" : "Editar rede")
            .setView(layout)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", (d, w) -> {
                String name = ssid.getText().toString().trim();

                if (name.isEmpty()) {
                    Toast.makeText(
                        this, "Informe o nome da rede.", Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                if (edit == null) {
                    nets.add(new Net(
                        name,
                        options[security.getSelectedItemPosition()],
                        password.getText().toString()
                    ));
                } else {
                    edit.ssid = name;
                    edit.pass = password.getText().toString();
                    edit.sec = options[security.getSelectedItemPosition()];
                }

                save();
                render("");
            })
            .show();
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
            Toast.makeText(
                this, "Erro ao salvar as redes.", Toast.LENGTH_SHORT
            ).show();
        }
    }

    private void toggleTheme() {
        if (root == null) return;

        boolean dark = root.getTag() == null;
        root.setTag(dark ? Boolean.TRUE : Boolean.FALSE);

        root.setBackgroundColor(
            dark ? Color.rgb(17, 24, 39) : Color.rgb(245, 247, 250)
        );
    }

    @Override
    protected void onDestroy() {
        if (cancellationSignal != null) {
            cancellationSignal.cancel();
        }

        if (executor instanceof java.util.concurrent.ExecutorService) {
            ((java.util.concurrent.ExecutorService) executor).shutdown();
        }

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
