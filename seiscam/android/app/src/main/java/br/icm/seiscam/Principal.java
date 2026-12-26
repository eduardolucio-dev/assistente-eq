package br.icm.seiscam;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class Principal extends Activity implements SurfaceHolder.Callback {
    private static final int VIOLETA = 0xFF6D28D9, VERDE = 0xFF22C55E, VERMELHO = 0xFFEF4444, CINZA = 0xFF9A9AB5, PAINEL = 0xE612121D, LINHA = 0xFF2A2A40;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences pref;
    private Ajustes aj;
    private Motor motor; private Som som;
    private final Rede[] rede = new Rede[1];
    private WifiManager.WifiLock wifi;
    private boolean conectado, estadoMarcado; private int vaga; private String nomeCam = "", tally = "livre", situacao = "";

    private FrameLayout raiz; private SurfaceView visor; private View borda, preto; private TextView selo, info, txtSituacao, gigante, avisoPerm; private LinearLayout cartao, botoes, permissao;
    private Button bLuz, bMic; private EditText campo; private TextView txtCodigo; private LinearLayout opcoes; private Cofre cofre;
    private WifiManager.MulticastLock difusao;

    // ---------------------------------------------------------------- tela
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable fundo(int cor, float raio, int linha) { GradientDrawable g = new GradientDrawable(); g.setColor(cor); g.setCornerRadius(dp(raio)); if (linha != 0) g.setStroke(dp(1), linha); return g; }
    private TextView texto(String s, float sp, int cor, boolean forte) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(cor); if (forte) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
    private Button botao(String s, boolean destaque, View.OnClickListener c) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setTextSize(14); b.setStateListAnimator(null);
        b.setBackground(fundo(destaque ? VIOLETA : PAINEL, 10, destaque ? 0xFF8B5CF6 : LINHA)); b.setPadding(dp(16), 0, dp(16), 0); b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48)); b.setOnClickListener(c); return b;
    }
    private static FrameLayout.LayoutParams em(int w, int h, int g) { return new FrameLayout.LayoutParams(w, h, g); }
    private static final int ENCH = FrameLayout.LayoutParams.MATCH_PARENT, AJUS = FrameLayout.LayoutParams.WRAP_CONTENT;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        pref = getSharedPreferences("seiscam", MODE_PRIVATE);
        aj = new Ajustes(pref); cofre = new Cofre(pref);
        if (Build.VERSION.SDK_INT >= 31) getWindow().setHideOverlayWindows(true); // nenhum outro app desenha por cima deste
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        raiz = new FrameLayout(this); raiz.setBackgroundColor(Color.BLACK);
        visor = new SurfaceView(this); visor.getHolder().addCallback(this); raiz.addView(visor, em(ENCH, ENCH, 0));
        borda = new View(this); raiz.addView(borda, em(ENCH, ENCH, 0));

        LinearLayout topo = new LinearLayout(this); topo.setGravity(Gravity.CENTER_VERTICAL);
        selo = texto("", 15, Color.WHITE, true); selo.setPadding(dp(12), dp(6), dp(12), dp(6)); topo.addView(selo);
        info = texto("", 13, Color.WHITE, false); info.setPadding(dp(12), dp(6), dp(12), dp(6)); info.setBackground(fundo(0x99000000, 8, 0));
        LinearLayout.LayoutParams li = new LinearLayout.LayoutParams(AJUS, AJUS); li.leftMargin = dp(8); topo.addView(info, li);
        FrameLayout.LayoutParams pt = em(AJUS, AJUS, Gravity.TOP | Gravity.START); pt.setMargins(dp(18), dp(16), 0, 0); raiz.addView(topo, pt);

        botoes = new LinearLayout(this); botoes.setOrientation(LinearLayout.VERTICAL);
        bLuz = botao("Lanterna", false, v -> local("luz", !aj.sim("luz")));
        bMic = botao("Microfone", false, v -> { boolean liga = !aj.sim("mic") || pref.getBoolean("mudo", false); pref.edit().putBoolean("mudo", !liga).apply(); local("mic", liga); });
        for (Button x : new Button[]{botao("Trocar lente", false, v -> trocarLente()), bLuz, bMic, botao("Apagar tela", false, v -> local("tela", "economia")), botao("Conexão", false, v -> { cartao.setVisibility(cartao.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); })}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(128), dp(48)); p.bottomMargin = dp(8); botoes.addView(x, p);
        }
        FrameLayout.LayoutParams pb = em(AJUS, AJUS, Gravity.END | Gravity.CENTER_VERTICAL); pb.rightMargin = dp(18); raiz.addView(botoes, pb);

        cartao = new LinearLayout(this); cartao.setOrientation(LinearLayout.VERTICAL); cartao.setBackground(fundo(0xF212121D, 16, LINHA)); cartao.setPadding(dp(22), dp(18), dp(22), dp(18)); cartao.setClickable(true);
        TextView marca = texto("SeisCam", 24, Color.WHITE, true); cartao.addView(marca);
        txtSituacao = texto("", 15, 0xFFC4B5FD, false); txtSituacao.setPadding(0, dp(4), 0, dp(12)); cartao.addView(txtSituacao);
        opcoes = new LinearLayout(this); opcoes.setOrientation(LinearLayout.VERTICAL); cartao.addView(opcoes);
        TextView dica = texto("Abra o SeisCam no computador, na mesma rede Wi‑Fi. A conexão é automática. Com cabo USB, ligue a Ancoragem USB.", 13, CINZA, false); cartao.addView(dica);
        txtCodigo = texto("", 13, CINZA, false); txtCodigo.setPadding(0, dp(8), 0, 0); cartao.addView(txtCodigo);
        LinearLayout l = new LinearLayout(this); l.setPadding(0, dp(12), 0, 0);
        campo = new EditText(this); campo.setHint("Só se não achar: 192.168.0.10"); campo.setHintTextColor(0xFF6B6B88); campo.setTextColor(Color.WHITE); campo.setTextSize(15); campo.setSingleLine(); campo.setText(pref.getString("endereco", ""));
        campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); campo.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI); campo.setBackground(fundo(0xFF0A0A12, 10, LINHA)); campo.setPadding(dp(12), 0, dp(12), 0);
        campo.setOnEditorActionListener((v, a, e) -> { conectarEm(); return true; });
        l.addView(campo, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams pc = new LinearLayout.LayoutParams(AJUS, dp(48)); pc.leftMargin = dp(8); l.addView(botao("Conectar", true, v -> conectarEm()), pc);
        cartao.addView(l);
        LinearLayout.LayoutParams pe = new LinearLayout.LayoutParams(ENCH, dp(48)); pe.topMargin = dp(8);
        cartao.addView(botao("Esquecer computador", false, v -> { cofre.esquecer(); campo.setText(""); pref.edit().remove("endereco").apply(); if (rede[0] != null) rede[0].trocarEndereco(""); }), pe);
        cartao.setFilterTouchesWhenObscured(true);
        raiz.addView(cartao, em(dp(420), AJUS, Gravity.CENTER));

        permissao = new LinearLayout(this); permissao.setOrientation(LinearLayout.VERTICAL); permissao.setGravity(Gravity.CENTER); permissao.setBackgroundColor(0xFF0A0A12); permissao.setClickable(true); permissao.setPadding(dp(40), 0, dp(40), 0);
        avisoPerm = texto("O SeisCam precisa da câmera para transmitir a imagem ao computador.", 17, Color.WHITE, false); avisoPerm.setGravity(Gravity.CENTER); avisoPerm.setPadding(0, 0, 0, dp(16)); permissao.addView(avisoPerm);
        permissao.addView(botao("Permitir câmera", true, v -> pedirPermissao(true)), new LinearLayout.LayoutParams(AJUS, dp(48))); permissao.setVisibility(View.GONE); raiz.addView(permissao, em(ENCH, ENCH, 0));

        preto = new View(this); preto.setBackgroundColor(Color.BLACK); preto.setVisibility(View.GONE); preto.setOnClickListener(v -> local("tela", "normal")); preto.setContentDescription("Tela apagada. Toque para acender"); raiz.addView(preto, em(ENCH, ENCH, 0));
        gigante = texto("", 200, Color.WHITE, true); gigante.setGravity(Gravity.CENTER); gigante.setBackgroundColor(VIOLETA); gigante.setVisibility(View.GONE); raiz.addView(gigante, em(ENCH, ENCH, 0));
        setContentView(raiz);

        ScaleGestureDetector pinca = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { local("zoom", aj.num("zoom") * d.getScaleFactor()); return true; }
        });
        boolean[] multi = {false};
        visor.setOnTouchListener((v, e) -> {
            pinca.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) multi[0] = false;
            if (e.getPointerCount() > 1) multi[0] = true;
            if (e.getActionMasked() == MotionEvent.ACTION_UP && !multi[0] && motor != null) {
                double a = aj.sim("vertical") ? 9.0 / 16 : 16.0 / 9, w = v.getWidth(), h = w / a; if (h > v.getHeight()) { h = v.getHeight(); w = h * a; }
                double x = (e.getX() - (v.getWidth() - w) / 2) / w, y = (e.getY() - (v.getHeight() - h) / 2) / h;
                if (x >= 0 && y >= 0 && x <= 1 && y <= 1) motor.focar(x, y);
            }
            return true;
        });
        orientar(); pintar();
        if (!permitida()) pedirPermissao(false);
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) raiz.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    private void orientar() { setRequestedOrientation(aj.sim("vertical") ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); }

    private void pintar() {
        if (som != null) som.ganho = (float) aj.num("ganho");
        boolean ar = tally.equals("programa");
        selo.setVisibility(conectado ? View.VISIBLE : View.GONE);
        selo.setText("CAM " + vaga + (ar ? "  ·  NO AR" : tally.equals("previa") ? "  ·  PRÉVIA" : ""));
        selo.setBackground(fundo(ar ? VERMELHO : tally.equals("previa") ? 0xFF15803D : 0xCC000000, 8, 0));
        String e = motor == null ? "" : motor.erro();
        info.setText(!e.isEmpty() ? e : conectado ? nomeCam + "  ·  " + (aj.inteiro("res") == 2160 ? "4K" : aj.inteiro("res") + "p") + " " + aj.inteiro("fps") + " fps" + (motor != null && motor.redeLenta() ? "  ·  rede lenta" : "") : situacao);
        GradientDrawable b = new GradientDrawable(); b.setColor(Color.TRANSPARENT);
        if (conectado && !tally.equals("livre")) b.setStroke(dp(6), ar ? VERMELHO : VERDE);
        borda.setBackground(b);
        String pc = rede[0] == null ? "" : rede[0].computador();
        txtCodigo.setVisibility(pc.isEmpty() ? View.GONE : View.VISIBLE); if (!pc.isEmpty()) txtCodigo.setText("Conexão criptografada. Código do computador: " + Cofre.codigo(pc));
        txtSituacao.setText(conectado ? "Conectado como câmera " + vaga : situacao);
        bLuz.setBackground(fundo(aj.sim("luz") ? VIOLETA : PAINEL, 10, LINHA));
        boolean micOk = !pref.getBoolean("mudo", false) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        bMic.setText(aj.sim("mic") && micOk ? "Microfone" : "Mudo"); bMic.setBackground(fundo(aj.sim("mic") && micOk ? PAINEL : 0xFF5C1720, 10, LINHA));
        boolean eco = aj.txt("tela").equals("economia");
        preto.setVisibility(eco ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams p = getWindow().getAttributes(); float br = eco ? .01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (p.screenBrightness != br) { p.screenBrightness = br; getWindow().setAttributes(p); }
        permissao.setVisibility(permitida() ? View.GONE : View.VISIBLE);
    }

    private void local(String k, Object v) { if (motor != null) try { motor.ajustar(new JSONObject().put(k, v), 0); } catch (JSONException e) { throw new IllegalStateException(e); } }
    private void trocarLente() {
        if (motor == null) return;
        JSONArray l = motor.caps.optJSONArray("lentes"); if (l == null || l.length() < 2) return;
        for (int i = 0; i < l.length(); i++) if (l.optJSONObject(i).optString("id").equals(aj.txt("lente"))) { local("lente", l.optJSONObject((i + 1) % l.length()).optString("id")); return; }
    }
    private void conectarEm() {
        String e = campo.getText().toString().trim().replaceFirst("^https?://", "").replaceFirst("[:/].*$", "");
        pref.edit().putString("endereco", e).apply(); campo.clearFocus();
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(campo.getWindowToken(), 0);
        if (rede[0] != null) rede[0].trocarEndereco(e);
    }

    // ---------------------------------------------------------------- permissões e ciclo de vida
    private boolean permitida() { return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }
    private void pedirPermissao(boolean toque) {
        if (toque && pref.getBoolean("pediu", false) && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) { // negada de vez: só pelas configurações
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))); return;
        }
        requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}, 1);
    }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { super.onRequestPermissionsResult(c, p, r); if (r.length > 0) pref.edit().putBoolean("pediu", true).apply(); if (permitida()) ligar(); pintar(); }
    @Override protected void onStart() { super.onStart(); if (permitida()) ligar(); pintar(); }
    @Override protected void onStop() { desligar(); super.onStop(); }

    @SuppressWarnings("deprecation")
    private void ligar() {
        if (motor != null) return;
        motor = new Motor(this, aj, rede, () -> ui.post(this::mudou));
        motor.girouTela(getWindowManager().getDefaultDisplay().getRotation());
        SurfaceHolder s = visor.getHolder(); if (s.getSurface() != null && s.getSurface().isValid()) motor.tela(s.getSurface(), visor.getWidth(), visor.getHeight());
        wifi = ((WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE)).createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SeisCam");
        wifi.acquire();
        difusao = ((WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE)).createMulticastLock("SeisCam"); difusao.acquire();
        pref.edit().remove("segredo").apply(); // da versão 1.0
        JSONObject ola = new JSONObject();
        String modelo = Build.MODEL.regionMatches(true, 0, Build.MANUFACTURER, 0, Build.MANUFACTURER.length()) ? Build.MODEL : Build.MANUFACTURER + " " + Build.MODEL;
        String nome = Settings.Global.getString(getContentResolver(), "device_name");
        try { ola.put("proto", 2).put("nome", nome == null || nome.isEmpty() ? Build.MODEL : nome).put("modelo", modelo); } catch (JSONException e) { throw new IllegalStateException(e); }
        rede[0] = new Rede(pref.getString("endereco", ""), ola, cofre, new Rede.Ouvinte() {
            @Override public void escolher(java.util.List<Busca.Pc> l) { ui.post(() -> oferecer(l)); }
            @Override public void situacao(String t, boolean c) { ui.post(() -> situacao(t, c, this)); }
            @Override public void comando(JSONObject c) { ui.post(() -> { if (motor != null) comandar(c); }); }
            @Override public void precisaChave() { Motor m = motor; if (m != null) m.chave(); }
            @Override public void taxa(double f) { Motor m = motor; if (m != null) m.taxa(f); }
            void situacao(String t, boolean c, Object o) { if (motor == null) return; situacao = t; if (c != conectado) { conectado = c; motor.transmitir(c); cartao.setVisibility(c ? View.GONE : View.VISIBLE); if (!c) tally = "livre"; } microfone(); pintar(); if (c) mudou(); }
        });
        getSystemService(DisplayManager.class).registerDisplayListener(giro, ui);
        ui.removeCallbacks(batida); ui.postDelayed(batida, 3000);
    }
    private String ofertas = "";
    private void oferecer(java.util.List<Busca.Pc> l) {
        StringBuilder k = new StringBuilder(); for (Busca.Pc p : l) k.append(p.chave).append(p.nome);
        if (k.toString().equals(ofertas)) return; // não recria o botão debaixo do dedo
        ofertas = k.toString(); opcoes.removeAllViews();
        for (Busca.Pc p : l) { LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(ENCH, dp(48)); x.bottomMargin = dp(8);
            opcoes.addView(botao(p.nome + "  ·  " + Cofre.codigo(p.chave), true, v -> { if (rede[0] != null) rede[0].usar(p.chave); }), x); }
    }
    private void desligar() {
        ui.removeCallbacks(batida); getSystemService(DisplayManager.class).unregisterDisplayListener(giro);
        if (rede[0] != null) { rede[0].parar(); rede[0] = null; }
        conectado = false; tally = "livre"; microfone();
        if (motor != null) { motor.fechar(); motor = null; }
        if (wifi != null) { wifi.release(); wifi = null; } if (difusao != null) { difusao.release(); difusao = null; }
        aj.por("luz", false); aj.por("tela", "normal");
        cartao.setVisibility(View.VISIBLE);
    }
    private void microfone() {
        // Mudo no celular vence: o computador não consegue religar o microfone.
        boolean quer = conectado && aj.sim("mic") && !pref.getBoolean("mudo", false) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (quer && som == null) { som = new Som((d, t) -> { Rede r = rede[0]; if (r != null) r.audio(d, t); }); som.ganho = (float) aj.num("ganho"); }
        else if (!quer && som != null) { som.parar(); som = null; }
    }

    // ---------------------------------------------------------------- comandos e estado
    private void comandar(JSONObject c) {
        switch (c.optString("cmd")) {
            case "aceito": vaga = c.optInt("vaga"); nomeCam = c.optString("nome"); break;
            case "tally": tally = c.optString("v"); break;
            case "chave": motor.chave(); return;
            case "ajustar": { JSONObject v = c.optJSONObject("v"); if (v != null) motor.ajustar(v, Math.min(30000, c.optLong("rampa"))); return; }
            case "focar": motor.focar(c.optDouble("x", .5), c.optDouble("y", .5)); return;
            case "padrao": motor.padrao(); return;
            case "identificar": identificar(); return;
            default: return;
        }
        pintar();
    }
    @SuppressWarnings("deprecation")
    private void identificar() {
        gigante.setText(String.valueOf(vaga)); gigante.setVisibility(View.VISIBLE);
        WindowManager.LayoutParams p = getWindow().getAttributes(); p.screenBrightness = 1; getWindow().setAttributes(p);
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE); if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 200, 150, 200}, -1));
        ui.postDelayed(() -> { gigante.setVisibility(View.GONE); pintar(); }, 3500);
    }
    private final Runnable batida = new Runnable() { @Override public void run() { mudou(); ui.postDelayed(this, 1000); } };

    /** Algo mudou: atualiza a tela e avisa o computador, no máximo 8 vezes por segundo. */
    private void mudou() {
        if (estadoMarcado) return;
        estadoMarcado = true;
        ui.postDelayed(() -> { estadoMarcado = false; if (motor == null) return; orientar(); microfone(); pintar(); enviarEstado(); }, 120);
    }
    private void enviarEstado() {
        Rede r = rede[0]; if (r == null || !conectado) return;
        try {
            JSONObject e = new JSONObject().put("s", aj.copia()).put("erro", motor.erro()).put("redeLenta", motor.redeLenta()).put("atraso", r.atraso());
            if (motor.caps.length() > 0) e.put("caps", motor.caps); else return;
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) e.put("bat", b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100))).put("carregando", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0).put("temp", b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0);
            if (Build.VERSION.SDK_INT >= 29) e.put("termico", getSystemService(PowerManager.class).getCurrentThermalStatus());
            r.estado(e);
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    // ---------------------------------------------------------------- superfície do visor
    /** Virar o celular 180° não recria a superfície; o aviso chega por aqui. */
    private final DisplayManager.DisplayListener giro = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int i) { }
        @Override public void onDisplayRemoved(int i) { }
        @SuppressWarnings("deprecation")
        @Override public void onDisplayChanged(int i) { if (motor != null) motor.girouTela(getWindowManager().getDefaultDisplay().getRotation()); }
    };
    @Override public void surfaceCreated(SurfaceHolder s) { }
    @SuppressWarnings("deprecation")
    @Override public void surfaceChanged(SurfaceHolder s, int f, int w, int h) { if (motor != null) { motor.girouTela(getWindowManager().getDefaultDisplay().getRotation()); motor.tela(s.getSurface(), w, h); } }
    @Override public void surfaceDestroyed(SurfaceHolder s) { if (motor != null) motor.tela(null, 0, 0); }
}
