package com.studio.videoforge.roteiro;

/** Normaliza e valida os textos escritos pelo usuario. */
final class Texto {

    private Texto() {
    }

    /** Junta espacos e quebras de linha; texto em branco vira {@code null}. */
    static String opcional(String campo, String valor, int maximo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String texto = valor.strip().replaceAll("\\s+", " ");
        if (texto.length() > maximo) {
            throw new IllegalArgumentException("'" + campo + "' deve ter no maximo " + maximo + " caracteres.");
        }
        // Byte nulo e surrogate sem par tambem sao recusados pelo jsonb do Postgres.
        boolean invalido = texto.codePoints().map(Character::getType)
                .anyMatch(tipo -> tipo == Character.CONTROL || tipo == Character.SURROGATE);
        if (invalido) {
            throw new IllegalArgumentException("'" + campo + "' contem caracteres invalidos.");
        }
        return texto;
    }
}
