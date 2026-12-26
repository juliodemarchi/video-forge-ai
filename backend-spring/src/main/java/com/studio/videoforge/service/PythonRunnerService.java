package com.studio.videoforge.service;

import com.studio.videoforge.dto.GenerateRequest;
import com.studio.videoforge.dto.JobResponse;
import com.studio.videoforge.dto.TrainRequest;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@Service
public class PythonRunnerService {

    private final Path projectRoot;

        private final VideoArtifactService videoArtifactService;
public PythonRunnerService() {
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        if (Files.exists(cwd.resolve("ml-engine-python"))) {
            this.projectRoot = cwd;
        } else if (Files.exists(cwd.getParent() != null ? cwd.getParent().resolve("ml-engine-python") : cwd)) {
            this.projectRoot = cwd.getParent().normalize();
        } else {
            this.projectRoot = Paths.get(System.getProperty("user.home"), "video-forge-ai");
        }
        this.videoArtifactService = new VideoArtifactService(this.projectRoot.resolve("outputs/videos"));
    }

    private String resolvePythonExecutable() {
        Path venvPython = projectRoot.resolve(".venv/bin/python");
        if (Files.isExecutable(venvPython)) {
            return venvPython.toString();
        }
        return "python3";
    }

    public JobResponse runTraining(TrainRequest request) {
        List<String> command = new ArrayList<>();
        command.add(resolvePythonExecutable());
        command.add("ml-engine-python/train_video_model.py");
        command.add("--manifest");
        command.add(request.resolvedManifestPath());
        command.add("--output-dir");
        command.add("outputs/checkpoints");
        command.add("--epochs");
        command.add(String.valueOf(request.resolvedEpochs()));
        command.add("--lr");
        command.add(String.valueOf(request.resolvedLearningRate()));

        String artifact = projectRoot.resolve("outputs/checkpoints/video_model_latest.pt").toString();
        return executeProcess(command, artifact);
    }

    public JobResponse runGeneration(GenerateRequest request) {
        String allocatedName;
        try {
            allocatedName = videoArtifactService.allocateNextVideoFilename();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Falha ao alocar nome sequencial de vídeo", e);
        }
        Path outputPath = videoArtifactService.resolveSafeVideoPath(allocatedName);

        List<String> command = new ArrayList<>();
        command.add(resolvePythonExecutable());
        command.add("ml-engine-python/generate_video.py");
        command.add("--prompt");
        command.add(request.resolvedPrompt());
        command.add("--checkpoint");
        command.add("outputs/checkpoints/video_model_latest.pt");
        command.add("--output");
        command.add(outputPath.toString());
        command.add("--frames");
        command.add(String.valueOf(request.resolvedFrames()));
        command.add("--fps");
        command.add(String.valueOf(request.resolvedFps()));

        return executeProcess(command, outputPath.toString());
    }

    private JobResponse executeProcess(List<String> command, String artifactPath) {
        StringBuilder output = new StringBuilder();
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(projectRoot.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append(System.lineSeparator());
                }
            }

            int exitCode = process.waitFor();
            String status = (exitCode == 0) ? "COMPLETED" : "FAILED";
            return new JobResponse(status, exitCode, artifactPath, output.toString().trim());
        } catch (Exception e) {
            output.append("Erro ao executar processo Python: ").append(e.getMessage());
            return new JobResponse("FAILED", -1, artifactPath, output.toString().trim());
        }
    }
}
