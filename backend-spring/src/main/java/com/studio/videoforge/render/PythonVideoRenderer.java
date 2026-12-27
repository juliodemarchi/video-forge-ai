package com.studio.videoforge.render;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Executa {@code ml-engine-python/generate_video.py} em um processo separado.
 * Atende so o {@code POST /api/videos/generate} e sai com ele na etapa 2.2.
 */
public class PythonVideoRenderer {

    private static final Logger log = LoggerFactory.getLogger(PythonVideoRenderer.class);
    private static final long TIMEOUT_SECONDS = 120;
    private static final int LOG_TAIL_CHARS = 2000;

    private final Path projectRoot;

    public PythonVideoRenderer(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    public void render(VideoSpec spec, Path output) throws RenderException, InterruptedException {
        Path script = projectRoot.resolve("ml-engine-python/generate_video.py");
        if (!Files.isRegularFile(script)) {
            log.error("Script nao encontrado em {}", script);
            throw new RenderException("SCRIPT_AUSENTE", false, "Script generate_video.py nao encontrado.", null);
        }

        Path logFile = null;
        try {
            // A saida do processo vai para um arquivo: evita que o pipe encha e bloqueie o script,
            // e garante que o timeout funcione mesmo se o processo travar.
            logFile = Files.createTempFile("videoforge-generate-", ".log");
            run(command(script, spec, output), output, logFile);
        } catch (IOException e) {
            throw new RenderException("PROCESSO_NAO_INICIOU", false, "Falha ao executar o gerador de video.", e);
        } finally {
            deleteQuietly(logFile);
        }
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
            log.error("generate_video.py falhou (exit={}): {}", exitCode, tail);
            boolean outOfMemory = tail.toLowerCase(Locale.ROOT).contains("out of memory");
            throw new RenderException(outOfMemory ? "MEMORIA_INSUFICIENTE" : "FALHA_NO_GERADOR", outOfMemory,
                    "Falha na geracao do video (exit=" + exitCode + "). Veja os logs do servidor.", null);
        }
        if (!Files.isRegularFile(output)) {
            log.error("generate_video.py terminou sem erro mas sem criar o arquivo: {}", readTail(logFile));
            throw new RenderException("SAIDA_AUSENTE", false,
                    "O script terminou sem criar o arquivo de saida.", null);
        }
    }

    private List<String> command(Path script, VideoSpec spec, Path output) {
        Path venvPython = projectRoot.resolve(".venv/bin/python");
        List<String> command = new ArrayList<>(List.of(
                Files.isExecutable(venvPython) ? venvPython.toString() : "python3",
                script.toString(),
                // Forma "--prompt=valor": um prompt iniciado por "-" nao e confundido com opcao pelo argparse.
                "--prompt=" + spec.prompt(),
                "--frames", String.valueOf(spec.frames()),
                "--fps", String.valueOf(spec.fps()),
                "--width", String.valueOf(spec.width()),
                "--height", String.valueOf(spec.height()),
                "--output", output.toString()));
        Path checkpoint = projectRoot.resolve("outputs/checkpoints/video_model_latest.pt");
        if (Files.isRegularFile(checkpoint)) {
            command.addAll(List.of("--checkpoint", checkpoint.toString()));
        }
        return command;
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
