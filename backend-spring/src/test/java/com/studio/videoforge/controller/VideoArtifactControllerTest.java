package com.studio.videoforge.controller;

import com.studio.videoforge.dto.GenerateVideoRequest;
import com.studio.videoforge.dto.VideoInfo;
import com.studio.videoforge.service.VideoArtifactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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
    void generateVideoReturns201OnSuccessAnd400OnInvalidInput() throws Exception {
        stubService.generatedResult = new VideoInfo("novo.mp4", 5000L, Instant.parse("2026-11-29T00:00:00Z"));

        mockMvc.perform(post("/api/videos/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"cidade a noite\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.filename").value("novo.mp4"));

        stubService.exceptionToThrow = new IllegalArgumentException("O campo 'prompt' e obrigatorio.");

        mockMvc.perform(post("/api/videos/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("O campo 'prompt' e obrigatorio."));
    }

    @Test
    void generateVideoReturns500WithErrorJsonOnFailure() throws Exception {
        stubService.exceptionToThrow = new IllegalStateException(
                "Falha na geracao do video (exit=1). Veja os logs do servidor."
        );

        mockMvc.perform(post("/api/videos/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"teste falha\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error")
                        .value("Falha na geracao do video (exit=1). Veja os logs do servidor."));
    }

    private static final class StubVideoArtifactService extends VideoArtifactService {
        Map<String, Object> healthResult = Map.of();
        List<VideoInfo> videosResult = List.of();
        Resource resourceResult;
        VideoInfo generatedResult;
        RuntimeException exceptionToThrow;

        StubVideoArtifactService(Path projectRoot) {
            super(projectRoot);
        }

        @Override
        public Map<String, Object> healthSummary() {
            return healthResult;
        }

        @Override
        public List<VideoInfo> listVideos() {
            return videosResult;
        }

        @Override
        public Resource loadVideoResource(String filename) {
            return resourceResult;
        }

        @Override
        public VideoInfo generateVideo(GenerateVideoRequest request) {
            if (exceptionToThrow != null) {
                throw exceptionToThrow;
            }
            return generatedResult;
        }
    }
}
