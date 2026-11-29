package com.studio.videoforge.controller;

import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.service.VideoArtifactService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class VideoArtifactController {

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
}
