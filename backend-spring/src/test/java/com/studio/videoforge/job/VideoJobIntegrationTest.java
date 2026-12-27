package com.studio.videoforge.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.studio.videoforge.render.AssetCatalog;
import com.studio.videoforge.render.RenderException;
import com.studio.videoforge.render.VideoRenderer;
import com.studio.videoforge.roteiro.Cena;
import com.studio.videoforge.roteiro.Roteiro;
import com.studio.videoforge.roteiro.Visual;
import com.studio.videoforge.service.VideoArtifactService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("jobs")
class VideoJobIntegrationTest {

    private static EmbeddedPostgres postgres;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws IOException {
        postgres = EmbeddedPostgres.start();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
    }

    @AfterAll
    static void stopDatabase() throws IOException {
        postgres.close();
    }

    @TempDir
    static Path assetsDir;

    @TempDir
    Path root;

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired VideoJobRepository repository;
    @Autowired VideoJobService service;
    @Autowired Environment environment;

    // Substitui o worker em segundo plano: os testes executam a fila passo a passo.
    @TestBean VideoJobWorker backgroundWorker;

    static VideoJobWorker backgroundWorker() {
        return new VideoJobWorker(null, null, null) {
            @Override
            void start() {
                // nao inicia a thread
            }
        };
    }

    @TestBean AssetCatalog assets;

    static AssetCatalog assets() {
        return new AssetCatalog(assetsDir);
    }

    private final Roteiro roteiro = new Roteiro(1, "Gato", List.of(new Cena("Oi.", null, null, new Visual.Cor("#000000"))));

    @BeforeEach
    void clean() {
        jdbc.sql("DELETE FROM video_job").update();
    }

    private VideoJobWorker worker(VideoRenderer renderer) {
        return new VideoJobWorker(repository, renderer, new VideoArtifactService(root));
    }

    private static String json(String titulo) {
        return """
                {"versao": 1, "titulo": "%s",
                 "cenas": [{"narracao": "Oi.", "visual": {"tipo": "COR", "valor": "#000000"}}]}
                """.formatted(titulo);
    }

