package com.studio.videoforge.service;

import com.studio.videoforge.dto.VideoInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoArtifactServiceTest {

    @TempDir
    Path tempRoot;

    @Test
    void listVideosReturnsOnlyMp4Files() throws IOException {
        Path videosDir = tempRoot.resolve("outputs/videos");
        Files.createDirectories(videosDir);
        Files.writeString(videosDir.resolve("cena_a.mp4"), "video-a");
        Files.writeString(videosDir.resolve("cena_b.MP4"), "video-b");
        Files.writeString(videosDir.resolve("nota.txt"), "ignorar");

        VideoArtifactService service = new VideoArtifactService(tempRoot);
        List<VideoInfo> videos = service.listVideos();

        assertEquals(2, videos.size());
        assertTrue(videos.stream().allMatch(v -> v.filename().toLowerCase().endsWith(".mp4")));
    }

    @Test
    void loadVideoResourceRejectsTraversalAndMissingFiles() throws IOException {
        Path videosDir = tempRoot.resolve("outputs/videos");
        Files.createDirectories(videosDir);
        Files.writeString(videosDir.resolve("valido.mp4"), "conteudo");

        VideoArtifactService service = new VideoArtifactService(tempRoot);

        assertNotNull(service.loadVideoResource("valido.mp4"));
        assertNull(service.loadVideoResource("inexistente.mp4"));
        assertNull(service.loadVideoResource("../valido.mp4"));
        assertNull(service.loadVideoResource("..%2Fvalido.mp4"));
        assertNull(service.loadVideoResource("/"));
        assertNull(service.loadVideoResource("invalido\0.mp4"));
    }

    @Test
    void ignoresSymlinksInsideTheVideosDirectory() throws IOException {
        Path videosDir = Files.createDirectories(tempRoot.resolve("outputs/videos"));
        Path secret = Files.writeString(tempRoot.resolve("segredo.txt"), "segredo");
        Files.createSymbolicLink(videosDir.resolve("link.mp4"), secret);
        VideoArtifactService service = new VideoArtifactService(tempRoot);

        assertNull(service.loadVideoResource("link.mp4"));
        assertTrue(service.listVideos().isEmpty());
    }

    @Test
    void healthSummaryReportsArtifactPresence() throws IOException {
        Files.createDirectories(tempRoot.resolve("data"));
        Files.writeString(tempRoot.resolve("data/dataset.jsonl"), "{}\n");
        Files.createDirectories(tempRoot.resolve("outputs/checkpoints"));
        Files.writeString(tempRoot.resolve("outputs/checkpoints/video_model_latest.pt"), "ckpt");
        Files.createDirectories(tempRoot.resolve("outputs/videos"));
        Files.writeString(tempRoot.resolve("outputs/videos/sample.mp4"), "mp4");

        VideoArtifactService service = new VideoArtifactService(tempRoot);
        Map<String, Object> health = service.healthSummary();

        assertFalse(health.toString().contains(tempRoot.toString()));
        assertEquals(true, health.get("datasetExists"));
        assertEquals(true, health.get("checkpointExists"));
        assertEquals(1, health.get("videosCount"));
    }
}
