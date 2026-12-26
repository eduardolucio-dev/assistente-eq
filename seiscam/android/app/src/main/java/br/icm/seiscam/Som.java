package br.icm.seiscam;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/** Microfone: PCM 16 bits, mono, 48 kHz, em blocos de 20 ms. */
final class Som {
    interface Saida { void bloco(byte[] d, long ptsUs); }
    volatile float ganho = 1;
    private volatile boolean ativo = true;

    Som(Saida saida) { new Thread(() -> gravar(saida), "som").start(); }
    void parar() { ativo = false; }

    @SuppressLint("MissingPermission")
    private void gravar(Saida saida) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        int min = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.CAMCORDER, 48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 7680));
        } catch (IllegalArgumentException | SecurityException e) { return; }
        try {
            if (r.getState() != AudioRecord.STATE_INITIALIZED) return;
            r.startRecording();
            short[] s = new short[960];
            while (ativo) {
                int n = r.read(s, 0, s.length);
                if (n <= 0) break;
                long pts = System.nanoTime() / 1000 - n * 1_000_000L / 48000;
                byte[] b = new byte[n * 2];
                float g = ganho;
                for (int i = 0; i < n; i++) {
                    int v = Math.max(-32768, Math.min(32767, Math.round(s[i] * g)));
                    b[2 * i] = (byte) v; b[2 * i + 1] = (byte) (v >> 8);
                }
                saida.bloco(b, pts);
            }
            r.stop();
        } catch (IllegalStateException ignored) { /* microfone em uso por outro app */ } finally { r.release(); }
    }
}
