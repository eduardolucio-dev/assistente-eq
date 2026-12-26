package br.icm.seiscam;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import org.json.JSONException;
import org.json.JSONObject;

/** Encontra o computador, mantém a conexão e envia vídeo e som sem acumular atraso. */
final class Rede {
    interface Ouvinte {
        void situacao(String texto, boolean conectado);
        void comando(JSONObject c);
        void precisaChave();
        void taxa(double fator);
    }
    static final int PORTA = 4860;
    private static final int OLA = 1, ESTADO = 2, VIDEO = 3, AUDIO = 4, PONG = 5, COMANDO = 10;
    private static final long ATRASO_MAX_US = 500_000;

    private static final class Pacote {
        final int tipo; final byte[] dados; final long pts; final boolean chave;
        Pacote(int t, byte[] d, long p, boolean c) { tipo = t; dados = d; pts = p; chave = c; }
    }

    private final Ouvinte o;
    private final JSONObject ola;
    private volatile boolean ativo = true;
    private volatile String endereco;           // digitado pela pessoa; vazio = busca automática
    private volatile Socket sk;
    private final ArrayDeque<Pacote> fila = new ArrayDeque<>();
    private boolean aceito, esperaChave = true;  // protegidos por fila
    private double fator = 1;
    private long picoAtraso;
    private int perdas;
    private volatile boolean recusado;
    private final Thread principal;

    Rede(String endereco, JSONObject ola, Ouvinte o) {
        this.endereco = endereco; this.ola = ola; this.o = o;
        principal = new Thread(this::laco, "rede");
        principal.start();
    }

    void parar() { ativo = false; principal.interrupt(); derrubar(); }
    void trocarEndereco(String e) { endereco = e; recusado = false; derrubar(); principal.interrupt(); }
    private void derrubar() { Socket s = sk; if (s != null) new Thread(() -> { try { s.close(); } catch (IOException ignored) { } }).start(); }

    private void laco() {
        while (ativo) {
            try {
                String host = endereco;
                if (host.isEmpty()) { o.situacao("Procurando o computador na rede…", false); host = procurar(); }
                if (host != null && ativo) conversar(host);
                if (ativo) Thread.sleep(recusado ? 20_000 : host == null ? 300 : 1000);
                recusado = false;
            } catch (InterruptedException ignored) { /* endereço mudou ou app fechou */ }
        }
    }

    private String procurar() {
        try (DatagramSocket d = new DatagramSocket()) {
            d.setBroadcast(true);
            d.setSoTimeout(700);
            byte[] p = "SEISCAM?1".getBytes(StandardCharsets.US_ASCII);
            Set<InetAddress> alvos = new LinkedHashSet<>();
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null) alvos.add(a.getBroadcast());
            }
            alvos.add(InetAddress.getByName("255.255.255.255"));
            for (InetAddress a : alvos) try { d.send(new DatagramPacket(p, p.length, a, PORTA)); } catch (IOException ignored) { }
            DatagramPacket r = new DatagramPacket(new byte[512], 512);
            long fim = System.nanoTime() + 1_500_000_000L;
            while (System.nanoTime() < fim) {
                d.receive(r);
                if (new String(r.getData(), 0, r.getLength(), StandardCharsets.UTF_8).startsWith("SEISCAM!")) return r.getAddress().getHostAddress();
            }
        } catch (IOException ignored) { /* ninguém respondeu */ }
        return null;
    }

    private void conversar(String host) {
        o.situacao("Conectando a " + host + "…", false);
        Thread escritor = null;
        try (Socket s = new Socket()) {
            sk = s;
            s.setTcpNoDelay(true);
            s.setSendBufferSize(192 * 1024); // pequeno: o atraso aparece na fila, onde pode ser tratado
            s.connect(new InetSocketAddress(host, PORTA), 3000);
            s.setSoTimeout(6000);            // o servidor manda um ping por segundo
            synchronized (fila) { fila.clear(); aceito = false; esperaChave = true; fator = 1; picoAtraso = 0; perdas = 0;
                fila.add(new Pacote(OLA, ola.toString().getBytes(StandardCharsets.UTF_8), 0, false)); }
            escritor = new Thread(() -> escrever(s), "envio");
            escritor.start();
            DataInputStream in = new DataInputStream(s.getInputStream());
            while (ativo) {
                int n = in.readInt();
                if (n < 1 || n > 1 << 20) throw new IOException("pacote inválido");
                byte[] b = new byte[n];
                in.readFully(b);
                if (b[0] != COMANDO) continue;
                JSONObject c = new JSONObject(new String(b, 1, n - 1, StandardCharsets.UTF_8));
                switch (c.optString("cmd")) {
                    case "ping": enfileirar(new Pacote(PONG, ("{\"T\":" + c.optLong("t") + "}").getBytes(StandardCharsets.UTF_8), 0, false)); avaliar(); break;
                    case "aguarde": o.situacao("Clique em Aceitar no painel do computador", false); break;
                    case "recusado": recusado = true; o.situacao("O computador recusou este celular", false); break;
                    case "lotado": o.situacao("O computador já está com muitos celulares na espera", false); break;
                    case "versao": o.situacao("Versões diferentes. Atualize o app e o programa do computador", false); break;
                    case "aceito":
                        synchronized (fila) { aceito = true; }
                        o.situacao("Conectado", true); o.comando(c); o.precisaChave(); break;
                    default: o.comando(c);
                }
            }
        } catch (IOException | JSONException e) {
            if (ativo && !recusado) o.situacao(endereco.isEmpty() ? "Conexão perdida. Procurando de novo…" : "Sem resposta de " + host + ". Tentando de novo…", false);
        } finally {
            sk = null;
            synchronized (fila) { aceito = false; fila.clear(); fila.notifyAll(); }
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
    void audio(byte[] d, long pts) { synchronized (fila) { if (aceito && fila.size() < 200) { fila.add(new Pacote(AUDIO, d, pts, false)); fila.notify(); } } }

    void video(ByteBuffer cab, ByteBuffer b, long pts, boolean chave) {
        boolean pedir = false;
        synchronized (fila) {
            if (!aceito) return;
            long velho = pts;
            for (Pacote p : fila) if (p.tipo == VIDEO) { velho = p.pts; break; }
            picoAtraso = Math.max(picoAtraso, pts - velho);
            if (pts - velho > ATRASO_MAX_US) { // rede não deu conta: descarta e recomeça limpo
                fila.removeIf(p -> p.tipo == VIDEO || p.tipo == AUDIO);
                esperaChave = true; perdas++; pedir = !chave;
            }
            if (!esperaChave || chave) {
                esperaChave = false;
                int n = chave && cab != null ? cab.remaining() : 0;
                byte[] d = new byte[n + b.remaining()];
                if (n > 0) cab.duplicate().get(d, 0, n);
                b.get(d, n, d.length - n);
                fila.add(new Pacote(VIDEO, d, pts, chave)); fila.notify();
            }
        }
        if (pedir) o.precisaChave();
    }

    /** Uma vez por segundo: baixa a taxa se a fila cresceu e sobe devagar quando a rede folga. */
    private void avaliar() {
        double f;
        synchronized (fila) {
            f = fator;
            if (perdas > 0 || picoAtraso > 220_000) f = Math.max(.12, f * .7); else if (picoAtraso < 90_000) f = Math.min(1, f + .04);
            perdas = 0; picoAtraso = 0;
            if (Math.abs(f - fator) < 1e-6) return;
            fator = f;
        }
        o.taxa(f);
    }
}
