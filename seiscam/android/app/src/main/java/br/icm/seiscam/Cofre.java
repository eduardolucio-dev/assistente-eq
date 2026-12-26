package br.icm.seiscam;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Iterator;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.X509TrustManager;
import org.json.JSONException;
import org.json.JSONObject;

/** Identidade do celular e lista dos computadores em que ele confia. */
final class Cofre {
    private static final String APELIDO = "seiscam";
    private static final int MAX = 8;
    private final SharedPreferences pref;
    private JSONObject pcs; // impressão da chave do computador -> nome

    Cofre(SharedPreferences p) {
        pref = p;
        try { pcs = new JSONObject(p.getString("computadores", "{}")); } catch (JSONException e) { pcs = new JSONObject(); }
    }

    synchronized boolean vazio() { return pcs.length() == 0; }
    synchronized boolean conhece(String chave) { return pcs.has(chave); }
    synchronized void memorizar(String chave, String nome) {
        if (nome.equals(pcs.optString(chave, null))) return;
        try { pcs.put(chave, nome); } catch (JSONException e) { throw new IllegalStateException(e); }
        for (Iterator<String> i = pcs.keys(); pcs.length() > MAX && i.hasNext(); ) if (!i.next().equals(chave)) i.remove();
        pref.edit().putString("computadores", pcs.toString()).apply();
    }
    synchronized void esquecer() { pcs = new JSONObject(); pref.edit().remove("computadores").apply(); }

    /** Senha deste celular para um computador. É diferente em cada um: um computador falso não aprende a senha do verdadeiro. */
    String senhaPara(String chave) {
        try {
            byte[] r = assinar(noAparelho(), chave);
            return Base64.encodeToString(r, Base64.NO_WRAP | Base64.URL_SAFE);
        } catch (GeneralSecurityException | java.io.IOException | RuntimeException e) { // aparelho sem cofre utilizável
            try { return Base64.encodeToString(assinar(reserva(), chave), Base64.NO_WRAP | Base64.URL_SAFE); }
            catch (GeneralSecurityException x) { throw new IllegalStateException(x); }
        }
    }
    private static byte[] assinar(SecretKey k, String s) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256"); m.init(k); return m.doFinal(s.getBytes(StandardCharsets.US_ASCII));
    }
    /** A chave nasce e fica no cofre do Android; nem o próprio app consegue lê-la. */
    private static SecretKey noAparelho() throws GeneralSecurityException, java.io.IOException {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        SecretKey k = (SecretKey) ks.getKey(APELIDO, null);
        if (k != null) return k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(APELIDO, KeyProperties.PURPOSE_SIGN).build());
        return g.generateKey();
    }
    private SecretKey reserva() {
        String s = pref.getString("reserva", "");
        if (s.isEmpty()) { byte[] b = new byte[32]; new SecureRandom().nextBytes(b); s = Base64.encodeToString(b, Base64.NO_WRAP); pref.edit().putString("reserva", s).apply(); }
        return new SecretKeySpec(Base64.decode(s, Base64.NO_WRAP), "HmacSHA256");
    }

    static String impressao(X509Certificate c) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(c.getPublicKey().getEncoded())) s.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
            return s.toString();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    /** O mesmo código de 16 letras que o painel do computador mostra em Segurança. */
    static String codigo(String chave) {
        StringBuilder s = new StringBuilder(); int acc = 0, n = 0;
        for (int i = 0; i < 20; i++) {
            acc = acc << 4 | Character.digit(chave.charAt(i), 16); n += 4;
            if (n >= 5) { n -= 5; s.append("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".charAt(acc >> n & 31)); acc &= (1 << n) - 1; if (s.length() % 5 == 4 && s.length() < 19) s.append(' '); }
        }
        return s.toString();
    }

    /** Aceita um único computador: o dono da chave esperada. Não usa autoridades certificadoras. */
    @android.annotation.SuppressLint("CustomX509TrustManager")
    static final class Conferente implements X509TrustManager {
        private final String esperada; private final Cofre cofre; private final boolean aceitaNovo;
        volatile String vista; volatile boolean estranho;
        /** esperada nula: endereço digitado. Só um computador já conhecido serve, a menos que a pessoa tenha acabado de tocar em Conectar. */
        Conferente(String esperada, Cofre cofre, boolean aceitaNovo) { this.esperada = esperada; this.cofre = cofre; this.aceitaNovo = aceitaNovo; }
        @Override public void checkClientTrusted(X509Certificate[] c, String t) throws CertificateException { throw new CertificateException("não usado"); }
        @Override public void checkServerTrusted(X509Certificate[] c, String t) throws CertificateException {
            if (c == null || c.length == 0) throw new CertificateException("sem certificado");
            String v = impressao(c[0]);
            if (esperada != null && !MessageDigest.isEqual(v.getBytes(StandardCharsets.US_ASCII), esperada.getBytes(StandardCharsets.US_ASCII))) throw new CertificateException("a chave não é a do computador esperado");
            if (esperada == null && !aceitaNovo && !cofre.vazio() && !cofre.conhece(v)) { estranho = true; throw new CertificateException("computador desconhecido neste endereço"); }
            vista = v;
        }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}
