package br.icm.seiscam;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import org.json.JSONException;
import org.json.JSONObject;

/** Mantém a conexão segura com o computador e envia vídeo e som sem acumular atraso. */
final class Rede {
    interface Ouvinte {
        void situacao(String texto, boolean conectado);
        /** Há mais de um computador, ou só um desconhecido: a pessoa escolhe. Lista vazia esconde a escolha. */
        void escolher(List<Busca.Pc> l);
        void comando(JSONObject c);
        void precisaChave();
        void taxa(double fator);
    }
    private static final int OLA = 1, ESTADO = 2, VIDEO = 3, AUDIO = 4, PONG = 5, COMANDO = 10, RECEBI = 11;
    private static final long MS = 1_000_000L, SOM_VELHO_US = 250_000;

    private static final class Pacote {
        final int tipo; final byte[] dados; final long pts; final boolean chave;
        Pacote(int t, byte[] d, long p, boolean c) { tipo = t; dados = d; pts = p; chave = c; }
    }

    private final Ouvinte o;
    private final JSONObject ola;
    private final Cofre cofre;
    private final Busca busca = new Busca();
    private volatile boolean ativo = true;
    private volatile String endereco, escolhido = "", atual = ""; // endereço digitado; chave escolhida na tela; chave do computador conectado
    private volatile Socket sk;
    private final ArrayDeque<Pacote> fila = new ArrayDeque<>();
    // Tudo abaixo é protegido por fila.
    private boolean aceito, esperaChave = true;
    private final ArrayDeque<long[]> emVoo = new ArrayDeque<>(); // {pts, instante do envio} dos quadros ainda não confirmados
    private double fator = 1, atrasoMedio;
    private long minimo, pior, janela; private int pulos;
    private volatile boolean recusado, estranho, digitado; // digitado: a pessoa acabou de tocar em Conectar
    private String mostrado = "";
    private final Thread principal;

    Rede(String endereco, JSONObject ola, Cofre cofre, Ouvinte o) {
        this.endereco = endereco; this.ola = ola; this.cofre = cofre; this.o = o;
        principal = new Thread(this::laco, "rede");
        principal.start();
    }

    void parar() { ativo = false; busca.parar(); principal.interrupt(); derrubar(); }
    void trocarEndereco(String e) { endereco = e; digitado = !e.isEmpty(); recomecar(); }
    void usar(String chave) { escolhido = chave; endereco = ""; recomecar(); }
    void recomecar() { recusado = false; derrubar(); principal.interrupt(); }
    String computador() { return atual; }
    private void derrubar() { Socket s = sk; if (s != null) new Thread(() -> { try { s.close(); } catch (IOException ignored) { } }).start(); }

    private void laco() {
        long livre = System.nanoTime(); // desde quando está sem conexão
        while (ativo) {
            try {
                Busca.Pc pc = digitado ? null : conhecido(); // a chave conhecida vale mais que o endereço, que pode mudar
                // O endereço guardado pode ser velho: antes de usá-lo, dá tempo de a busca achar o computador conhecido.
                if (pc == null && !digitado && !endereco.isEmpty() && !cofre.vazio() && System.nanoTime() - livre < 1500 * MS) { Thread.sleep(50); continue; }
                if (pc == null) pc = endereco.isEmpty() ? achar() : new Busca.Pc(null, endereco, endereco, null, 0, 0);
                if (pc == null) { Thread.sleep(100); continue; }
                mostrar(new ArrayList<>());
                o.situacao("Conectando a " + pc.nome + "…", false);
                Socket s = null;
                try { s = busca.abrir(pc); conversar(s, pc); }
                catch (IOException e) { if (ativo && !recusado && !estranho) o.situacao("Sem resposta de " + pc.nome + ". Tentando de novo…", false); }
                finally { if (s != null) try { s.close(); } catch (IOException ignored) { } }
                livre = System.nanoTime();
                if (ativo) Thread.sleep(recusado ? 20_000 : estranho ? 3000 : 300);
                recusado = false; estranho = false;
            } catch (InterruptedException ignored) { /* a pessoa mudou algo ou fechou o app */ }
        }
    }
    private void mostrar(List<Busca.Pc> l) {
        StringBuilder k = new StringBuilder(); for (Busca.Pc p : l) k.append(p.chave).append(p.nome);
        if (!k.toString().equals(mostrado)) o.escolher(l);
        mostrado = k.toString();
    }

