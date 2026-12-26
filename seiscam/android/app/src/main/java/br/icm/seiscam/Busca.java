package br.icm.seiscam;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;

/** Acha computadores com o SeisCam na rede e, se o firewall deles barrar a ligação, pede que eles liguem para cá. */
final class Busca {
    static final int PORTA = 4860;
    static final class Pc {
        final String chave, nome, host; final SocketAddress origem; final long em, desde;
        Pc(String c, String n, String h, SocketAddress o, long em, long desde) { chave = c; nome = n; host = h; origem = o; this.em = em; this.desde = desde; }
    }
    private final Map<String, Pc> achados = new LinkedHashMap<>();
    private final ArrayBlockingQueue<Socket> chegadas = new ArrayBlockingQueue<>(2);
    private volatile boolean ativo = true, procurando = true;
    private volatile String chamar; // computador que pode ligar para cá agora
    private volatile DatagramSocket udp; private volatile ServerSocket porta;

    Busca() { new Thread(this::ouvir, "busca").start(); new Thread(this::atender, "porta").start(); }

    void parar() {
        ativo = false; DatagramSocket d = udp; ServerSocket p = porta;
        new Thread(() -> { if (d != null) d.close(); try { if (p != null) p.close(); } catch (IOException ignored) { } }).start();
    }
    void procurar(boolean b) { procurando = b; }

    /** Computadores vistos nos últimos segundos. */
    List<Pc> lista() {
        long t = System.nanoTime();
        synchronized (achados) { achados.values().removeIf(p -> t - p.em > 5_000_000_000L); return new ArrayList<>(achados.values()); }
    }

    /**
     * Abre a ligação com o computador. Primeiro pede que ele ligue para cá, o que passa pelo firewall do Windows;
     * se não vier, liga para lá. Quem confere a identidade é o TLS, depois.
     */
    Socket abrir(Pc pc) throws IOException, InterruptedException {
        if (pc.chave == null) return ligar(pc.host, 3000);
        for (Socket s; (s = chegadas.poll()) != null; ) s.close();
        chamar = pc.chave;
        try {
            pedir(pc.origem, pc.chave);
            Socket s = chegadas.poll(400, TimeUnit.MILLISECONDS);
            if (s != null) return s;
            try { return ligar(pc.host, 900); } catch (IOException ignored) { }
            s = chegadas.poll(3, TimeUnit.SECONDS);
            if (s == null) throw new SocketTimeoutException("sem resposta");
            return s;
        } finally { chamar = null; }
    }
    private static Socket ligar(String host, int ms) throws IOException {
        Socket s = new Socket();
        try { s.connect(new InetSocketAddress(host, PORTA), ms); return s; } catch (IOException e) { s.close(); throw e; }
    }
    private void pedir(SocketAddress a, String chave) {
        DatagramSocket d = udp; if (d == null) return;
        byte[] b = ("SEISCAM+{\"chave\":\"" + chave + "\"}").getBytes(StandardCharsets.US_ASCII);
        try { d.send(new DatagramPacket(b, b.length, a)); } catch (IOException ignored) { /* o próximo aviso do computador tenta de novo */ }
    }

    private void atender() {
        while (ativo) {
            try (ServerSocket p = new ServerSocket()) {
                p.setReuseAddress(true); p.bind(new InetSocketAddress(PORTA), 2); porta = p;
                while (ativo) { Socket s = p.accept(); if (chamar == null || !local(s.getInetAddress()) || !chegadas.offer(s)) s.close(); }
            } catch (IOException e) { esperar(1000); }
        }
    }
    private static void esperar(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }
    static boolean local(InetAddress a) {
        byte[] b = a.getAddress();
        return a instanceof Inet4Address && (a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isLoopbackAddress() || (b[0] & 255) == 100 && (b[1] & 192) == 64);
    }

    private void ouvir() {
        while (ativo) {
            try (DatagramSocket d = new DatagramSocket(null)) {
                d.setReuseAddress(true); d.setBroadcast(true); d.setSoTimeout(400); udp = d;
                try { d.bind(new InetSocketAddress(PORTA)); } catch (IOException e) { d.bind(new InetSocketAddress(0)); }
                DatagramPacket r = new DatagramPacket(new byte[512], 512); long proxima = 0;
                while (ativo) {
                    if (procurando && System.nanoTime() - proxima >= 0) { perguntar(d); proxima = System.nanoTime() + 700_000_000L; }
                    r.setLength(512);
                    try { d.receive(r); } catch (SocketTimeoutException e) { continue; }
                    ler(r);
                }
            } catch (IOException e) { if (ativo) esperar(500); } // a rede mudou: recomeça
        }
    }
    private static void perguntar(DatagramSocket d) throws IOException {
        byte[] p = "SEISCAM?2".getBytes(StandardCharsets.US_ASCII);
        Set<InetAddress> alvos = new LinkedHashSet<>();
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback()) continue;
            for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null && local(a.getAddress())) alvos.add(a.getBroadcast());
        }
        for (InetAddress a : alvos) try { d.send(new DatagramPacket(p, p.length, a, PORTA)); } catch (IOException ignored) { }
    }
    private void ler(DatagramPacket r) {
        String m = new String(r.getData(), 0, r.getLength(), StandardCharsets.UTF_8);
        if (!m.startsWith("SEISCAM!") && !m.startsWith("SEISCAM@") || !local(r.getAddress())) return;
        try {
            JSONObject j = new JSONObject(m.substring(8));
            String c = j.optString("chave"), n = j.optString("nome").replaceAll("\\p{Cntrl}", "");
            if (!c.matches("[0-9a-f]{64}")) return;
            if (n.length() > 40) n = n.substring(0, 40);
            long t = System.nanoTime();
            synchronized (achados) {
                Pc v = achados.get(c);
                if (v == null && achados.size() >= 16) return;
                achados.put(c, new Pc(c, n.isEmpty() ? "Computador" : n, r.getAddress().getHostAddress(), r.getSocketAddress(), t, v == null ? t : v.desde));
            }
            if (c.equals(chamar)) pedir(r.getSocketAddress(), c);
        } catch (JSONException ignored) { /* mensagem estranha */ }
    }
}
