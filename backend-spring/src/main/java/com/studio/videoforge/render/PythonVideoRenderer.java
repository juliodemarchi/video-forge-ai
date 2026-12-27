package com.studio.videoforge.render;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.videoforge.roteiro.Cena;
import com.studio.videoforge.roteiro.Roteiro;
import com.studio.videoforge.roteiro.Visual;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Executa {@code ml-engine-python/render_job.py} em um processo separado. */
public class PythonVideoRenderer implements VideoRenderer {

    private static final Logger log = LoggerFactory.getLogger(PythonVideoRenderer.class);
    private static final long TIMEOUT_SECONDS = 300;
    private static final int LOG_TAIL_CHARS = 2000;
    private static final int EXIT_INVALID_IMAGE = 3;
    // 128 + SIGKILL: em geral, o Linux encerrou o processo por falta de memoria.
    private static final int EXIT_KILLED = 137;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Formato lido pelo script. {@code imagem} e {@code cor} sao mutuamente exclusivos. */
    record Plano(List<CenaDoPlano> cenas) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CenaDoPlano(int duracaoMs, String overlay, String imagem, String cor) {
    }

    private final Path projectRoot;
    private final AssetCatalog assets;

    public PythonVideoRenderer(Path projectRoot, AssetCatalog assets) {
        this.projectRoot = projectRoot;
        this.assets = assets;
    }

    @Override
    public void render(Roteiro roteiro, Path output) throws RenderException, InterruptedException {
        Path script = projectRoot.resolve("ml-engine-python/render_job.py");
        if (!Files.isRegularFile(script)) {
            log.error("Script nao encontrado em {}", script);
            throw new RenderException("SCRIPT_AUSENTE", false, "Script render_job.py nao encontrado.", null);
        }
        Plano plano = planejar(roteiro);

        Path planFile = null;
        Path logFile = null;
        try {
            // O roteiro vai em arquivo: nenhum texto do usuario entra na linha de comando.
            planFile = Files.createTempFile("videoforge-plano-", ".json");
            JSON.writeValue(planFile.toFile(), plano);
            // A saida do processo tambem: evita que o pipe encha e bloqueie o script.
            logFile = Files.createTempFile("videoforge-render-", ".log");
            run(List.of(python(), script.toString(), "--plan", planFile.toString(), "--output", output.toString()),
                    output, logFile);
        } catch (IOException e) {
            throw new RenderException("PROCESSO_NAO_INICIOU", false, "Falha ao executar o renderizador.", e);
        } finally {
            deleteQuietly(planFile);
            deleteQuietly(logFile);
        }
    }

    private Plano planejar(Roteiro roteiro) throws RenderException {
        List<CenaDoPlano> cenas = new ArrayList<>();
        for (Cena cena : roteiro.cenas()) {
            String imagem = null;
            String cor = null;
            switch (cena.visual()) {
                case Visual.Cor c -> cor = c.valor();
                case Visual.Imagem i -> imagem = assets.find(i)
                        .orElseThrow(() -> new RenderException("IMAGEM_AUSENTE", false,
                                "Imagem '" + i.assetId() + "' nao encontrada.", null))
                        .toString();
            }
            // Provisorio: na etapa 2.3 a duracao das cenas narradas vira do audio.
            cenas.add(new CenaDoPlano(cena.duracaoEstimadaMs(), cena.overlay(), imagem, cor));
        }
        return new Plano(cenas);
    }

    private void run(List<String> command, Path output, Path logFile)
            throws IOException, RenderException, InterruptedException {
        Process process = new ProcessBuilder(command)
                .directory(projectRoot.toFile())
                .redirectErrorStream(true)
                .redirectOutput(logFile.toFile())
                .start();
        boolean finished;
        try {
            finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            killProcessTree(process);
            throw e;
        }
        if (!finished) {
            killProcessTree(process);
            throw new RenderException("TEMPO_ESGOTADO", true, "Tempo limite excedido ao gerar o video.", null);
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            String tail = readTail(logFile);
            log.error("render_job.py falhou (exit={}): {}", exitCode, tail);
            if (exitCode == EXIT_INVALID_IMAGE) {
                throw new RenderException("IMAGEM_INVALIDA", false, "Imagem ilegivel ou grande demais.", null);
            }
            boolean outOfMemory = exitCode == EXIT_KILLED || tail.contains("MemoryError");
            throw new RenderException(outOfMemory ? "MEMORIA_INSUFICIENTE" : "FALHA_NO_GERADOR", outOfMemory,
                    "Falha na geracao do video (exit=" + exitCode + ").", null);
        }
        if (!Files.isRegularFile(output)) {
            log.error("render_job.py terminou sem erro mas sem criar o arquivo: {}", readTail(logFile));
            throw new RenderException("SAIDA_AUSENTE", false,
                    "O script terminou sem criar o arquivo de saida.", null);
        }
    }

    private String python() {
        Path venvPython = projectRoot.resolve(".venv/bin/python");
        return Files.isExecutable(venvPython) ? venvPython.toString() : "python3";
    }

    private static void killProcessTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private static String readTail(Path file) {
        try {
            String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            return content.substring(Math.max(0, content.length() - LOG_TAIL_CHARS));
        } catch (IOException e) {
            return "(nao foi possivel ler o log do processo)";
        }
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // limpeza best-effort
        }
    }
}
