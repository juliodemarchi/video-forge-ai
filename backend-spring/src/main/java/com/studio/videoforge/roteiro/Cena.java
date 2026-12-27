package com.studio.videoforge.roteiro;

/** Trecho do video. Com narracao, o audio define a duracao; sem narracao, {@code duracaoMs} e obrigatorio. */
public record Cena(String narracao, String overlay, Integer duracaoMs, Visual visual) {

    static final int MAX_NARRACAO = 300;
    static final int MAX_OVERLAY = 80;

    // Ritmo aproximado de fala, usado so para barrar cedo roteiros longos demais.
    private static final int CARACTERES_POR_SEGUNDO = 15;
    private static final int MIN_NARRADA_MS = 1000;

    public Cena {
        narracao = Texto.opcional("narracao", narracao, MAX_NARRACAO);
        overlay = Texto.opcional("overlay", overlay, MAX_OVERLAY);
        if (visual == null) {
            throw new IllegalArgumentException("'visual' e obrigatorio.");
        }
        if (narracao != null && duracaoMs != null) {
            throw new IllegalArgumentException("Use 'duracaoMs' apenas em cena sem narracao.");
        }
        if (narracao == null && (duracaoMs == null || duracaoMs < 500 || duracaoMs > 10_000)) {
            throw new IllegalArgumentException("Cena sem narracao precisa de 'duracaoMs' entre 500 e 10000.");
        }
    }

    /** Exata em cena sem narracao; aproximada nas demais. */
    public int duracaoEstimadaMs() {
        if (narracao == null) {
            return duracaoMs;
        }
        return Math.max(MIN_NARRADA_MS, narracao.length() * 1000 / CARACTERES_POR_SEGUNDO);
    }
}
