package com.studio.videoforge.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.videoforge.roteiro.Cena;
import com.studio.videoforge.roteiro.Roteiro;
import com.studio.videoforge.roteiro.Visual;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PythonVideoRendererTest {

    @TempDir
    Path root;

    private Path assetsDir;
    private AssetCatalog assets;
    private PythonVideoRenderer renderer;

    @BeforeEach
    void setUp() throws IOException {
        assetsDir = Files.createDirectories(root.resolve("data/assets"));
        assets = new AssetCatalog(assetsDir);
        renderer = new PythonVideoRenderer(root, assets);
    }

    private void script(String body) throws IOException {
        Path script = root.resolve("ml-engine-python/render_job.py");
        Files.createDirectories(script.getParent());
        Files.writeString(script, "import shutil, sys\n" + body + "\n");
    }

    private static Roteiro roteiro(Visual visual) {
        return new Roteiro(1, "T", List.of(
                new Cena("a".repeat(30), "--overlay \"x\"", null, visual),
                new Cena("Oi.", null, null, visual),
                new Cena(null, null, 1500, new Visual.Cor("#1E3A2F"))));
    }

    @Test
    void sendsResolvedScenesInAFile() throws Exception {
        Path imagem = Files.writeString(assetsDir.resolve("muda-01.png"), "png");
        // O script falso devolve o plano recebido no lugar do video.
        script("shutil.copy(sys.argv[sys.argv.index('--plan') + 1], sys.argv[sys.argv.index('--output') + 1])");
        Path output = root.resolve("out.mp4");

        renderer.render(roteiro(new Visual.Imagem("muda-01")), output);

        JsonNode cenas = new ObjectMapper().readTree(output.toFile()).get("cenas");
        assertEquals(imagem.toString(), cenas.get(0).get("imagem").asText());
        assertEquals("--overlay \"x\"", cenas.get(0).get("overlay").asText());
        assertEquals(2000, cenas.get(0).get("duracaoMs").asInt());
        assertEquals(1000, cenas.get(1).get("duracaoMs").asInt());
        assertEquals("#1E3A2F", cenas.get(2).get("cor").asText());
        assertTrue(cenas.get(2).path("imagem").isMissingNode());
    }

    @ParameterizedTest
    @CsvSource({
            "sys.exit(3), IMAGEM_INVALIDA, false",
            "sys.exit(1), FALHA_NO_GERADOR, false",
            "sys.exit(137), MEMORIA_INSUFICIENTE, true",
            "raise MemoryError, MEMORIA_INSUFICIENTE, true",
            "pass, SAIDA_AUSENTE, false"
    })
    void classifiesFailures(String body, String code, boolean isTransient) throws Exception {
        script(body);
        RenderException e = assertThrows(RenderException.class,
                () -> renderer.render(roteiro(new Visual.Cor("#000000")), root.resolve("out.mp4")));
        assertEquals(code, e.code());
        assertEquals(isTransient, e.isTransient());
    }

    @Test
    void missingAndSymlinkedImagesAreNotFound() throws Exception {
        script("pass");
        Files.createSymbolicLink(assetsDir.resolve("link.jpg"), Files.writeString(root.resolve("fora.jpg"), "x"));
        assertTrue(assets.find(new Visual.Imagem("link")).isEmpty());

        RenderException e = assertThrows(RenderException.class,
                () -> renderer.render(roteiro(new Visual.Imagem("ausente")), root.resolve("out.mp4")));
        assertEquals("IMAGEM_AUSENTE", e.code());
    }
}
