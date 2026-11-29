package com.studio.videoforge.controller;

import com.studio.videoforge.dto.GenerateVideoRequest;
import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.service.VideoArtifactService;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class VideoArtifactController {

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

    @PostMapping("/videos/generate")
    public ResponseEntity<VideoInfo> generateVideo(@RequestBody GenerateVideoRequest request)
            throws IOException, InterruptedException {
        VideoInfo created = artifactService.generateVideo(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(errorBody(ex, "Requisicao invalida"));
    }

    @ExceptionHandler({IOException.class, InterruptedException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> handleServerError(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(errorBody(ex, "Erro interno na geracao"));
    }

    private static Map<String, String> errorBody(Exception ex, String fallback) {
        return Map.of("error", ex.getMessage() != null ? ex.getMessage() : fallback);
    }
}
