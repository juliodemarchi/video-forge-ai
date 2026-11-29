package com.studio.videoforge.controller;

import com.studio.videoforge.dto.GenerateRequest;
import com.studio.videoforge.dto.JobResponse;
import com.studio.videoforge.dto.TrainRequest;
import com.studio.videoforge.service.PythonRunnerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/jobs")
public class VideoJobController {

    private final PythonRunnerService pythonRunnerService;

    public VideoJobController(PythonRunnerService pythonRunnerService) {
        this.pythonRunnerService = pythonRunnerService;
    }

    @PostMapping("/train")
    public ResponseEntity<JobResponse> train(@RequestBody(required = false) TrainRequest request) {
        TrainRequest effective = (request != null) ? request : new TrainRequest(null, null, null);
        JobResponse response = pythonRunnerService.runTraining(effective);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/generate")
    public ResponseEntity<JobResponse> generate(@RequestBody GenerateRequest request) {
        JobResponse response = pythonRunnerService.runGeneration(request);
        return ResponseEntity.ok(response);
    }
}
