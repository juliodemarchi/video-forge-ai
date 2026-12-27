package com.studio.videoforge.job;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.videoforge.roteiro.Roteiro;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@Profile("jobs")
public class VideoJobRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public VideoJobRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Devolve {@code false} se o dono ja usou essa chave de idempotencia. */
    public boolean insertIfAbsent(VideoJob job) {
        return jdbc.sql("""
                INSERT INTO video_job (id, owner_id, idempotency_key, roteiro, status, tentativas,
                                       proxima_tentativa_em, erro_codigo, criado_em)
                VALUES (:id, :owner, :key, CAST(:roteiro AS jsonb), :status, :tentativas, :proxima, :erro, :criado)
                ON CONFLICT (owner_id, idempotency_key) DO NOTHING
                """)
                .param("id", job.id())
                .param("owner", job.ownerId())
                .param("key", job.idempotencyKey())
                .param("roteiro", toJson(job.roteiro()))
                .param("status", job.status().name())
                .param("tentativas", job.tentativas())
                .param("proxima", utc(job.proximaTentativaEm()))
                .param("erro", job.erroCodigo())
                .param("criado", utc(job.criadoEm()))
                .update() == 1;
    }

    /** So grava se o job ainda estiver no estado {@code anterior}; caso contrario devolve {@code false}. */
    public boolean update(VideoJob job, JobStatus anterior) {
        return jdbc.sql("""
                UPDATE video_job
                   SET status = :status, tentativas = :tentativas,
                       proxima_tentativa_em = :proxima, erro_codigo = :erro
                 WHERE id = :id AND status = :anterior
                """)
                .param("status", job.status().name())
                .param("tentativas", job.tentativas())
                .param("proxima", utc(job.proximaTentativaEm()))
                .param("erro", job.erroCodigo())
                .param("id", job.id())
                .param("anterior", anterior.name())
                .update() == 1;
    }

    public Optional<VideoJob> findByIdAndOwner(UUID id, UUID ownerId) {
        return jdbc.sql("SELECT * FROM video_job WHERE id = :id AND owner_id = :owner")
                .param("id", id).param("owner", ownerId).query(this::map).optional();
    }

    public Optional<VideoJob> findByKey(UUID ownerId, String key) {
        return jdbc.sql("SELECT * FROM video_job WHERE owner_id = :owner AND idempotency_key = :key")
                .param("owner", ownerId).param("key", key).query(this::map).optional();
    }

    public Optional<VideoJob> findNextReady(Instant agora) {
        return jdbc.sql("""
                SELECT * FROM video_job
                 WHERE status = 'PENDENTE' AND proxima_tentativa_em <= :agora
                 ORDER BY criado_em LIMIT 1
                """)
                .param("agora", utc(agora)).query(this::map).optional();
    }

    public List<VideoJob> findRunning() {
        return jdbc.sql("SELECT * FROM video_job WHERE status = 'EXECUTANDO'").query(this::map).list();
    }

    public int countActive() {
        return jdbc.sql("SELECT count(*) FROM video_job WHERE status IN ('PENDENTE', 'EXECUTANDO')")
                .query(Integer.class).single();
    }

    private VideoJob map(ResultSet rs, int row) throws SQLException {
        return new VideoJob(
                rs.getObject("id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("idempotency_key"),
                fromJson(rs.getString("roteiro")),
                JobStatus.valueOf(rs.getString("status")),
                rs.getInt("tentativas"),
                rs.getObject("proxima_tentativa_em", OffsetDateTime.class).toInstant(),
                rs.getString("erro_codigo"),
                rs.getObject("criado_em", OffsetDateTime.class).toInstant());
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private String toJson(Roteiro roteiro) {
        try {
            return json.writeValueAsString(roteiro);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao serializar o job", e);
        }
    }

    private Roteiro fromJson(String text) {
        try {
            return json.readValue(text, Roteiro.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Roteiro invalido no banco", e);
        }
    }
}
