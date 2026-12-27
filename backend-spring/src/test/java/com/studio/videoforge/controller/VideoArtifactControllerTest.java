package com.studio.videoforge.controller;

import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.service.VideoArtifactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoArtifactControllerTest {

    private MockMvc mockMvc;
    private StubVideoArtifactService stubService;

    @BeforeEach
    void setUp() {
        stubService = new StubVideoArtifactService(Path.of("/tmp/video-forge-test"));
        mockMvc = MockMvcBuilders.standaloneSetup(new VideoArtifactController(stubService)).build();
    }

    @Test
    void healthReturns200() throws Exception {
        stubService.healthResult = Map.of(
                "datasetExists", true,
                "checkpointExists", true,
                "videosCount", 2
        );

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videosCount").value(2));
    }

    @Test
    void listVideosReturns200() throws Exception {
        stubService.videosResult = List.of(
                new VideoInfo("demo.mp4", 1234L, Instant.parse("2026-11-29T00:00:00Z"))
        );

        mockMvc.perform(get("/api/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].filename").value("demo.mp4"));
    }

    @Test
    void getVideoStreamsMp4AndHandlesNotFound() throws Exception {
        stubService.resourceResult = new ByteArrayResource("mp4-data".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "demo.mp4";
            }
        };

        mockMvc.perform(get("/api/videos/demo.mp4"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("video/mp4"))
                .andExpect(content().bytes("mp4-data".getBytes(StandardCharsets.UTF_8)));

        stubService.resourceResult = null;
        mockMvc.perform(get("/api/videos/missing.mp4"))
                .andExpect(status().isNotFound());
    }

    @Test
    void readFailureHidesDiskPathsAndSyncGenerationIsGone() throws Exception {
        stubService.listFailure = new IOException("/home/alguem/outputs/videos");
        mockMvc.perform(get("/api/videos"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Falha ao ler os videos."));

        mockMvc.perform(post("/api/videos/generate")).andExpect(status().isMethodNotAllowed());
    }

    private static final class StubVideoArtifactService extends VideoArtifactService {
        Map<String, Object> healthResult = Map.of();
        List<VideoInfo> videosResult = List.of();
        Resource resourceResult;
        IOException listFailure;

        StubVideoArtifactService(Path projectRoot) {
            super(projectRoot);
        }

        @Override
        public Map<String, Object> healthSummary() {
            return healthResult;
        }

        @Override
        public List<VideoInfo> listVideos() throws IOException {
            if (listFailure != null) {
                throw listFailure;
            }
            return videosResult;
        }

        @Override
        public Resource loadVideoResource(String filename) {
            return resourceResult;
        }
    }
}
