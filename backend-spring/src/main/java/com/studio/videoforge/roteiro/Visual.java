package com.studio.videoforge.roteiro;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** Fundo de uma cena. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "tipo")
@JsonSubTypes({
        @JsonSubTypes.Type(value = Visual.Imagem.class, name = "IMAGEM"),
        @JsonSubTypes.Type(value = Visual.Cor.class, name = "COR")
})
public sealed interface Visual {

    /** Imagem do catalogo local. O id nunca e um caminho nem uma URL. */
    record Imagem(String assetId) implements Visual {
        public Imagem {
            if (assetId == null || !assetId.matches("[a-z0-9][a-z0-9-]{0,63}")) {
                throw new IllegalArgumentException(
                        "'assetId' deve ter ate 64 letras minusculas, numeros ou hifens.");
            }
        }
    }

    record Cor(String valor) implements Visual {
        public Cor {
            if (valor == null || !valor.matches("#[0-9A-Fa-f]{6}")) {
                throw new IllegalArgumentException("'valor' deve ser uma cor no formato #RRGGBB.");
            }
        }
    }
}
