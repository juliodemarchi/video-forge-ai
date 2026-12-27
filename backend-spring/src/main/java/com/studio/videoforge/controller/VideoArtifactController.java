package com.studio.videoforge.controller;

import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.service.VideoArtifactService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class VideoArtifactController {

    private static final Logger log = LoggerFactory.getLogger(VideoArtifactController.class);
    private static final MediaType VIDEO_MP4 = MediaType.parseMediaType("video/mp4");

    private final VideoArtifactService artifactService;

    public VideoArtifactController(VideoArtifactService artifactService) {
        this.artifactService = artifactService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return artifactService.healthSummary();
    }

    @GetMapping("/videos")
    public List<VideoInfo> listVideos() throws IOException {
        return artifactService.listVideos();
    }

    @GetMapping("/videos/{filename:.+}")
    public ResponseEntity<Resource> getVideo(@PathVariable String filename) {
        Resource resource = artifactService.loadVideoResource(filename);
        if (resource == null) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok()
                .contentType(VIDEO_MP4)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<Map<String, String>> handleReadFailure(IOException ex) {
        // A mensagem original pode conter caminhos do disco.
        log.error("Falha ao ler os videos", ex);
        return ResponseEntity.internalServerError().body(Map.of("error", "Falha ao ler os videos."));
    }
}
