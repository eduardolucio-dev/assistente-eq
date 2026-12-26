package br.icm.seiscam;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Codificador H.264 por hardware, ajustado para baixa latência. */
final class Codificador {
    interface Saida { void quadro(ByteBuffer cabecalho, ByteBuffer dados, long ptsUs, boolean chave); void falhou(String m); }
    private final HandlerThread th = new HandlerThread("codificador");
    private MediaCodec c;
    private ByteBuffer cab;
    Surface entrada;

    static MediaCodecInfo.VideoCapabilities capacidades() {
        try {
            MediaCodec m = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            try { return m.getCodecInfo().getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getVideoCapabilities(); } finally { m.release(); }
        } catch (IOException | RuntimeException e) { return null; }
    }

    Codificador(int w, int h, int fps, int kbps, Saida saida) throws IOException {
        th.start();
        IllegalStateException erro = null;
        // Tenta do melhor para o mais compatível: nem todo aparelho aceita todas as opções.
        for (int nivel = 0; nivel < 3 && entrada == null; nivel++) {
            c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000);
            f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3);
            if (nivel < 2) {
                f.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
                f.setInteger(MediaFormat.KEY_PRIORITY, 0);
                if (Build.VERSION.SDK_INT >= 29) f.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
                f.setInteger(MediaFormat.KEY_LATENCY, 1);
            }
            if (nivel == 0) {
                f.setInteger(MediaFormat.KEY_OPERATING_RATE, fps * 2); // codifica cada quadro mais depressa
                if (Build.VERSION.SDK_INT >= 31 && c.getCodecInfo().getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_QpBounds))
                    f.setInteger(MediaFormat.KEY_VIDEO_QP_MAX, 40); // limita os "quadradinhos" em cenas agitadas
                f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh);
                f.setInteger(MediaFormat.KEY_LEVEL, w * h > 1920 * 1088 ? MediaCodecInfo.CodecProfileLevel.AVCLevel52 : MediaCodecInfo.CodecProfileLevel.AVCLevel42);
                f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
                f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
                f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            }
            c.setCallback(new MediaCodec.Callback() {
                @Override public void onInputBufferAvailable(MediaCodec m, int i) { }
                @Override public void onOutputBufferAvailable(MediaCodec m, int i, MediaCodec.BufferInfo b) {
                    try {
                        ByteBuffer d = m.getOutputBuffer(i);
                        if (d != null && b.size > 0) {
                            d.position(b.offset); d.limit(b.offset + b.size);
                            if ((b.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) { ByteBuffer n = ByteBuffer.allocate(b.size); n.put(d); n.flip(); cab = n; }
                            else { boolean k = (b.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0; saida.quadro(k && !temSPS(d) ? cab : null, d, b.presentationTimeUs, k); }
                        }
                        m.releaseOutputBuffer(i, false);
                    } catch (IllegalStateException ignored) { /* fechando */ }
                }
                @Override public void onError(MediaCodec m, MediaCodec.CodecException e) { saida.falhou("O codificador de vídeo do celular falhou. Reiniciando…"); }
                @Override public void onOutputFormatChanged(MediaCodec m, MediaFormat f) { }
            }, new Handler(th.getLooper()));
            try {
                c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                entrada = c.createInputSurface();
                c.start();
            } catch (IllegalStateException | IllegalArgumentException e) {
                if (entrada != null) { entrada.release(); entrada = null; }
                erro = new IllegalStateException(e); c.release(); c = null;
            }
        }
        if (entrada == null) { th.quitSafely(); throw erro; }
    }

    private static boolean temSPS(ByteBuffer d) {
        int p = d.position(), n = Math.min(d.limit(), p + 64);
        for (int i = p; i + 3 < n; i++) if (d.get(i) == 0 && d.get(i + 1) == 0 && d.get(i + 2) == 1 && (d.get(i + 3) & 31) == 7) return true;
        return false;
    }
    private void parametro(String k, int v) { Bundle b = new Bundle(); b.putInt(k, v); try { c.setParameters(b); } catch (IllegalStateException ignored) { } }
    void chave() { parametro(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0); }
    void taxa(int kbps) { parametro(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, kbps * 1000); }
    /** Chame depois de tirar a superfície do Pintor. */
    void fechar() { try { c.stop(); } catch (IllegalStateException ignored) { } c.release(); entrada.release(); th.quitSafely(); }
}
