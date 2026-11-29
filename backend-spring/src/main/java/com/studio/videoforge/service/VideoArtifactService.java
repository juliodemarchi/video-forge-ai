package com.studio.videoforge.service;

import com.studio.videoforge.dto.GenerateVideoRequest;
import com.studio.videoforge.dto.VideoInfo;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Service
public class VideoArtifactService {

    private final Path projectRoot;

    public VideoArtifactService() {
        Path current = Path.of("").toAbsolutePath();
        if (Files.exists(current.resolve("ml-engine-python"))) {
            this.projectRoot = current;
        } else if (current.getFileName() != null
                && current.getFileName().toString().equals("backend-spring")
                && current.getParent() != null) {
            this.projectRoot = current.getParent();
        } else {
            this.projectRoot = Path.of(System.getProperty("user.home"), "video-forge-ai");
        }
    }

    public List<VideoInfo> listVideos() throws IOException {
        Path videosDir = projectRoot.resolve("outputs/videos");
        if (!Files.exists(videosDir) || !Files.isDirectory(videosDir)) {
            return List.of();
        }

        try (Stream<Path> stream = Files.list(videosDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".mp4"))
                    .sorted(Comparator.comparing(this::safeLastModified).reversed())
                    .map(this::toVideoInfo)
                    .toList();
        }
    }

    public Resource loadVideoResource(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        String cleanName = Path.of(filename).getFileName().toString();
        if (!cleanName.equals(filename) || !cleanName.toLowerCase().endsWith(".mp4")) {
            return null;
        }

        Path videosDir = projectRoot.resolve("outputs/videos").toAbsolutePath().normalize();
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

        int frames = request.frames() != null ? request.frames() : 48;
        int fps = request.fps() != null ? request.fps() : 16;
        int width = request.width() != null ? request.width() : 640;
        int height = request.height() != null ? request.height() : 360;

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
        Path videosDir = projectRoot.resolve("outputs/videos").toAbsolutePath().normalize();
        Files.createDirectories(videosDir);
        Path outputPath = videosDir.resolve(safeFilename).normalize();
        if (!outputPath.startsWith(videosDir)) {
            throw new IllegalArgumentException("Nome de arquivo invalido.");
        }

        Path scriptPath = projectRoot.resolve("ml-engine-python/generate_video.py").toAbsolutePath().normalize();
        Path checkpointPath = projectRoot.resolve("outputs/checkpoints/video_model_latest.pt").toAbsolutePath().normalize();
        if (!Files.isRegularFile(scriptPath)) {
            throw new IllegalStateException("Script generate_video.py nao encontrado em " + scriptPath);
        }

        String pythonExec = resolvePythonExecutable();
        List<String> command = new ArrayList<>();
        command.add(pythonExec);
        command.add(scriptPath.toString());
        command.add("--prompt");
        command.add(request.prompt().trim());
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

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(projectRoot.toFile());
        pb.redirectErrorStream(true);

        Process process = pb.start();
        boolean finished = process.waitFor(120, TimeUnit.SECONDS);
        String logs = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("Tempo limite excedido ao gerar o video.");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("Falha na geracao do video (exit=" + process.exitValue() + "): " + logs);
        }
        if (!Files.isRegularFile(outputPath)) {
            throw new IllegalStateException("Arquivo de saida nao foi criado em " + outputPath);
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

    private String resolvePythonExecutable() {
        Path venvPython = projectRoot.resolve(".venv/bin/python");
        if (Files.isExecutable(venvPython)) {
            return venvPython.toString();
        }
        return "python3";
    }

    private String resolveOutputFilename(String requestedFilename) {
        String baseName;
        if (requestedFilename == null || requestedFilename.isBlank()) {
            baseName = "api_video_" + System.currentTimeMillis() + ".mp4";
        } else {
            String onlyName = Path.of(requestedFilename).getFileName().toString().trim();
            if (onlyName.isEmpty() || onlyName.contains("..")) {
                throw new IllegalArgumentException("Nome de arquivo invalido.");
            }
            String normalized = onlyName.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (!normalized.toLowerCase().endsWith(".mp4")) {
                normalized = normalized + ".mp4";
            }
            baseName = normalized;
        }
        return baseName;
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
