package com.studio.videoforge.roteiro;

import java.util.List;
import java.util.Objects;

/** Descricao completa de um video. Se o objeto existe, ele e valido. */
public record Roteiro(int versao, String titulo, List<Cena> cenas) {

    static final int VERSAO_ATUAL = 1;
    static final int MAX_CENAS = 10;
    static final int MAX_DURACAO_MS = 60_000;

    public Roteiro {
        if (versao != VERSAO_ATUAL) {
            throw new IllegalArgumentException("'versao' deve ser " + VERSAO_ATUAL + ".");
        }
        titulo = Texto.opcional("titulo", titulo, 100);
        if (titulo == null) {
            throw new IllegalArgumentException("'titulo' e obrigatorio.");
        }
        if (cenas == null || cenas.isEmpty() || cenas.size() > MAX_CENAS
                || cenas.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("'cenas' deve ter de 1 a " + MAX_CENAS + " cenas.");
        }
        cenas = List.copyOf(cenas);
        // Estimativa: a duracao real so e conhecida depois de gerar o audio.
        if (cenas.stream().mapToInt(Cena::duracaoEstimadaMs).sum() > MAX_DURACAO_MS) {
            throw new IllegalArgumentException("O roteiro passa da duracao maxima estimada de 60 segundos.");
        }
    }
}
