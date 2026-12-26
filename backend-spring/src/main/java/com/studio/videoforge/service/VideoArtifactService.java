package com.studio.videoforge.service;

import com.studio.videoforge.dto.GenerateVideoRequest;
import com.studio.videoforge.dto.VideoInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Service
public class VideoArtifactService {

    private static final Logger log = LoggerFactory.getLogger(VideoArtifactService.class);

    private static final int DEFAULT_FRAMES = 48;
    private static final int DEFAULT_FPS = 16;
    private static final int DEFAULT_WIDTH = 640;
    private static final int DEFAULT_HEIGHT = 360;
    private static final int MAX_PROMPT_LENGTH = 500;
    private static final int MAX_FILENAME_LENGTH = 100;
    private static final long GENERATION_TIMEOUT_SECONDS = 120;
    private static final int LOG_TAIL_CHARS = 2000;

    private final Path projectRoot;
    private final Path videosDir;

    /** Construtor usado pelo Spring: detecta a raiz do projeto a partir do diretorio atual. */
    @Autowired
    public VideoArtifactService() {
        this(detectProjectRoot());
    }

    /** Permite apontar a raiz do projeto explicitamente (usado nos testes com diretorio temporario). */
    public VideoArtifactService(Path projectRoot) {
        this.projectRoot = projectRoot.toAbsolutePath().normalize();
        this.videosDir = this.projectRoot.resolve("outputs/videos");
    }

    private static Path detectProjectRoot() {
        Path current = Path.of("").toAbsolutePath();
        if (Files.exists(current.resolve("ml-engine-python"))) {
            return current;
        }
        if (current.getFileName() != null
                && current.getFileName().toString().equals("backend-spring")
                && current.getParent() != null) {
            return current.getParent();
        }
        return Path.of(System.getProperty("user.home"), "video-forge-ai");
    }

    public List<VideoInfo> listVideos() throws IOException {
        if (!Files.isDirectory(videosDir)) {
            return List.of();
        }

        try (Stream<Path> stream = Files.list(videosDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> hasMp4Extension(p.getFileName().toString()))
                    .sorted(Comparator.comparing(this::safeLastModified).reversed())
                    .map(this::toVideoInfo)
                    .toList();
        }
    }

    /**
     * Devolve o video pedido ou {@code null} quando o nome e invalido, tenta sair do diretorio
     * de videos, nao e .mp4 ou o arquivo nao existe.
     */
    public Resource loadVideoResource(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }

        String cleanName;
        try {
            Path namePath = Path.of(filename).getFileName();
            if (namePath == null) {
                return null;
            }
            cleanName = namePath.toString();
        } catch (InvalidPathException e) {
            return null;
        }
        if (!cleanName.equals(filename) || !hasMp4Extension(cleanName)) {
            return null;
        }

        Path targetFile = videosDir.resolve(cleanName).normalize();
        if (!targetFile.startsWith(videosDir) || !Files.isRegularFile(targetFile)) {
            return null;
        }

