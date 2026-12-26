package br.icm.seiscam;

/** Converte um ponto da imagem final (0..1, y para baixo) num ponto da imagem da câmera em pé (aparelho na posição natural). */
final class Geometria {
    double dz = 1, px, py;     // zoom digital e posição (-1..1)
    boolean espelha;
    int giros;                 // quartos de volta: rotação da tela + ajuste da pessoa
    double aspFonte = 9.0 / 16, aspSaida = 16.0 / 9; // largura/altura

    static int giros(int rotacaoTela, int giraGraus) { return (rotacaoTela + 3 * (giraGraus / 90)) % 4; }

    void mapear(double x, double y, double[] r) {
        double f = .5 - .5 / dz;
        x = .5 + (x - .5) / dz + px * f;
        y = .5 + (y - .5) / dz + py * f;
        if (espelha) x = 1 - x;
        double a = giros % 2 == 1 ? 1 / aspFonte : aspFonte;
        if (a > aspSaida) x = .5 + (x - .5) * aspSaida / a; else y = .5 + (y - .5) * a / aspSaida;
        for (int i = 0; i < giros; i++) { double t = x; x = 1 - y; y = t; }
        r[0] = x; r[1] = y;
    }
}
