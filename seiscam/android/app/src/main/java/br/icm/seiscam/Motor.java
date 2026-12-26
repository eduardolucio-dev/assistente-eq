package br.icm.seiscam;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaCodecInfo;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Une câmera, enquadramento, cor e codificador. Todo o estado é mexido na thread "camera". */
final class Motor {
    interface Ouvinte { void mudou(); }

    private final Context app;
    private final CameraManager cm;
    final Ajustes aj;
    private final Rede[] rede;
    private final Ouvinte ouv;
    private final HandlerThread th = new HandlerThread("camera");
    private final Handler h;
    private final Pintor pintor = new Pintor();
    private final List<JSONObject> lentes = new ArrayList<>();
    private final Map<String, CameraCharacteristics> dados = new HashMap<>();
    private final MediaCodecInfo.VideoCapabilities capEnc = Codificador.capacidades();

    private CameraDevice cam; private CameraCaptureSession ses; private CaptureRequest.Builder req; private Surface supCam;
    private CameraCharacteristics cc; private String aberta = "";
    private Codificador enc; private String encCfg = "";
    private boolean transmitir, fechado, abrindo; private volatile String erro = "";
    private double fator = 1; private int rotTela;
    private MeteringRectangle ponto; private int geracao;
    private Runnable rampa;
    volatile JSONObject caps = new JSONObject();

    Motor(Context c, Ajustes aj, Rede[] rede, Ouvinte o) {
        app = c.getApplicationContext(); this.aj = aj; this.rede = rede; ouv = o;
        cm = app.getSystemService(CameraManager.class);
        pintor.porteiro = () -> { Rede n = rede[0]; return n == null || n.folga(); };
        th.start(); h = new Handler(th.getLooper());
        h.post(() -> { listar(); abrir(); });
    }