        try {
            Resource resource = new UrlResource(targetFile.toUri());
            return resource.exists() && resource.isReadable() ? resource : null;
        } catch (MalformedURLException e) {
            return null;
        }
    }

    public VideoInfo generateVideo(GenerateVideoRequest request) throws IOException, InterruptedException {
        if (request == null || request.prompt() == null || request.prompt().isBlank()) {
            throw new IllegalArgumentException("O campo 'prompt' e obrigatorio.");
        }
        String prompt = request.prompt().trim();
        if (prompt.length() > MAX_PROMPT_LENGTH) {
            throw new IllegalArgumentException("O campo 'prompt' deve ter no maximo " + MAX_PROMPT_LENGTH + " caracteres.");
        }

        int frames = request.frames() != null ? request.frames() : DEFAULT_FRAMES;
        int fps = request.fps() != null ? request.fps() : DEFAULT_FPS;
        int width = request.width() != null ? request.width() : DEFAULT_WIDTH;
        int height = request.height() != null ? request.height() : DEFAULT_HEIGHT;

        if (frames < 8 || frames > 180) {
            throw new IllegalArgumentException("O campo 'frames' deve estar entre 8 e 180.");
        }
        if (fps < 5 || fps > 60) {
            throw new IllegalArgumentException("O campo 'fps' deve estar entre 5 e 60.");
        }
        if (width < 160 || width > 1280 || height < 120 || height > 720 || width % 2 != 0 || height % 2 != 0) {
            throw new IllegalArgumentException("Dimensoes invalidas: use largura par entre 160..1280 e altura par entre 120..720.");
        }

        String safeFilename = resolveOutputFilename(request.filename());
        Files.createDirectories(videosDir);
        Path outputPath = videosDir.resolve(safeFilename).normalize();
        if (!outputPath.startsWith(videosDir)) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }

        Path scriptPath = projectRoot.resolve("ml-engine-python/generate_video.py").normalize();
        Path checkpointPath = projectRoot.resolve("outputs/checkpoints/video_model_latest.pt").normalize();
        if (!Files.isRegularFile(scriptPath)) {
            throw new IllegalStateException("Script generate_video.py nao encontrado em " + scriptPath);
        }

        List<String> command = new ArrayList<>();
        command.add(resolvePythonExecutable());
        command.add(scriptPath.toString());
        // Forma "--prompt=valor": um prompt iniciado por "-" nao e confundido com opcao pelo argparse.
        command.add("--prompt=" + prompt);
        command.add("--frames");
        command.add(String.valueOf(frames));
        command.add("--fps");
        command.add(String.valueOf(fps));
        command.add("--width");
        command.add(String.valueOf(width));
        command.add("--height");
        command.add(String.valueOf(height));
        command.add("--output");
        command.add(outputPath.toString());
        if (Files.isRegularFile(checkpointPath)) {
            command.add("--checkpoint");
            command.add(checkpointPath.toString());
        }

        boolean outputExistedBefore = Files.exists(outputPath);
        // A saida do processo vai para um arquivo: evita que o pipe encha e bloqueie o script,
        // e garante que o timeout funcione mesmo se o processo travar.
        Path logFile = Files.createTempFile("videoforge-generate-", ".log");
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(logFile.toFile());

            Process process = pb.start();
            boolean finished;
            try {
                finished = process.waitFor(GENERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                killProcessTree(process);
                discardPartialOutput(outputPath, outputExistedBefore);
                Thread.currentThread().interrupt();
                throw e;
            }

            if (!finished) {
                killProcessTree(process);
                discardPartialOutput(outputPath, outputExistedBefore);
                throw new IllegalStateException("Tempo limite excedido ao gerar o video.");
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                log.error("generate_video.py falhou (exit={}): {}", exitCode, readTail(logFile));
                discardPartialOutput(outputPath, outputExistedBefore);
                throw new IllegalStateException(
                        "Falha na geracao do video (exit=" + exitCode + "). Veja os logs do servidor.");
            }
            if (!Files.isRegularFile(outputPath)) {
                log.error("generate_video.py terminou sem erro mas sem criar o arquivo: {}", readTail(logFile));
                throw new IllegalStateException("O script terminou sem criar o arquivo de saida.");
            }

            return toVideoInfo(outputPath);
        } finally {
            deleteQuietly(logFile);
        }
    }

    public Map<String, Object> healthSummary() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("projectRoot", projectRoot.toString());
        status.put("datasetExists", Files.exists(projectRoot.resolve("data/dataset.jsonl")));
        status.put("checkpointExists", Files.exists(projectRoot.resolve("outputs/checkpoints/video_model_latest.pt")));
        try {
            status.put("videosCount", listVideos().size());
        } catch (IOException e) {
            status.put("videosCount", -1);
        }
        return status;
    }

    private String resolvePythonExecutable() {
        Path venvPython = projectRoot.resolve(".venv/bin/python");
        if (Files.isExecutable(venvPython)) {
            return venvPython.toString();
        }
        return "python3";
    }

    private String resolveOutputFilename(String requestedFilename) {
        if (requestedFilename == null || requestedFilename.isBlank()) {
            try {
                return allocateNextVideoFilename();
            } catch (IOException e) {
                throw new IllegalStateException("Falha ao alocar nome sequencial de video.", e);
            }
        }

        String onlyName;
        try {
            Path namePath = Path.of(requestedFilename).getFileName();
            if (namePath == null) {
                throw new IllegalArgumentException("Nome de arquivo invalido.");
            }
            onlyName = namePath.toString().trim();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }
        if (onlyName.isEmpty() || onlyName.contains("..") || onlyName.length() > MAX_FILENAME_LENGTH) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }

        String normalized = onlyName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return hasMp4Extension(normalized) ? normalized : normalized + ".mp4";
    }

    private static boolean hasMp4Extension(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".mp4");
    }

    private VideoInfo toVideoInfo(Path path) {
        try {
            return new VideoInfo(
                    path.getFileName().toString(),
                    Files.size(path),
                    Files.getLastModifiedTime(path).toInstant()
            );
        } catch (IOException e) {
            return new VideoInfo(path.getFileName().toString(), 0L, Instant.EPOCH);
        }
    }

    private Instant safeLastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant();
        } catch (IOException e) {
            return Instant.EPOCH;
        }
    }

    private static void killProcessTree(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private static void discardPartialOutput(Path outputPath, boolean existedBefore) {
        if (!existedBefore) {
            deleteQuietly(outputPath);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // limpeza best-effort
        }
    }

    private static String readTail(Path file) {
        try {
            String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            return content.length() <= LOG_TAIL_CHARS
                    ? content
                    : content.substring(content.length() - LOG_TAIL_CHARS);
        } catch (IOException e) {
            return "(nao foi possivel ler o log do processo)";
        }
    }

    private static final java.util.regex.Pattern VIDEO_NAME_PATTERN =
            java.util.regex.Pattern.compile("^video\\d{2,}\\.mp4$");
    private static final java.util.regex.Pattern VIDEO_SEQ_PATTERN =
            java.util.regex.Pattern.compile("^video(\\d{2,})\\.mp4$");
    private final Object sequenceLock = new Object();

    public String allocateNextVideoFilename() throws java.io.IOException {
        synchronized (sequenceLock) {
            java.nio.file.Files.createDirectories(videosDir);
            int maxSeq = 0;
            try (var stream = java.nio.file.Files.list(videosDir)) {
                for (java.nio.file.Path p : stream.toList()) {
                    if (!java.nio.file.Files.isRegularFile(p)) continue;
                    var m = VIDEO_SEQ_PATTERN.matcher(p.getFileName().toString());
                    if (m.matches()) {
                        int n = Integer.parseInt(m.group(1));
                        if (n > maxSeq) maxSeq = n;
                    }
                }
            }
            String candidate = String.format("video%02d.mp4", maxSeq + 1);
            resolveSafeVideoPath(candidate);
            return candidate;
        }
    }

    public java.nio.file.Path resolveSafeVideoPath(String filename) {
        if (filename == null || filename.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Nome de vídeo inválido");
        }
        if (!VIDEO_NAME_PATTERN.matcher(filename).matches()) {
            throw new IllegalArgumentException("Nome de vídeo inválido");
        }
        java.nio.file.Path baseDir = videosDir.toAbsolutePath().normalize();
        java.nio.file.Path target = baseDir.resolve(filename).normalize();
        if (!target.startsWith(baseDir) || !baseDir.equals(target.getParent())) {
            throw new IllegalArgumentException("Caminho fora do diretório permitido");
        }
        return target;
    }
}
