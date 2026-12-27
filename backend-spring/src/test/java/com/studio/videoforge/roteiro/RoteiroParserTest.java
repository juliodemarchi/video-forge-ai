package com.studio.videoforge.roteiro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RoteiroParserTest {

    private static final String COR = "\"visual\":{\"tipo\":\"COR\",\"valor\":\"#000000\"}";

    private static Roteiro parse(String json) {
        return RoteiroParser.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String comCena(String cena) {
        return "{\"versao\":1,\"titulo\":\"T\",\"cenas\":[" + cena + "]}";
    }

    private static String erro(String json) {
        return assertThrows(IllegalArgumentException.class, () -> parse(json)).getMessage();
    }

    @Test
    void readsScenesAndNormalizesText() {
        Roteiro roteiro = parse("""
                {"versao": 1, "titulo": " Como  fazer enxerto ", "cenas": [
                  {"narracao": "Linha um.\\nLinha dois.", "overlay": " ",
                   "visual": {"tipo": "IMAGEM", "assetId": "muda-01"}},
                  {"overlay": "Fim", "duracaoMs": 2000, "visual": {"tipo": "COR", "valor": "#1E3A2F"}}]}
                """);

        assertEquals(new Roteiro(1, "Como fazer enxerto", List.of(
                new Cena("Linha um. Linha dois.", null, null, new Visual.Imagem("muda-01")),
                new Cena(null, "Fim", 2000, new Visual.Cor("#1E3A2F")))), roteiro);
    }

    @ParameterizedTest
    @ValueSource(strings = {"../segredo", "/etc/passwd", "http://x/y.png", "a.png", "-i", "Muda", ""})
    void assetIdIsNeverAPathUrlOrOption(String assetId) {
        String mensagem = erro(comCena(
                "{\"narracao\":\"Oi\",\"visual\":{\"tipo\":\"IMAGEM\",\"assetId\":\"" + assetId + "\"}}"));
        assertTrue(mensagem.startsWith("cenas[0].visual: 'assetId'"), mensagem);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"narracao\":\"Oi\",\"duracaoMs\":2000", "\"overlay\":\"Oi\"",
            "\"duracaoMs\":499", "\"duracaoMs\":10001", "\"duracaoMs\":2000.5",
            "\"narracao\":\"a\\u0000b\"", "\"narracao\":\"a\\ud800b\"", "\"narracao\":\"Oi\",\"voz\":\"x\""})
    void rejectsInvalidScenes(String campos) {
        String mensagem = erro(comCena("{" + campos + "," + COR + "}"));
        assertTrue(mensagem.startsWith("cenas[0]"), mensagem);
        assertFalse(mensagem.contains("com.studio"), mensagem);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{", "{}", "{\"versao\":2,\"titulo\":\"T\",\"cenas\":[]}",
            "{\"versao\":1,\"titulo\":\"T\",\"cenas\":[]}", "{\"versao\":1,\"titulo\":\"T\",\"cenas\":[null]}"})
    void rejectsInvalidDocuments(String json) {
        assertFalse(erro(json).contains("com.studio"));
    }

    @Test
    void rejectsMissingVisualAndUnknownType() {
        erro(comCena("{\"narracao\":\"Oi\"}"));
        erro(comCena("{\"narracao\":\"Oi\",\"visual\":{\"tipo\":\"ARQUIVO\",\"caminho\":\"/etc/passwd\"}}"));
    }

    @ParameterizedTest
    @CsvSource({"10,90,true", "11,10,false", "10,91,false", "1,300,true", "1,301,false"})
    void limitsScenesAndEstimatedDuration(int cenas, int caracteres, boolean valido) {
        String cena = "{\"narracao\":\"" + "a".repeat(caracteres) + "\"," + COR + "}";
        String json = comCena(String.join(",", java.util.Collections.nCopies(cenas, cena)));
        if (valido) {
            assertEquals(cenas, parse(json).cenas().size());
        } else {
            erro(json);
        }
    }
}