    private Busca.Pc conhecido() {
        if (escolhido.isEmpty()) for (Busca.Pc p : busca.lista()) if (cofre.conhece(p.chave)) return p;
        return null;
    }
    /** Sem nenhum computador conhecido na rede: usa o único que houver, se for o primeiro da vida deste app. */
    private Busca.Pc achar() {
        List<Busca.Pc> l = busca.lista();
        for (Busca.Pc p : l) if (p.chave.equals(escolhido)) return p;
        if (l.isEmpty()) { mostrar(l); o.situacao("Procurando o computador na rede…", false); return null; }
        if (cofre.vazio()) {
            if (System.nanoTime() - l.get(0).desde < 1200 * MS) return null; // dá tempo de aparecer um segundo
            if (l.size() == 1) return l.get(0);
        }
        mostrar(l);
        o.situacao(cofre.vazio() ? "Há mais de um computador. Escolha o seu:" : "Seu computador não está na rede. Usar outro?", false);
        return null;
    }

    private SSLSocket proteger(Socket s, Busca.Pc pc, Cofre.Conferente c) throws IOException {
        try {
            SSLContext x = SSLContext.getInstance("TLS"); x.init(null, new TrustManager[]{c}, null);
            SSLSocket t = (SSLSocket) x.getSocketFactory().createSocket(s, pc.host, Busca.PORTA, true);
            t.setUseClientMode(true);
            List<String> v = new ArrayList<>(); for (String p : t.getSupportedProtocols()) if (p.equals("TLSv1.2") || p.equals("TLSv1.3")) v.add(p);
            t.setEnabledProtocols(v.toArray(new String[0]));
            t.startHandshake();
            return t;
        } catch (GeneralSecurityException e) { throw new IOException(e); }
    }

