package com.studio.videoforge.controller;

import com.studio.videoforge.service.VideoArtifactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoArtifactApiTest {

    @TempDir
    Path tempRoot;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        Path videos = Files.createDirectories(tempRoot.resolve("outputs/videos"));
        Files.writeString(videos.resolve("onda.mp4"), "mp4-content");

        VideoArtifactService service = new VideoArtifactService(tempRoot);
        VideoArtifactController controller = new VideoArtifactController(service);
        this.mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void listsAndStreamsOverTempDir() throws Exception {
        mockMvc.perform(get("/api/videos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].filename").value("onda.mp4"));

        mockMvc.perform(get("/api/videos/onda.mp4"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("video/mp4"))
                .andExpect(content().bytes("mp4-content".getBytes()));

        mockMvc.perform(get("/api/videos/..%2Fonda.mp4"))
                .andExpect(status().isNotFound());
    }
}
