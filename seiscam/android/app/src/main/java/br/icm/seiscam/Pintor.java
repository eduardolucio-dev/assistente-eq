package br.icm.seiscam;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;

/** Desenha cada quadro da câmera no codificador e na tela, já com enquadramento e cor aplicados. */
final class Pintor {
    private static final String VS = "attribute vec2 p;attribute vec2 t;varying vec2 v;void main(){gl_Position=vec4(p,0.,1.);v=t;}";
    private static final String FS = "#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying highp vec2 v;uniform samplerExternalOES s;uniform vec3 g;uniform vec3 a;"
        + "void main(){vec3 c=texture2D(s,v).rgb*g;c=(c-.5)*a.y+.5+a.x;float l=dot(c,vec3(.2126,.7152,.0722));gl_FragColor=vec4(clamp(mix(vec3(l),c,a.z),0.,1.),1.);}";

    private final HandlerThread th = new HandlerThread("pintor", android.os.Process.THREAD_PRIORITY_DISPLAY);
    final Handler h;
    private EGLDisplay dpy; private EGLContext ctx; private EGLConfig cfg;
    private EGLSurface nulo, enc = EGL14.EGL_NO_SURFACE, tela = EGL14.EGL_NO_SURFACE;
    private int prog, tex, encW, encH, telaW, telaH;
    private volatile SurfaceTexture st;
    private long ultimoPts;
    private final float[] m = new float[16];
    private final FloatBuffer pos = buf(8), uv = buf(8);
    // Ajustes, lidos e escritos só na thread do pintor.
    final Geometria geo = new Geometria();
    private final float[] ganho = {1, 1, 1}, cor = {0, 1, 1};
    private long desvioNs;
    private boolean mostrar = true;
    interface Porteiro { boolean passa(); }
    volatile Porteiro porteiro = () -> true; // decide, antes de codificar, se a rede aguenta mais um quadro

    private static FloatBuffer buf(int n) { return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer(); }