    private void conversar(Socket cru, Busca.Pc pc) throws IOException {
        Thread escritor = null;
        try {
            sk = cru;
            cru.setTcpNoDelay(true);
            cru.setSendBufferSize(96 * 1024); // pequeno: o atraso não se esconde no sistema
            cru.setTrafficClass(0xA0);        // prioridade de vídeo no Wi-Fi (WMM)
            cru.setSoTimeout(6000);           // o servidor manda um ping por segundo
            Cofre.Conferente conf = new Cofre.Conferente(pc.chave, cofre, digitado);
            SSLSocket s;
            try { s = proteger(cru, pc, conf); }
            catch (IOException e) { if (conf.estranho) { estranho = true; o.situacao("Outro computador respondeu nesse endereço. Toque em Conectar para confiar nele", false); } throw e; }
            String chave = conf.vista;
            if (chave == null) throw new IOException("identidade não conferida");
            byte[] apresentacao = new JSONObject(ola.toString()).put("segredo", cofre.senhaPara(chave)).toString().getBytes(StandardCharsets.UTF_8);
            synchronized (fila) { fila.clear(); emVoo.clear(); aceito = false; esperaChave = true; fator = 1; pulos = 0; pior = 0; minimo = Long.MAX_VALUE; atrasoMedio = 0; janela = System.nanoTime();
                fila.add(new Pacote(OLA, apresentacao, 0, false)); }
            escritor = new Thread(() -> escrever(s), "envio");
            escritor.start();
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 8192));
            while (ativo) {
                int n = in.readInt();
                if (n < 1 || n > 1 << 16) throw new IOException("pacote inválido");
                byte[] b = new byte[n];
                in.readFully(b);
                if (b[0] == RECEBI && n == 9) { recebi(ByteBuffer.wrap(b, 1, 8).getLong()); continue; }
                if (b[0] != COMANDO) continue;
                JSONObject c = new JSONObject(new String(b, 1, n - 1, StandardCharsets.UTF_8));
                switch (c.optString("cmd")) {
                    case "ping": enfileirar(new Pacote(PONG, ("{\"T\":" + c.optLong("t") + "}").getBytes(StandardCharsets.UTF_8), 0, false)); break;
                    case "aguarde": o.situacao("Clique em Aceitar no painel do computador", false); break;
                    case "recusado": recusado = true; o.situacao("O computador removeu este celular. Aceite-o no painel para voltar", false); break;
                    case "lotado": o.situacao("O computador já está com muitos celulares na espera", false); break;
                    case "versao": o.situacao("Versões diferentes. Atualize o app e o programa do computador", false); break;
                    case "aceito":
                        cofre.memorizar(chave, pc.nome); escolhido = ""; digitado = false; atual = chave; busca.procurar(false);
                        synchronized (fila) { aceito = true; }
                        o.situacao("Conectado", true); o.comando(c); o.precisaChave(); break;
                    default: o.comando(c);
                }
            }
        } catch (JSONException e) { throw new IOException(e); }
        finally {
            sk = null; atual = ""; busca.procurar(true);
            synchronized (fila) { aceito = false; fila.clear(); emVoo.clear(); fila.notifyAll(); }
            if (escritor != null) escritor.interrupt();
        }
    }

    private void escrever(Socket s) {
        try {
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 64 * 1024));
            while (!s.isClosed()) {
                Pacote p;
                synchronized (fila) {
                    while (fila.isEmpty()) fila.wait();
                    p = fila.poll();
                }
                if (p.tipo == AUDIO && System.nanoTime() / 1000 - p.pts > SOM_VELHO_US) continue;
                boolean midia = p.tipo == VIDEO || p.tipo == AUDIO;
                out.writeInt(1 + p.dados.length + (midia ? 9 : 0));
                out.writeByte(p.tipo);
                if (midia) { out.writeLong(p.pts); out.writeByte(p.chave ? 1 : 0); }
                out.write(p.dados);
                out.flush();
            }
        } catch (IOException e) {
            try { s.close(); } catch (IOException ignored) { }
        } catch (InterruptedException ignored) { }
    }

    private void enfileirar(Pacote p) { synchronized (fila) { fila.add(p); fila.notify(); } }
    void estado(JSONObject e) { synchronized (fila) { if (aceito) { fila.add(new Pacote(ESTADO, e.toString().getBytes(StandardCharsets.UTF_8), 0, false)); fila.notify(); } } }
    void audio(byte[] d, long pts) { synchronized (fila) { if (aceito && fila.size() < 60) { fila.add(new Pacote(AUDIO, d, pts, false)); fila.notify(); } } }

    void video(ByteBuffer cab, ByteBuffer b, long pts, boolean chave) {
        synchronized (fila) {
            if (!aceito || esperaChave && !chave) return;
            esperaChave = false;
            int n = chave && cab != null ? cab.remaining() : 0;
            byte[] d = new byte[n + b.remaining()];
            if (n > 0) cab.duplicate().get(d, 0, n);
            b.get(d, n, d.length - n);
            emVoo.add(new long[]{pts, System.nanoTime()});
            fila.add(new Pacote(VIDEO, d, pts, chave)); fila.notify();
        }
    }

    /**
     * Chamado antes de codificar cada quadro. Se a rede engasgou, o quadro é pulado aqui, inteiro: o vídeo perde
     * fluidez por um instante, mas não quadricula, não trava esperando quadro-chave e volta sem atraso.
     */
    boolean folga() {
        synchronized (fila) {
            if (!aceito || emVoo.isEmpty()) return true;
            boolean ok = System.nanoTime() - emVoo.peek()[1] < 100 * MS + base();
            if (!ok) pulos++;
            return ok;
        }
    }
    private long base() { return minimo == Long.MAX_VALUE ? 100 * MS : Math.min(minimo, 100 * MS); }

    /** O computador confirmou um quadro: mede o atraso e acerta a taxa ao que a rede aguenta. */
    private void recebi(long pts) {
        double f; long t = System.nanoTime();
        synchronized (fila) {
            long[] q = null;
            while (!emVoo.isEmpty() && emVoo.peek()[0] <= pts) q = emVoo.poll();
            if (q == null) return;
            long ida = t - q[1], total = t / 1000 - pts;
            minimo = minimo == Long.MAX_VALUE ? ida : Math.min(minimo + MS / 100, ida); pior = Math.max(pior, ida);
            if (total >= 0 && total < 60_000_000) atrasoMedio = atrasoMedio == 0 ? total : atrasoMedio * .9 + total * .1;
            if (t - janela < 400 * MS) return;
            f = fator;
            if (pulos > 0 || pior > 80 * MS + base()) f = Math.max(.35, f * .85); else if (pior < 45 * MS + base()) f = Math.min(1, f + .03);
            janela = t; pulos = 0; pior = 0;
            if (Math.abs(f - fator) < 1e-6) return;
            fator = f;
        }
        o.taxa(f);
    }
    /** Milissegundos entre a câmera captar a imagem e o computador confirmar que a recebeu. */
    int atraso() { synchronized (fila) { return (int) (atrasoMedio / 1000); } }
}
