package br.icm.seiscam;

import android.content.SharedPreferences;
import java.util.Iterator;
import org.json.JSONException;
import org.json.JSONObject;

/** Todos os ajustes de câmera, com valores padrão, limites e gravação no aparelho. */
final class Ajustes {
    private static final String PADRAO = "{\"lente\":\"\",\"zoom\":1.0,\"dz\":1.0,\"px\":0.0,\"py\":0.0,\"ev\":0,\"exp\":\"auto\",\"iso\":200,\"obt\":16666666,"
        + "\"aeTrava\":false,\"foco\":\"auto\",\"focoPos\":0.0,\"wb\":\"auto\",\"wbK\":5200,\"wbTrava\":false,\"luz\":false,\"estab\":true,\"cintila\":\"60\","
        + "\"ruido\":true,\"nitidez\":1,\"res\":1080,\"fps\":30,\"kbps\":12000,\"gira\":0,\"espelha\":false,\"vertical\":false,\"brilho\":0.0,\"contraste\":1.0,"
        + "\"satur\":1.0,\"calor\":0.0,\"mic\":true,\"ganho\":1.0,\"tela\":\"normal\"}";
    private final SharedPreferences pref;
    private JSONObject s;

    Ajustes(SharedPreferences p) {
        pref = p;
        s = padrao();
        try { aplicar(new JSONObject(p.getString("ajustes", "{}"))); } catch (JSONException ignored) { }
        por("luz", false);
        por("tela", "normal");
    }

    private static JSONObject padrao() {
        try { return new JSONObject(PADRAO); } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    synchronized void restaurar() { String l = txt("lente"); s = padrao(); por("lente", l); }

    /** Aceita só chaves conhecidas, com o mesmo tipo e dentro dos limites. */
    synchronized void aplicar(JSONObject v) {
        for (Iterator<String> it = v.keys(); it.hasNext(); ) {
            String k = it.next();
            Object atual = s.opt(k), novo = v.opt(k);
            if (atual == null || novo == null) continue;
            if (atual instanceof Number && novo instanceof Number) {
                double d = ((Number) novo).doubleValue();
                if (!Double.isNaN(d) && !Double.isInfinite(d)) por(k, limitar(k, d));
            } else if (atual.getClass() == novo.getClass()) por(k, novo);
        }
    }

    private static Object limitar(String k, double d) {
        switch (k) {
            case "zoom": return faixa(d, .1, 200);
            case "dz": return faixa(d, 1, 6);
            case "px": case "py": case "calor": return faixa(d, -1, 1);
            case "focoPos": return faixa(d, 0, 1);
            case "brilho": return faixa(d, -.5, .5);
            case "contraste": return faixa(d, .5, 1.5);
            case "satur": return faixa(d, 0, 2);
            case "ganho": return faixa(d, 0, 4);
            case "wbK": return faixa(d, 2000, 10000);
            case "kbps": return (int) faixa(d, 500, 60000);
            case "res": return d >= 2000 ? 2160 : d >= 1000 ? 1080 : 720;
            case "fps": return (int) faixa(d, 15, 60);
            case "gira": return ((int) Math.round(d / 90) % 4 + 4) % 4 * 90;
            case "obt": return (long) faixa(d, 1000, 1e9);
            case "nitidez": return (int) faixa(d, 0, 2);
            default: return (int) d;
        }
    }
    static double faixa(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    synchronized void por(String k, Object v) { try { s.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); } }
    synchronized double num(String k) { return s.optDouble(k); }
    synchronized int inteiro(String k) { return s.optInt(k); }
    synchronized long longo(String k) { return s.optLong(k); }
    synchronized boolean sim(String k) { return s.optBoolean(k); }
    synchronized String txt(String k) { return s.optString(k); }
    synchronized JSONObject copia() { try { return new JSONObject(s.toString()); } catch (JSONException e) { throw new IllegalStateException(e); } }
    void salvar() { pref.edit().putString("ajustes", copia().toString()).apply(); }
}