    Pintor() {
        th.start(); h = new Handler(th.getLooper());
        CountDownLatch l = new CountDownLatch(1);
        h.post(() -> { try { iniciar(); } finally { l.countDown(); } });
        try { l.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void iniciar() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2]; EGL14.eglInitialize(dpy, v, 0, v, 1);
        int[] at = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE};
        EGLConfig[] c = new EGLConfig[1]; int[] n = new int[1];
        if (!EGL14.eglChooseConfig(dpy, at, 0, c, 0, 1, n, 0) || n[0] == 0) { at[10] = EGL14.EGL_NONE; EGL14.eglChooseConfig(dpy, at, 0, c, 0, 1, n, 0); }
        cfg = c[0];
        ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        nulo = EGL14.eglCreatePbufferSurface(dpy, cfg, new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        EGL14.eglMakeCurrent(dpy, nulo, nulo, ctx);
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, VS)); GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, FS));
        GLES20.glLinkProgram(prog);
        int[] t = new int[1]; GLES20.glGenTextures(1, t, 0); tex = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
        for (int k : new int[]{GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER}) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, GLES20.GL_LINEAR);
        for (int k : new int[]{GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T}) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, GLES20.GL_CLAMP_TO_EDGE);
        pos.put(new float[]{-1, 1, 1, 1, -1, -1, 1, -1}).position(0);
        Matrix.setIdentityM(m, 0);
        st = new SurfaceTexture(tex);
        st.setOnFrameAvailableListener(x -> quadro(), h);
    }
    private static int shader(int tipo, String src) { int s = GLES20.glCreateShader(tipo); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s); return s; }

    SurfaceTexture textura() { return st; }

    private EGLSurface criar(Surface s) {
        try { return EGL14.eglCreateWindowSurface(dpy, cfg, s, new int[]{EGL14.EGL_NONE}, 0); } catch (IllegalArgumentException e) { return EGL14.EGL_NO_SURFACE; }
    }
    private EGLSurface trocar(EGLSurface velha, Surface nova) {
        EGL14.eglMakeCurrent(dpy, nulo, nulo, ctx);
        if (velha != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, velha);
        return nova == null ? EGL14.EGL_NO_SURFACE : criar(nova);
    }
    /** Espera a troca terminar, para a superfície antiga poder ser destruída com segurança. */
    private void esperar(Runnable r) {
        CountDownLatch l = new CountDownLatch(1);
        if (!h.post(() -> { try { r.run(); } finally { l.countDown(); } })) return;
        try { l.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    void codificador(Surface s, int w, int hh) { esperar(() -> { enc = trocar(enc, s); encW = w; encH = hh; }); }
    void tela(Surface s, int w, int hh) { esperar(() -> { tela = trocar(tela, s); telaW = w; telaH = hh;
        // Sem esperar o vsync: o visor do celular nunca segura os quadros enviados ao computador.
        if (tela != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(dpy, tela, tela, ctx)) EGL14.eglSwapInterval(dpy, 0); }); }

    void enquadrar(double dz, double px, double py, boolean espelha, int giros, double aspFonte, double aspSaida) {
        h.post(() -> { geo.dz = dz; geo.px = px; geo.py = py; geo.espelha = espelha; geo.giros = giros; geo.aspFonte = aspFonte; geo.aspSaida = aspSaida; });
    }
    void corrigir(float r, float g, float b, float brilho, float contraste, float satur) {
        h.post(() -> { ganho[0] = r; ganho[1] = g; ganho[2] = b; cor[0] = brilho; cor[1] = contraste; cor[2] = satur; });
    }
    void relogio(long ns) { h.post(() -> desvioNs = ns); }
    void mostrarNaTela(boolean b) { h.post(() -> mostrar = b); }

    interface Ponto { void em(double u, double v); }
    /** Ponto da imagem final -> posição no quadro do sensor (0..1, y para baixo). */
    void noSensor(double x, double y, Ponto p) {
        h.post(() -> {
            double[] r = new double[2]; geo.mapear(x, y, r);
            float[] o = new float[4]; Matrix.multiplyMV(o, 0, m, 0, new float[]{(float) r[0], (float) (1 - r[1]), 0, 1}, 0);
            p.em(o[0], o[1]);
        });
    }

    private void quadro() {
        if (st == null) return;
        EGL14.eglMakeCurrent(dpy, nulo, nulo, ctx);
        try { st.updateTexImage(); } catch (RuntimeException e) { return; }
        st.getTransformMatrix(m);
        double[] r = new double[2]; float[] o = new float[4], e = new float[]{0, 0, 0, 1};
        for (int i = 0; i < 4; i++) {
            geo.mapear(i % 2, i / 2, r);
            e[0] = (float) r[0]; e[1] = (float) (1 - r[1]);
            Matrix.multiplyMV(o, 0, m, 0, e, 0);
            uv.put(2 * i, o[0]); uv.put(2 * i + 1, o[1]);
        }
        if (enc != EGL14.EGL_NO_SURFACE && porteiro.passa() && EGL14.eglMakeCurrent(dpy, enc, enc, ctx)) {
            pintar(0, 0, encW, encH);
            long pts = Math.max(ultimoPts + 1000, st.getTimestamp() - desvioNs); ultimoPts = pts;
            EGLExt.eglPresentationTimeANDROID(dpy, enc, pts);
            EGL14.eglSwapBuffers(dpy, enc);
        }
        if (mostrar && tela != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(dpy, tela, tela, ctx)) {
            GLES20.glClearColor(0, 0, 0, 1); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            int w = telaW, hh = (int) (telaW / geo.aspSaida);
            if (hh > telaH) { hh = telaH; w = (int) (telaH * geo.aspSaida); }
            pintar((telaW - w) / 2, (telaH - hh) / 2, w, hh);
            EGL14.eglSwapBuffers(dpy, tela);
        }
    }
    private void pintar(int x, int y, int w, int hh) {
        GLES20.glViewport(x, y, w, hh); GLES20.glUseProgram(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "s"), 0);
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(prog, "g"), 1, ganho, 0);
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(prog, "a"), 1, cor, 0);
        int p = GLES20.glGetAttribLocation(prog, "p"), t = GLES20.glGetAttribLocation(prog, "t");
        GLES20.glEnableVertexAttribArray(p); GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, pos);
        GLES20.glEnableVertexAttribArray(t); GLES20.glVertexAttribPointer(t, 2, GLES20.GL_FLOAT, false, 0, uv);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    void fechar() {
        esperar(() -> {
            enc = trocar(enc, null); tela = trocar(tela, null);
            st.release(); st = null;
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(dpy, nulo); EGL14.eglDestroyContext(dpy, ctx); EGL14.eglReleaseThread(); EGL14.eglTerminate(dpy);
        });
        th.quitSafely();
    }
}
