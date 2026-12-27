package com.studio.videoforge.service;

import com.studio.videoforge.dto.VideoInfo;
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

    public Map<String, Object> healthSummary() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("datasetExists", Files.exists(projectRoot.resolve("data/dataset.jsonl")));
        status.put("checkpointExists", Files.exists(projectRoot.resolve("outputs/checkpoints/video_model_latest.pt")));
        try {
            status.put("videosCount", listVideos().size());
        } catch (IOException e) {
            status.put("videosCount", -1);
        }
        return status;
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
}
