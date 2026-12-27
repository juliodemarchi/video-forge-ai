package com.studio.videoforge.job;

import com.studio.videoforge.render.RenderException;
import com.studio.videoforge.render.VideoRenderer;
import com.studio.videoforge.service.VideoArtifactService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Processa um job por vez. Supoe uma unica instancia da aplicacao por banco: qualquer job
 * EXECUTANDO encontrado entre duas execucoes e tratado como interrompido.
 */
@Component
@Profile("jobs")
public class VideoJobWorker {

    private static final Logger log = LoggerFactory.getLogger(VideoJobWorker.class);

    private final VideoJobRepository repository;
    private final VideoRenderer renderer;
    private final VideoArtifactService artifacts;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("video-job-worker").factory());

    public VideoJobWorker(VideoJobRepository repository, VideoRenderer renderer, VideoArtifactService artifacts) {
        this.repository = repository;
        this.renderer = renderer;
        this.artifacts = artifacts;
    }

    // Depois que a porta HTTP abriu: uma segunda copia na mesma porta falha antes de mexer nos jobs.
    @EventListener(ApplicationReadyEvent.class)
    void start() {
        executor.scheduleWithFixedDelay(this::poll, 0, 1, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }

    private void poll() {
        try {
            requeueInterrupted();
            while (!Thread.currentThread().isInterrupted() && runNext()) {
                // segue ate esvaziar a fila
            }
        } catch (InterruptedException e) {
            // Desligando: o job fica EXECUTANDO e volta para a fila na proxima inicializacao.
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            // Uma excecao que escapasse cancelaria o agendamento.
            log.error("Falha no worker de jobs; nova tentativa em instantes", e);
        }
    }

    void requeueInterrupted() {
        for (VideoJob job : repository.findRunning()) {
            log.warn("Job {} foi interrompido na tentativa {}", job.id(), job.tentativas());
            repository.update(job.falhar("INTERROMPIDO", true, Instant.now()), JobStatus.EXECUTANDO);
        }
    }

    /** Devolve {@code false} quando nao ha job pronto. */
    boolean runNext() throws InterruptedException {
        Optional<VideoJob> next = repository.findNextReady(Instant.now());
        if (next.isEmpty()) {
            return false;
        }
        VideoJob job = next.get().iniciar();
        if (repository.update(job, JobStatus.PENDENTE)) {
            VideoJob result = execute(job);
            repository.update(result, JobStatus.EXECUTANDO);
            log.info("Job {} -> {} (tentativa {}, erro {})",
                    result.id(), result.status(), result.tentativas(), result.erroCodigo());
        }
        return true;
    }

    private VideoJob execute(VideoJob job) throws InterruptedException {
        Path workDir = artifacts.projectRoot().resolve("outputs/jobs");
        Path output = workDir.resolve(job.filename());
        try {
            Files.createDirectories(workDir);
            renderer.render(job.spec(), output);
            artifacts.publish(output, job.filename());
            return job.concluir();
        } catch (RenderException e) {
            log.warn("Job {} falhou: {}", job.id(), e.getMessage());
            return job.falhar(e.code(), e.isTransient(), Instant.now());
        } catch (IOException | RuntimeException e) {
            log.error("Erro inesperado no job {}", job.id(), e);
            return job.falhar("ERRO_INTERNO", false, Instant.now());
        } finally {
            try {
                Files.deleteIfExists(output);
            } catch (IOException e) {
                log.warn("Nao foi possivel apagar {}", output, e);
            }
        }
    }
}
