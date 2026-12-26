package com.studio.videoforge.controller;

import com.studio.videoforge.service.VideoArtifactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoArtifactApiTest {

    @TempDir
    Path tempRoot;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        Path script = tempRoot.resolve("ml-engine-python/generate_video.py");
        Files.createDirectories(script.getParent());
        Files.writeString(script, """
                import sys
                from pathlib import Path

                out = None
                args = sys.argv[1:]
                for i, arg in enumerate(args):
                    if arg.startswith("--output="):
                        out = arg.split("=", 1)[1]
                    elif arg == "--output" and i + 1 < len(args):
                        out = args[i + 1]
                if not out:
                    sys.exit(2)
                p = Path(out)
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_bytes(b"mp4-content")
                """);

        VideoArtifactService service = new VideoArtifactService(tempRoot);
        VideoArtifactController controller = new VideoArtifactController(service);
        this.mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void endToEndGenerateListAndStreamOverTempDir() throws Exception {
        mockMvc.perform(post("/api/videos/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"onda abstrata\",\"frames\":12,\"fps\":10,\"width\":320,\"height\":240,\"filename\":\"onda.mp4\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.filename").value("onda.mp4"));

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
