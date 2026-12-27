package com.studio.videoforge.controller;

import com.studio.videoforge.dto.GenerateRequest;
import com.studio.videoforge.dto.JobResponse;
import com.studio.videoforge.dto.TrainRequest;
import com.studio.videoforge.service.PythonRunnerService;
import com.studio.videoforge.service.VideoArtifactService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoJobControllerTest {

    private MockMvc mockMvc;
    private FakePythonRunnerService runnerService;

    @BeforeEach
    void setUp() {
        runnerService = new FakePythonRunnerService();
        VideoJobController controller = new VideoJobController(runnerService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void generateShouldReturnOkWithValidRequest() throws Exception {
        mockMvc.perform(post("/api/jobs/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "prompt": "Roteiro de teste com hifen - sem falha"
                                }
                                """))
                .andExpect(status().isOk());

        assertEquals(1, runnerService.generateCalls);
    }

    @Test
    void generateShouldRejectEmptyBody() throws Exception {
        mockMvc.perform(post("/api/jobs/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void trainShouldReturnOkWithValidRequest() throws Exception {
        mockMvc.perform(post("/api/jobs/train")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "epochs": 1
                                }
                                """))
                .andExpect(status().isOk());

        assertEquals(1, runnerService.trainCalls);
    }

    private static final class FakePythonRunnerService extends PythonRunnerService {
        private int generateCalls;
        private int trainCalls;

        private FakePythonRunnerService() {
            super(new VideoArtifactService(Path.of("")));
        }

        @Override
        public JobResponse runGeneration(GenerateRequest request) {
            generateCalls++;
            return new JobResponse("QUEUED", 0, "renders/out.mp4", "ok");
        }

        @Override
        public JobResponse runTraining(TrainRequest request) {
            trainCalls++;
            return new JobResponse("QUEUED", 0, "models/ckpt.pt", "ok");
        }
    }
}
