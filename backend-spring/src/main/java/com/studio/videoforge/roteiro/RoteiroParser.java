package com.studio.videoforge.roteiro;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;

/** Le o JSON enviado pelo cliente. Recusa campos desconhecidos em vez de ignora-los. */
public final class RoteiroParser {

    private static final ObjectReader READER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build()
            .readerFor(Roteiro.class);

    private RoteiroParser() {
    }

    public static Roteiro parse(byte[] json) {
        Roteiro roteiro;
        try {
            roteiro = READER.readValue(json);
        } catch (JsonMappingException e) {
            // A mensagem do Jackson cita classes internas; o cliente recebe so o campo e a regra.
            String regra = e.getCause() instanceof IllegalArgumentException regraViolada
                    ? regraViolada.getMessage() : "Campo invalido ou desconhecido.";
            String campo = caminho(e);
            throw new IllegalArgumentException(campo.isEmpty() ? regra : campo + ": " + regra, e);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON invalido.", e);
        } catch (IOException e) {
            throw new IllegalArgumentException("Nao foi possivel ler o JSON.", e);
        }
        if (roteiro == null) {
            throw new IllegalArgumentException("O roteiro e obrigatorio.");
        }
        return roteiro;
    }

    private static String caminho(JsonMappingException e) {
        StringBuilder caminho = new StringBuilder();
        for (JsonMappingException.Reference parte : e.getPath()) {
            if (parte.getFieldName() == null) {
                caminho.append('[').append(parte.getIndex()).append(']');
            } else {
                caminho.append(caminho.isEmpty() ? "" : ".").append(parte.getFieldName());
            }
        }
        return caminho.toString();
    }
}
