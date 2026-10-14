package com.emtudodai.wifi;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final ArrayList<Net> networks = new ArrayList<>();
    private SharedPreferences prefs;
    private Executor executor;
    private CancellationSignal cancellationSignal;

    private LinearLayout root, header, listBox;
    private EditText search;
    private TextView title, subtitle, hint;
    private boolean dark;
    private int bg, panel, fg, muted, accent, fieldBg, line;
    private String currentQuery = "";

    private static class Net {
        String ssid, sec, pass;
        Net(String s, String t, String p) { ssid=s; sec=t; pass=p; }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("wifi", MODE_PRIVATE);
        executor = Executors.newSingleThreadExecutor();
        dark = prefs.getBoolean("dark_theme", false);
        load();
        showAuth();
    }

    private void showAuth() {
        if (Build.VERSION.SDK_INT < 30) {
            buildUI();
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("Em TUDO dai graças")
                .setSubtitle("Desbloqueie para ver suas redes Wi-Fi")
                .setDescription("Use sua biometria ou o método de desbloqueio do aparelho.")
                .setNegativeButton("Cancelar", getMainExecutor(),
                        (dialog, which) -> finish())
                .build();
        cancellationSignal = new CancellationSignal();
        prompt.authenticate(cancellationSignal, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        runOnUiThread(() -> buildUI());
                    }
                    @Override public void onAuthenticationFailed() {
                        // Permite tentar novamente.
                    }
                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        if (!isFinishing()) finish();
                    }
                });
    }

    private void load() {
        networks.clear();
        String raw = prefs.getString("nets", "[]");
        try {
            JSONArray a = new JSONArray(raw);
            for (int i=0; i<a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                networks.add(new Net(o.optString("ssid"), o.optString("sec", "WPA2"),
                        o.optString("pass")));
            }
        } catch (Exception ignored) {}
    }

    private void save() {
        JSONArray a = new JSONArray();
        try {
            for (Net n : networks) {
                JSONObject o = new JSONObject();
                o.put("ssid", n.ssid); o.put("sec", n.sec); o.put("pass", n.pass);
                a.put(o);
            }
        } catch (Exception ignored) {}
        prefs.edit().putString("nets", a.toString()).apply();
    }

    private void colors() {
        bg = dark ? Color.rgb(18,22,29) : Color.rgb(245,247,250);
        panel = dark ? Color.rgb(31,38,49) : Color.WHITE;
        fg = dark ? Color.rgb(242,245,249) : Color.rgb(28,37,50);
        muted = dark ? Color.rgb(174,184,198) : Color.rgb(99,110,126);
        accent = dark ? Color.rgb(130,177,255) : Color.rgb(35,95,190);
        fieldBg = dark ? Color.rgb(39,47,60) : Color.WHITE;
        line = dark ? Color.rgb(64,75,91) : Color.rgb(218,224,232);
    }

    private void buildUI() {
        colors();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(18));
        root.setBackgroundColor(bg);

        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(0, dp(4), 0, dp(12));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_em_tudo);
        logo.setAdjustViewBounds(true);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(logo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(108)));

        title = text("Em TUDO dai graças", 23, true, fg);
        title.setGravity(Gravity.CENTER);
        title.setVisibility(View.GONE); // A logo já contém a identificação visual.
        header.addView(title);
        subtitle = text("Suas redes Wi-Fi, organizadas e protegidas", 14, false, muted);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(4);
        header.addView(subtitle, sp);
        content.addView(header);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setHint("Digite o nome da rede para buscar");
        search.setHintTextColor(muted);
        search.setTextColor(fg);
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        search.setBackground(roundBg(fieldBg, line));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.topMargin = dp(8);
        content.addView(search, ep);

        hint = text("Digite o nome de uma rede para encontrá-la.", 14, false, muted);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(8), dp(26), dp(8), dp(18));
        content.addView(hint);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(listBox);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        Button add = button("+ Adicionar rede", true);
        add.setOnClickListener(v -> editNetwork(-1));
        actions.addView(add, new LinearLayout.LayoutParams(-1, dp(50)));
        Button theme = button(dark ? "☀ Usar tema claro" : "☾ Usar tema escuro", false);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, dp(46));
        tp.topMargin = dp(9);
        theme.setOnClickListener(v -> {
            dark = !dark;
            prefs.edit().putBoolean("dark_theme", dark).apply();
            buildUI();
        });
        actions.addView(theme, tp);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = dp(12);
        content.addView(actions, ap);

        page.addView(content);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) {
                currentQuery = s.toString();
                render(currentQuery);
            }
            @Override public void afterTextChanged(Editable e) {}
        });
        render("");
    }

    private void render(String query) {
        if (listBox == null) return;
        listBox.removeAllViews();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            hint.setText("Digite o nome de uma rede para encontrá-la.");
            hint.setVisibility(View.VISIBLE);
            return;
        }
        int found = 0;
        for (int i=0; i<networks.size(); i++) {
            Net n = networks.get(i);
            if (!n.ssid.toLowerCase(Locale.ROOT).contains(q)) continue;
            final int index = i;
            found++;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            card.setBackground(roundBg(panel, line));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = dp(8);
            listBox.addView(card, cp);

            TextView name = text(n.ssid, 18, true, fg);
            card.addView(name);
            TextView security = text(n.sec, 13, false, muted);
            LinearLayout.LayoutParams secp = new LinearLayout.LayoutParams(-1, -2);
            secp.topMargin = dp(3);
            card.addView(security, secp);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = dp(9);
            card.addView(row, rp);
            Button view = smallButton("Ver QR / senha", true);
            view.setOnClickListener(v -> showNetwork(index));
            row.addView(view, new LinearLayout.LayoutParams(0, dp(42), 1));
            Button edit = smallButton("Editar", false);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(42), 1);
            bp.leftMargin = dp(8);
            edit.setOnClickListener(v -> editNetwork(index));
            row.addView(edit, bp);
        }
        hint.setVisibility(View.VISIBLE);
        hint.setText(found == 0 ? "Nenhuma rede encontrada." : found + (found == 1 ? " rede encontrada." : " redes encontradas."));
    }

    private void showNetwork(int index) {
        if (index < 0 || index >= networks.size()) return;
        Net n = networks.get(index);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(18), dp(12), dp(18), dp(12));
        box.setBackgroundColor(panel);

        ImageView qr = new ImageView(this);
        try {
            String type = n.sec.equalsIgnoreCase("nopass") ? "nopass" :
                    (n.sec.equalsIgnoreCase("WEP") ? "WEP" : "WPA");
            String payload = "WIFI:T:" + type + ";S:" + escape(n.ssid) + ";P:" +
                    escape(n.pass) + ";;";
            qr.setImageBitmap(makeQr(payload, 640));
        } catch (Exception e) {
            new AlertDialog.Builder(this).setMessage("Não foi possível gerar o QR Code.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        qr.setBackgroundColor(Color.WHITE);
        qr.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.addView(qr, new LinearLayout.LayoutParams(dp(250), dp(250)));

        TextView ssid = text("Rede: " + n.ssid, 17, true, fg);
        ssid.setPadding(0, dp(12), 0, dp(5));
        box.addView(ssid);
        TextView pass = text(n.sec.equalsIgnoreCase("nopass") ? "Sem senha" : "Senha: " + n.pass,
                16, false, fg);
        pass.setGravity(Gravity.CENTER);
        pass.setPadding(0, dp(4), 0, dp(10));
        pass.setOnClickListener(v -> copy(n.pass));
        box.addView(pass);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Detalhes da rede")
                .setView(scroll)
                .setPositiveButton("Copiar senha", (d,w) -> copy(n.pass))
                .setNeutralButton("Editar", (d,w) -> editNetwork(index))
                .setNegativeButton("Fechar", null).create();
        dialog.setOnShowListener(d -> styleDialog(dialog));
        dialog.show();
        styleDialog(dialog);
    }

    private void editNetwork(int index) {
        boolean editing = index >= 0 && index < networks.size();
        Net old = editing ? networks.get(index) : new Net("", "WPA2", "");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));

        EditText ssid = input("Nome da rede (SSID)", old.ssid);
        EditText pass = input("Senha (deixe vazia se não houver)", old.pass);
        EditText sec = input("Segurança: WPA2, WPA3, WEP ou nopass", old.sec);
        box.addView(ssid); box.addView(pass); box.addView(sec);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editing ? "Editar rede" : "Adicionar rede")
                .setView(box)
                .setPositiveButton("Salvar", null)
                .setNegativeButton("Cancelar", null)
                .setNeutralButton(editing ? "Excluir" : null, null)
                .create();
        dialog.setOnShowListener(unused -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = ssid.getText().toString().trim();
                String password = pass.getText().toString();
                String security = sec.getText().toString().trim();
                if (name.isEmpty()) {
                    ssid.setError("Informe o nome da rede");
                    return;
                }
                if (security.isEmpty()) security = "WPA2";
                if (!security.equalsIgnoreCase("nopass") && password.isEmpty()) {
                    new AlertDialog.Builder(this).setMessage("Informe a senha ou use 'nopass' para rede aberta.")
                            .setPositiveButton("OK", null).show();
                    return;
                }
                Net updated = new Net(name, normalizeSec(security), password);
                if (editing) networks.set(index, updated); else networks.add(updated);
                save();
                dialog.dismiss();
                render(currentQuery);
            });
            if (editing) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    new AlertDialog.Builder(this).setTitle("Excluir rede?")
                            .setMessage("A rede \"" + old.ssid + "\" será removida.")
                            .setNegativeButton("Cancelar", null)
                            .setPositiveButton("Excluir", (d,w) -> {
                                networks.remove(index);
                                save();
                                dialog.dismiss();
                                render(currentQuery);
                            }).show();
                });
            }
        });
        dialog.show();
        styleDialog(dialog);
    }

    private String normalizeSec(String s) {
        String v = s.trim().toUpperCase(Locale.ROOT);
        if (v.equals("NOPASS") || v.equals("ABERTA") || v.equals("SEM SENHA")) return "nopass";
        if (v.equals("WEP")) return "WEP";
        if (v.equals("WPA3")) return "WPA3";
        return "WPA2";
    }

    private EditText input(String hintText, String value) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(hintText);
        e.setText(value);
        e.setTextColor(fg);
        e.setHintTextColor(muted);
        e.setPadding(dp(10), dp(10), dp(10), dp(10));
        e.setBackground(roundBg(fieldBg, line));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(7);
        e.setLayoutParams(p);
        return e;
    }

    private void copy(String value) {
        ClipboardManager cb = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        cb.setPrimaryClip(ClipData.newPlainText("Senha Wi-Fi", value == null ? "" : value));
        android.widget.Toast.makeText(this, "Copiado para a área de transferência", android.widget.Toast.LENGTH_SHORT).show();
    }

    private Bitmap makeQr(String value, int size) throws Exception {
        Map<EncodeHintType,Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 2);
        BitMatrix matrix = new MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, size, size, hints);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        for (int x=0; x<size; x++) for (int y=0; y<size; y++)
            bitmap.setPixel(x, y, matrix.get(x,y) ? Color.BLACK : Color.WHITE);
        return bitmap;
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;")
                .replace(",", "\\,").replace(":", "\\:");
    }

    private TextView text(String value, int size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(primary ? Color.WHITE : fg);
        b.setBackground(roundBg(primary ? (dark ? Color.rgb(49,104,190) : Color.rgb(35,95,190)) : panel, line));
        return b;
    }

    private Button smallButton(String label, boolean primary) {
        Button b = button(label, primary);
        b.setTextSize(14);
        return b;
    }

    private android.graphics.drawable.GradientDrawable roundBg(int color, int stroke) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(13));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(
                android.R.drawable.dialog_holo_light_frame);
        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);
        if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent);
        if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null)
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(accent);
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override protected void onDestroy() {
        if (cancellationSignal != null) cancellationSignal.cancel();
        if (executor instanceof java.util.concurrent.ExecutorService)
            ((java.util.concurrent.ExecutorService)executor).shutdown();
        super.onDestroy();
    }
}
