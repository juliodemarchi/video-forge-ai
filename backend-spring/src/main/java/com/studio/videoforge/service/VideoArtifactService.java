package com.studio.videoforge.service;

import com.studio.videoforge.dto.GenerateVideoRequest;
import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.render.PythonVideoRenderer;
import com.studio.videoforge.render.RenderException;
import com.studio.videoforge.render.VideoRenderer;
import com.studio.videoforge.render.VideoSpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

@Service
public class VideoArtifactService {

    private static final int MAX_FILENAME_LENGTH = 100;

    private final Path projectRoot;
    private final Path videosDir;
    private final VideoSequenceAllocator sequenceAllocator;
    private final VideoRenderer renderer;

    /** Construtor usado pelo Spring: detecta a raiz do projeto a partir do diretorio atual. */
    @Autowired
    public VideoArtifactService(VideoSequenceAllocator sequenceAllocator) {
        this(detectProjectRoot(), sequenceAllocator);
    }

    /** Permite apontar a raiz do projeto explicitamente (usado nos testes com diretorio temporario). */
    public VideoArtifactService(Path projectRoot) {
        this(projectRoot, new FileLockVideoSequenceAllocator());
    }

    public VideoArtifactService(Path projectRoot, VideoSequenceAllocator sequenceAllocator) {
        this.projectRoot = projectRoot.toAbsolutePath().normalize();
        this.videosDir = this.projectRoot.resolve("outputs/videos");
        this.sequenceAllocator = sequenceAllocator;
        this.renderer = new PythonVideoRenderer(this.projectRoot);
    }

    public Path projectRoot() {
        return projectRoot;
    }

    /** Move um arquivo ja renderizado para o diretorio publico; ele nunca aparece pela metade. */
    public void publish(Path rendered, String filename) throws IOException {
        Files.createDirectories(videosDir);
        Files.move(rendered, videosDir.resolve(filename), StandardCopyOption.ATOMIC_MOVE);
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
                    .filter(VideoArtifactService::isOwnFile)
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
        if (!targetFile.startsWith(videosDir) || !isOwnFile(targetFile)) {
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
        if (request == null) {
            throw new IllegalArgumentException("O campo 'prompt' e obrigatorio.");
        }
        VideoSpec spec = VideoSpec.of(
                request.prompt(), request.frames(), request.fps(), request.width(), request.height());

        String safeFilename = resolveOutputFilename(request.filename());
        Files.createDirectories(videosDir);
        Path outputPath = videosDir.resolve(safeFilename).normalize();
        if (!outputPath.startsWith(videosDir)) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }

        // O ffmpeg seguiria o link e sobrescreveria um arquivo fora do diretorio de videos.
        if (Files.isSymbolicLink(outputPath)) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }

        boolean outputExistedBefore = Files.exists(outputPath);
        try {
            renderer.render(spec, outputPath);
        } catch (RenderException e) {
            discardPartialOutput(outputPath, outputExistedBefore);
            throw new IllegalStateException(e.getMessage(), e);
        } catch (InterruptedException e) {
            discardPartialOutput(outputPath, outputExistedBefore);
            Thread.currentThread().interrupt();
            throw e;
        }
        return toVideoInfo(outputPath);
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

    /** Arquivo comum, sem seguir links simbolicos: um link poderia expor qualquer arquivo do disco. */
    private static boolean isOwnFile(Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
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

    private static final java.util.regex.Pattern VIDEO_NAME_PATTERN =
            java.util.regex.Pattern.compile("^video\\d{2,}\\.mp4$");

    public String allocateNextVideoFilename() throws IOException {
        String candidate = sequenceAllocator.allocateNextFilename(videosDir);
        resolveSafeVideoPath(candidate);
        return candidate;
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