    // ---------------------------------------------------------------- lentes e recursos
    private void listar() {
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics k = cm.getCameraCharacteristics(id);
                if (!tem(k.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES), CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) continue;
                StreamConfigurationMap mapa = k.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (mapa == null || mapa.getOutputSizes(SurfaceTexture.class) == null) continue;
                dados.put(id, k);
                Range<Float> z = faixaZoom(k);
                lentes.add(new JSONObject().put("id", id).put("nome", nomeLente(k)).put("zMin", z.getLower().doubleValue()).put("zMax", z.getUpper().doubleValue()));
            }
            Map<String, Integer> vistos = new HashMap<>();
            for (JSONObject l : lentes) { // nomes repetidos ganham número
                int n = vistos.merge(l.getString("nome"), 1, Integer::sum);
                if (n > 1) l.put("nome", l.getString("nome") + " " + n);
            }
        } catch (CameraAccessException | JSONException | IllegalArgumentException e) { erro = "Não consegui listar as câmeras deste celular."; }
        if (lentes.isEmpty() && erro.isEmpty()) erro = "Este celular não tem câmera compatível.";
        if (!dados.containsKey(aj.txt("lente")) && !lentes.isEmpty()) aj.por("lente", lentes.get(0).optString("id"));
    }
    private static Range<Float> faixaZoom(CameraCharacteristics k) {
        if (Build.VERSION.SDK_INT >= 30) { Range<Float> r = k.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE); if (r != null) return r; }
        Float m = k.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
        return new Range<>(1f, m == null || m < 1 ? 1f : m);
    }
    private static String nomeLente(CameraCharacteristics k) {
        Integer f = k.get(CameraCharacteristics.LENS_FACING);
        if (f != null && f == CameraCharacteristics.LENS_FACING_FRONT) return "Frontal";
        if (f != null && f == CameraCharacteristics.LENS_FACING_EXTERNAL) return "Externa (USB)";
        float[] d = k.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS); SizeF s = k.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        if (d == null || d.length == 0 || s == null || s.getWidth() <= 0) return "Traseira";
        double eq = d[0] * 43.27 / Math.hypot(s.getWidth(), s.getHeight());
        return eq < 20 ? "Traseira ultra-angular" : eq > 45 ? "Traseira teleobjetiva" : "Traseira principal";
    }
    private static boolean tem(int[] a, int v) { if (a != null) for (int x : a) if (x == v) return true; return false; }
    private boolean modo(CameraCharacteristics.Key<int[]> k, int v) { return cc != null && tem(cc.get(k), v); }

    private Size tamanhoCamera(int res) {
        StreamConfigurationMap mapa = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size melhor = null; int alvo = res * 16 / 9;
        for (Size z : mapa.getOutputSizes(SurfaceTexture.class)) {
            if (Math.abs(z.getWidth() * 9 - z.getHeight() * 16) > z.getHeight() / 4) continue; // só 16:9
            if (melhor == null || Math.abs(z.getWidth() - alvo) < Math.abs(melhor.getWidth() - alvo)) melhor = z;
        }
        if (melhor == null) for (Size z : mapa.getOutputSizes(SurfaceTexture.class)) if (melhor == null || Math.abs(z.getWidth() - alvo) < Math.abs(melhor.getWidth() - alvo)) melhor = z;
        return melhor;
    }
    private Range<Integer> faixaFps(int fps) {
        Range<Integer> m = null; Range<Integer>[] rs = cc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (rs != null) for (Range<Integer> r : rs) if (r.getUpper() == fps && (m == null || r.getLower() > m.getLower())) m = r;
        return m;
    }
    private void montarCaps() {
        try {
            JSONObject c = new JSONObject().put("lentes", new JSONArray(lentes));
            int[] cs = cc.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            Range<Integer> iso = cc.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE); Range<Long> obt = cc.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
            if (tem(cs, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) && iso != null && obt != null)
                c.put("iso", new JSONArray().put(iso.getLower()).put(iso.getUpper())).put("obt", new JSONArray().put(obt.getLower()).put(obt.getUpper()));
            Range<Integer> ev = cc.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE); android.util.Rational p = cc.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
            if (ev != null && p != null) c.put("ev", new JSONArray().put(ev.getLower()).put(ev.getUpper()).put(p.doubleValue()));
            Float perto = cc.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            c.put("focoManual", perto != null && perto > 0 && modo(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CaptureRequest.CONTROL_AF_MODE_OFF));
            c.put("luz", Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)));
            c.put("estab", modo(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES, 1) || modo(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION, 1));
            c.put("ruido", modo(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, 0) && modo(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, 1));
            c.put("nitidez", modo(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES, 0) && modo(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES, 2));
            JSONArray wb = new JSONArray();
            for (String[] w : WB) if (modo(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES, Integer.parseInt(w[1]))) wb.put(w[0]);
            if (modo(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT)) wb.put("manual");
            c.put("wb", wb);
            JSONArray res = new JSONArray(), fps = new JSONArray();
            for (int r : new int[]{720, 1080, 2160}) { Size z = tamanhoCamera(r); if (z.getHeight() >= r * .95 && (capEnc == null || capEnc.isSizeSupported(r * 16 / 9, r))) res.put(r); }
            if (res.length() == 0) res.put(720);
            StreamConfigurationMap mapa = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP); Size z = tamanhoCamera(aj.inteiro("res"));
            long min = mapa.getOutputMinFrameDuration(SurfaceTexture.class, z);
            for (int f : new int[]{24, 25, 30, 60}) if (faixaFps(f) != null && (min == 0 || 1e9 / min > f - 1)) fps.put(f);
            if (fps.length() == 0) fps.put(30);
            c.put("res", res).put("fps", fps);
            caps = c;
            if (!contem(res, aj.inteiro("res"))) aj.por("res", res.getInt(res.length() - 1));
            if (!contem(fps, aj.inteiro("fps"))) aj.por("fps", contem(fps, 30) ? 30 : fps.getInt(0));
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    private static boolean contem(JSONArray a, int v) { for (int i = 0; i < a.length(); i++) if (a.optInt(i) == v) return true; return false; }
    private static final String[][] WB = {{"auto", "" + CaptureRequest.CONTROL_AWB_MODE_AUTO}, {"incandescente", "" + CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT},
        {"fluorescente", "" + CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT}, {"dia", "" + CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT}, {"nublado", "" + CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT}};

    // ---------------------------------------------------------------- abrir e fechar
    @SuppressLint("MissingPermission")
    private void abrir() {
        if (fechado || abrindo) return;
        String id = aj.txt("lente");
        cc = dados.get(id);
        if (cc == null) { ouv.mudou(); return; }
        montarCaps();
        ponto = null; if (aj.txt("foco").equals("ponto")) aj.por("foco", "auto");
        abrindo = true; int g = ++geracao;
        try {
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) { abrindo = false; if (fechado || g != geracao) { d.close(); if (!fechado && cam == null) abrir(); return; } cam = d; aberta = id; erro = ""; sessao(); }
                @Override public void onDisconnected(CameraDevice d) { perdeu(d, "Outro app está usando a câmera do celular."); }
                @Override public void onError(CameraDevice d, int e) { perdeu(d, e == ERROR_CAMERA_IN_USE || e == ERROR_MAX_CAMERAS_IN_USE ? "Outro app está usando a câmera do celular." : "A câmera do celular parou (erro " + e + "). Tentando de novo…"); }
            }, h);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) { abrindo = false; erro = "Não consegui abrir a câmera. Tentando de novo…"; tentarDepois(); }
        ouv.mudou();
    }
    private void perdeu(CameraDevice d, String m) {
        abrindo = false; d.close(); if (cam == d || cam == null) { cam = null; ses = null; }
        if (fechado) return;
        erro = m; ouv.mudou(); tentarDepois();
    }
    private void tentarDepois() { h.postDelayed(() -> { if (cam == null) abrir(); }, 2000); }
    private void fecharCamera() {
        geracao++;
        if (ses != null) { try { ses.close(); } catch (IllegalStateException ignored) { } ses = null; }
        if (cam != null) { cam.close(); cam = null; }
        if (supCam != null) { supCam.release(); supCam = null; }
        aberta = "";
    }
    private void reabrir() { fecharCamera(); abrir(); }

    @SuppressWarnings("deprecation")
    private void sessao() {
        if (cam == null) return;
        Size z = tamanhoCamera(aj.inteiro("res"));
        SurfaceTexture st = pintor.textura();
        st.setDefaultBufferSize(z.getWidth(), z.getHeight());
        if (supCam != null) supCam.release();
        supCam = new Surface(st);
        Integer fonte = cc.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE);
        pintor.relogio(fonte != null && fonte == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME ? SystemClock.elapsedRealtimeNanos() - System.nanoTime() : 0);
        try {
            req = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            req.addTarget(supCam);
            CameraDevice dono = cam;
            cam.createCaptureSession(Collections.singletonList(supCam), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { if (cam != dono) { s.close(); return; } ses = s; codificar(); repetir(); ouv.mudou(); }
                @Override public void onConfigureFailed(CameraCaptureSession s) { erro = "Este celular não aceitou a resolução escolhida."; if (aj.inteiro("res") > 720) { aj.por("res", 720); h.post(Motor.this::reabrir); } ouv.mudou(); }
            }, h);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) { reiniciarDepois(); }
    }
    private void reiniciarDepois() { fecharCamera(); tentarDepois(); }

    /** Liga, desliga ou recria o codificador conforme resolução, quadros e formato. */
    private void codificar() {
        int r = aj.inteiro("res"), f = aj.inteiro("fps"); boolean v = aj.sim("vertical");
        int w = v ? r : r * 16 / 9, a = v ? r * 16 / 9 : r;
        String cfg = transmitir && ses != null ? w + "x" + a + "@" + f : "";
        if (cfg.equals(encCfg)) return;
        if (enc != null) { pintor.codificador(null, 0, 0); enc.fechar(); enc = null; }
        encCfg = cfg;
        if (cfg.isEmpty()) return;
        try {
            enc = new Codificador(w, a, f, kbps(), new Codificador.Saida() {
                @Override public void quadro(java.nio.ByteBuffer c, java.nio.ByteBuffer d, long pts, boolean k) { Rede n = rede[0]; if (n != null) n.video(c, d, pts, k); }
                @Override public void falhou(String m) { h.post(() -> { erro = m; encCfg = "?"; codificar(); ouv.mudou(); h.postDelayed(() -> { if (m.equals(erro)) { erro = ""; ouv.mudou(); } }, 4000); }); }
            });
            pintor.codificador(enc.entrada, w, a);
        } catch (IOException | IllegalStateException e) {
            enc = null; encCfg = "";
            if (r > 720) { aj.por("res", r == 2160 ? 1080 : 720); erro = "O celular não consegue codificar nessa resolução. Reduzi automaticamente."; h.post(this::reabrir); }
            else erro = "Este celular não conseguiu codificar o vídeo.";
        }
    }
    private int kbps() { return Math.max(400, (int) (aj.inteiro("kbps") * fator)); }

    // ---------------------------------------------------------------- ajustes na câmera
    private Rect corte() { // para Android 8 a 10, sem CONTROL_ZOOM_RATIO
        Rect a = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE); double z = Math.max(1, aj.num("zoom"));
        int w = (int) (a.width() / z), hh = (int) (a.height() / z), x = (a.width() - w) / 2, y = (a.height() - hh) / 2;
        return new Rect(x, y, x + w, y + hh);
    }
    private boolean zoomNovo() { return Build.VERSION.SDK_INT >= 30 && cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) != null; }

    private void repetir() {
        imagem();
        if (ses == null || req == null) return;
        Range<Float> z = faixaZoom(cc);
        aj.por("zoom", Ajustes.faixa(aj.num("zoom"), z.getLower(), z.getUpper()));
        if (zoomNovo()) req.set(CaptureRequest.CONTROL_ZOOM_RATIO, (float) aj.num("zoom")); else req.set(CaptureRequest.SCALER_CROP_REGION, corte());
        req.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        Range<Integer> iso = cc.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE); Range<Long> obt = cc.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
        int fps = aj.inteiro("fps");
        if (aj.txt("exp").equals("manual") && caps.has("iso")) {
            long q = 1_000_000_000L / fps;
            req.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            req.set(CaptureRequest.SENSOR_SENSITIVITY, iso.clamp(aj.inteiro("iso")));
            req.set(CaptureRequest.SENSOR_EXPOSURE_TIME, obt.clamp(Math.min(aj.longo("obt"), q)));
            req.set(CaptureRequest.SENSOR_FRAME_DURATION, q);
        } else {
            req.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            Range<Integer> ev = cc.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            if (ev != null) req.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev.clamp(aj.inteiro("ev")));
            req.set(CaptureRequest.CONTROL_AE_LOCK, aj.sim("aeTrava"));
            Range<Integer> f = faixaFps(fps); if (f != null) req.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, f);
            String ci = aj.txt("cintila");
            int ab = ci.equals("60") ? CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ : ci.equals("50") ? CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ : ci.equals("off") ? CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF : CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
            if (modo(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, ab)) req.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab);
        }
        req.set(CaptureRequest.FLASH_MODE, aj.sim("luz") && caps.optBoolean("luz") ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
        String foco = aj.txt("foco");
        if (foco.equals("manual") && caps.optBoolean("focoManual")) {
            Float perto = cc.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE); double p = aj.num("focoPos");
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF); req.set(CaptureRequest.LENS_FOCUS_DISTANCE, (float) (p * p * perto));
        } else if (foco.equals("ponto") && ponto != null && modo(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CaptureRequest.CONTROL_AF_MODE_AUTO)) {
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO);
        } else if (modo(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        }
        MeteringRectangle[] reg = foco.equals("ponto") && ponto != null ? new MeteringRectangle[]{ponto} : null;
        if (regioes(CameraCharacteristics.CONTROL_MAX_REGIONS_AF)) req.set(CaptureRequest.CONTROL_AF_REGIONS, reg);
        if (regioes(CameraCharacteristics.CONTROL_MAX_REGIONS_AE)) req.set(CaptureRequest.CONTROL_AE_REGIONS, reg);
        String wb = aj.txt("wb"); int awb = CaptureRequest.CONTROL_AWB_MODE_AUTO;
        if (wb.equals("manual")) awb = CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT; else for (String[] w : WB) if (w[0].equals(wb)) awb = Integer.parseInt(w[1]);
        if (modo(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES, awb)) req.set(CaptureRequest.CONTROL_AWB_MODE, awb);
        req.set(CaptureRequest.CONTROL_AWB_LOCK, aj.sim("wbTrava") && wb.equals("auto"));
        boolean es = aj.sim("estab");
        boolean ois = modo(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION, 1), eis = modo(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES, 1);
        if (eis) req.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, es && !ois ? 1 : 0); // as duas juntas podem brigar
        if (ois) req.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, es ? 1 : 0);
        if (caps.optBoolean("ruido")) req.set(CaptureRequest.NOISE_REDUCTION_MODE, aj.sim("ruido") ? CaptureRequest.NOISE_REDUCTION_MODE_FAST : CaptureRequest.NOISE_REDUCTION_MODE_OFF);
        if (caps.optBoolean("nitidez")) req.set(CaptureRequest.EDGE_MODE, aj.inteiro("nitidez")); // 0, 1 e 2 = OFF, FAST e HIGH_QUALITY
        try { ses.setRepeatingRequest(req.build(), null, h); }
        catch (CameraAccessException | IllegalStateException e) { if (cam != null) reiniciarDepois(); }
        catch (IllegalArgumentException e) { erro = "A câmera não aceitou um dos ajustes."; }
    }
    private boolean regioes(CameraCharacteristics.Key<Integer> k) { Integer n = cc.get(k); return n != null && n > 0; }

    /** Enquadramento digital e cor, feitos no Pintor. */
    private void imagem() {
        if (cc == null) return;
        Integer so = cc.get(CameraCharacteristics.SENSOR_ORIENTATION), face = cc.get(CameraCharacteristics.LENS_FACING);
        boolean frente = face != null && face == CameraCharacteristics.LENS_FACING_FRONT; // o Android já entrega a frontal espelhada
        Size z = tamanhoCamera(aj.inteiro("res")); double asp = (double) z.getWidth() / z.getHeight();
        boolean pe = so != null && so % 180 == 90;
        pintor.enquadrar(aj.num("dz"), aj.num("px"), aj.num("py"), aj.sim("espelha") != frente, Geometria.giros(rotTela, aj.inteiro("gira")), pe ? 1 / asp : asp, aj.sim("vertical") ? 9.0 / 16 : 16.0 / 9);
        double[] g = {1, 1, 1};
        if (aj.txt("wb").equals("manual")) { double[] a = luz(5500), b = luz(aj.num("wbK")); for (int i = 0; i < 3; i++) g[i] = a[i] / b[i]; double n = g[1]; for (int i = 0; i < 3; i++) g[i] /= n; }
        double c = aj.num("calor");
        pintor.corrigir((float) (g[0] * (1 + .18 * c)), (float) g[1], (float) (g[2] * (1 - .18 * c)), (float) aj.num("brilho"), (float) aj.num("contraste"), (float) aj.num("satur"));
    }
    /** Cor aproximada (sRGB, 0..1) de uma luz com a temperatura dada. */
    private static double[] luz(double k) {
        double t = k / 100, r = t <= 66 ? 255 : 329.7 * Math.pow(t - 60, -.1332), g = t <= 66 ? 99.47 * Math.log(t) - 161.12 : 288.12 * Math.pow(t - 60, -.0755), b = t >= 66 ? 255 : t <= 19 ? 0 : 138.52 * Math.log(t - 10) - 305.04;
        return new double[]{Ajustes.faixa(r, 30, 255) / 255, Ajustes.faixa(g, 30, 255) / 255, Ajustes.faixa(b, 30, 255) / 255};
    }

    // ---------------------------------------------------------------- comandos
    void ajustar(JSONObject v, long ms) { h.post(() -> {
        if (rampa != null) { h.removeCallbacks(rampa); rampa = null; }
        JSONObject antes = aj.copia();
        aj.aplicar(v);
        if (ms > 30 && antes.optString("lente").equals(aj.txt("lente"))) { mover(antes, ms); return; }
        efetivar(antes);
    }); }

    private void efetivar(JSONObject antes) {
        aj.salvar();
        if (!dados.containsKey(aj.txt("lente"))) aj.por("lente", antes.optString("lente"));
        boolean trocou = !aj.txt("lente").equals(antes.optString("lente"));
        if (trocou || aj.inteiro("res") != antes.optInt("res") || aj.inteiro("fps") != antes.optInt("fps")) {
            if (trocou && aj.num("zoom") == antes.optDouble("zoom")) aj.por("zoom", 1.0);
            reabrir();
        } else {
            codificar();
            if (aj.inteiro("kbps") != antes.optInt("kbps") && enc != null) enc.taxa(kbps());
            repetir();
        }
        pintor.mostrarNaTela(aj.txt("tela").equals("normal"));
        ouv.mudou();
    }

    /** Leva zoom, posição e foco do ponto atual ao novo em movimento contínuo, com partida e parada suaves. */
    private void mover(JSONObject de, long ms) {
        JSONObject ate = aj.copia(); long t0 = SystemClock.uptimeMillis();
        boolean foco = ate.optString("foco").equals("manual") && de.optString("foco").equals("manual");
        rampa = new Runnable() {
            @Override public void run() {
                double t = Math.min(1, (SystemClock.uptimeMillis() - t0) / (double) ms), s = t * t * (3 - 2 * t);
                for (String k : new String[]{"zoom", "dz"}) aj.por(k, de.optDouble(k) * Math.pow(ate.optDouble(k) / de.optDouble(k), s));
                for (String k : new String[]{"px", "py", "focoPos"}) if (foco || !k.equals("focoPos")) aj.por(k, de.optDouble(k) + (ate.optDouble(k) - de.optDouble(k)) * s);
                if (t < 1) { repetir(); h.postDelayed(this, 33); }
                else { rampa = null; for (String k : new String[]{"zoom", "dz", "px", "py", "focoPos"}) aj.por(k, ate.opt(k)); efetivar(de); }
            }
        };
        h.post(rampa);
    }

    void focar(double x, double y) {
        pintor.noSensor(Ajustes.faixa(x, 0, 1), Ajustes.faixa(y, 0, 1), (u, v) -> h.post(() -> {
            if (ses == null || !modo(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CaptureRequest.CONTROL_AF_MODE_AUTO)) return;
            Rect a = zoomNovo() ? cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) : corte();
            if (zoomNovo()) a = new Rect(0, 0, a.width(), a.height());
            Size z = tamanhoCamera(aj.inteiro("res"));
            double aw = a.width(), ah = aw * z.getHeight() / z.getWidth(); // o vídeo 16:9 é um recorte central do sensor
            if (ah > a.height()) { ah = a.height(); aw = ah * z.getWidth() / z.getHeight(); }
            int lado = (int) (a.width() * .1);
            int cx = (int) (a.centerX() + (u - .5) * aw), cy = (int) (a.centerY() + (v - .5) * ah);
            int l = (int) Ajustes.faixa(cx - lado / 2.0, a.left, a.right - lado - 1), t = (int) Ajustes.faixa(cy - lado / 2.0, a.top, a.bottom - lado - 1);
            ponto = new MeteringRectangle(l, t, lado, lado, 1000);
            aj.por("foco", "ponto"); repetir();
            if (ses == null) return;
            try {
                req.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_CANCEL); ses.capture(req.build(), null, h);
                req.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START); ses.capture(req.build(), null, h);
            } catch (CameraAccessException | IllegalStateException ignored) { }
            finally { req.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE); }
            ouv.mudou();
        }));
    }
    void padrao() { h.post(() -> { JSONObject a = aj.copia(); aj.restaurar(); efetivar(a); }); }
    void chave() { h.post(() -> { if (enc != null) enc.chave(); }); }
    void taxa(double f) { h.post(() -> { fator = f; if (enc != null) enc.taxa(kbps()); ouv.mudou(); }); }
    boolean redeLenta() { return fator < .7; }
    String erro() { return erro; }
    void transmitir(boolean b) { h.post(() -> { transmitir = b; if (b) fator = 1; codificar(); }); }
    void girouTela(int r) { h.post(() -> { rotTela = r; imagem(); }); }
    void tela(Surface s, int w, int a) { pintor.tela(s, w, a); }

    void fechar() {
        java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        h.post(() -> {
            fechado = true; transmitir = false;
            if (rampa != null) h.removeCallbacks(rampa);
            aj.salvar(); fecharCamera(); codificar(); pintor.fechar(); th.quitSafely(); l.countDown();
        });
        try { l.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
