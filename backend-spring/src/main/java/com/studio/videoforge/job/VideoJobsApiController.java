package com.studio.videoforge.job;

import com.studio.videoforge.render.VideoSpec;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/videos/jobs")
@Profile("jobs")
public class VideoJobsApiController {

    record CreateJobRequest(String prompt, Integer frames, Integer fps, Integer width, Integer height) {
    }

    record JobView(UUID id, JobStatus status, int tentativas, String erroCodigo, Instant criadoEm, String videoUrl) {
        static JobView of(VideoJob job) {
            String url = job.status() == JobStatus.CONCLUIDO ? "/api/videos/" + job.filename() : null;
            return new JobView(job.id(), job.status(), job.tentativas(), job.erroCodigo(), job.criadoEm(), url);
        }
    }

    private final VideoJobService service;

    public VideoJobsApiController(VideoJobService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<JobView> create(@RequestHeader("Idempotency-Key") String key, @RequestBody CreateJobRequest body) {
        VideoSpec spec = VideoSpec.of(body.prompt(), body.frames(), body.fps(), body.width(), body.height());
        VideoJob job = service.submit(key, spec);
        return ResponseEntity.accepted()
                .location(URI.create("/api/videos/jobs/" + job.id()))
                .body(JobView.of(job));
    }

    @GetMapping("/{id}")
    ResponseEntity<JobView> get(@PathVariable UUID id) {
        return ResponseEntity.of(service.find(id).map(JobView::of));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", String.valueOf(e.getReason())));
    }
}