    private ResultActions submit(String key, String titulo) throws Exception {
        return mvc.perform(post("/api/videos/jobs").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json(titulo)));
    }

    @Test
    void submitsRunsAndReportsJob() throws Exception {
        String location = submit("k1", "Gato").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDENTE"))
                .andReturn().getResponse().getHeader("Location");

        VideoJobWorker worker = worker((s, out) -> write(out));
        assertTrue(worker.runNext());
        assertFalse(worker.runNext());

        UUID id = UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
        mvc.perform(get(location)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONCLUIDO"))
                .andExpect(jsonPath("$.videoUrl").value("/api/videos/" + id + ".mp4"));
        assertTrue(Files.exists(root.resolve("outputs/videos/" + id + ".mp4")));

        submit("k1", "Gato").andExpect(status().isAccepted()).andExpect(header().string("Location", location));
        submit("k1", "cachorro").andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rejectsBadRequestsAndUnknownJobs() throws Exception {
        submit("k", "").andExpect(status().isBadRequest());
        submit("com espaco", "Gato").andExpect(status().isBadRequest());
        mvc.perform(post("/api/videos/jobs").contentType(MediaType.APPLICATION_JSON).content(json("Gato")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/videos/jobs/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/videos/jobs/nao-e-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsOversizedAndNonJsonBodies() throws Exception {
        submit("grande", "a".repeat(VideoJobsApiController.MAX_BODY_BYTES)).andExpect(status().isPayloadTooLarge());
        mvc.perform(post("/api/videos/jobs").header("Idempotency-Key", "k")
                        .contentType(MediaType.TEXT_PLAIN).content(json("Gato")))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void storesTheWholeRoteiro() throws Exception {
        Path imagem = Files.writeString(assetsDir.resolve("muda-01.jpg"), "jpg");
        Roteiro completo = new Roteiro(1, "Enxerto \uD83C\uDF31", List.of(
                new Cena("Fala com \"aspas\".", "Texto", null, new Visual.Imagem("muda-01")),
                new Cena(null, null, 2000, new Visual.Cor("#1E3A2F"))));
        VideoJob job = service.submit("k", completo);
        assertEquals(completo, service.find(job.id()).orElseThrow().roteiro());

        Files.delete(imagem);
        assertEquals(job.id(), service.submit("k", completo).id());
        String erro = assertThrows(IllegalArgumentException.class, () -> service.submit("k2", completo)).getMessage();
        assertEquals("cenas[0].visual: imagem 'muda-01' nao encontrada.", erro);
    }

    @Test
    void doesNotExposeJobsOfAnotherOwner() throws Exception {
        VideoJob other = VideoJob.novo(UUID.randomUUID(), "k", roteiro, Instant.now());
        repository.insertIfAbsent(other);
        mvc.perform(get("/api/videos/jobs/" + other.id())).andExpect(status().isNotFound());
    }

    @Test
    void concurrentSubmitsWithSameKeyCreateOneJob() throws Exception {
        List<Callable<UUID>> calls = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            calls.add(() -> service.submit("mesma", roteiro).id());
        }
        Set<UUID> ids = new HashSet<>();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (Future<UUID> f : pool.invokeAll(calls)) {
                ids.add(f.get());
            }
        }
        assertEquals(1, ids.size());
        assertEquals(1, repository.countActive());
    }

    @Test
    void fullQueueRejectsNewJobsButAcceptsRepeatedOnes() throws Exception {
        for (int i = 0; i < VideoJobService.MAX_ACTIVE_JOBS; i++) {
            service.submit("k" + i, roteiro);
        }
        submit("extra", "Gato").andExpect(status().isTooManyRequests());
        submit("k0", "Gato").andExpect(status().isAccepted());
    }

    @Test
    void transientFailureWaitsAndPermanentFailureStops() throws Exception {
        VideoJob retry = service.submit("transitoria", roteiro);
        VideoJobWorker failing = worker((s, out) -> {
            write(out);
            throw new RenderException("TEMPO_ESGOTADO", true, "timeout", null);
        });
        assertTrue(failing.runNext());
        assertFalse(failing.runNext());
        assertEquals(JobStatus.PENDENTE, service.find(retry.id()).orElseThrow().status());
        assertFalse(Files.exists(root.resolve("outputs/jobs/" + retry.id() + "-1.mp4")));
        assertFalse(Files.exists(root.resolve("outputs/videos/" + retry.filename())));

        VideoJob fatal = service.submit("permanente", roteiro);
        worker((s, out) -> {
            throw new RenderException("FALHA_NO_GERADOR", false, "erro", null);
        }).runNext();
        VideoJob result = service.find(fatal.id()).orElseThrow();
        assertEquals(JobStatus.FALHOU, result.status());
        assertEquals("FALHA_NO_GERADOR", result.erroCodigo());
    }

    @Test
    void eachAttemptWritesToItsOwnFileAndLogsTheJobId() throws Exception {
        VideoJob job = service.submit("k", roteiro);
        List<String> outputs = new ArrayList<>();
        List<String> loggedIds = new ArrayList<>();
        VideoJobWorker worker = worker((s, out) -> {
            outputs.add(out.getFileName().toString());
            loggedIds.add(MDC.get("jobId"));
            write(out);
            if (outputs.size() == 1) {
                throw new RenderException("TEMPO_ESGOTADO", true, "timeout", null);
            }
        });
        worker.runNext();
        // Simula o processo orfao da primeira tentativa, que grava depois da limpeza.
        write(root.resolve("outputs/jobs/" + outputs.getFirst()));
        jdbc.sql("UPDATE video_job SET proxima_tentativa_em = criado_em").update();
        worker.runNext();

        assertEquals(List.of(job.id() + "-1.mp4", job.id() + "-2.mp4"), outputs);
        assertEquals(List.of(job.id().toString(), job.id().toString()), loggedIds);
        assertNull(MDC.get("jobId"));
        assertEquals(JobStatus.CONCLUIDO, service.find(job.id()).orElseThrow().status());
        try (var leftovers = Files.list(root.resolve("outputs/jobs"))) {
            assertEquals(0, leftovers.count());
        }
    }

    @Test
    void listensOnlyOnLoopbackAndHasNoLegacyJobEndpoints() throws Exception {
        assertEquals("127.0.0.1", environment.getProperty("server.address"));
        mvc.perform(post("/api/jobs/train")).andExpect(status().isNotFound());
        mvc.perform(post("/api/jobs/generate")).andExpect(status().isNotFound());
    }

    @Test
    void interruptedJobReturnsToQueue() {
        VideoJob job = service.submit("k", roteiro);
        repository.update(job.iniciar(), JobStatus.PENDENTE);

        worker((s, out) -> { }).requeueInterrupted();

        VideoJob result = service.find(job.id()).orElseThrow();
        assertEquals(JobStatus.PENDENTE, result.status());
        assertEquals("INTERROMPIDO", result.erroCodigo());
    }

    private static void write(Path out) {
        try {
            Files.writeString(out, "mp4");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
