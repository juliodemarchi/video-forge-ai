package com.studio.videoforge.service;

import com.studio.videoforge.dto.VideoInfo;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
