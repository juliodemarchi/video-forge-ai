package com.studio.videoforge.job;

import com.studio.videoforge.roteiro.Roteiro;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Job de geracao. Toda mudanca de estado passa pelos metodos abaixo, que devolvem uma nova versao. */
public record VideoJob(
        UUID id,
        UUID ownerId,
        String idempotencyKey,
        Roteiro roteiro,
        JobStatus status,
        int tentativas,
        Instant proximaTentativaEm,
        String erroCodigo,
        Instant criadoEm
) {
    static final int MAX_TENTATIVAS = 3;
    private static final Duration ESPERA_INICIAL = Duration.ofSeconds(10);

    public static VideoJob novo(UUID ownerId, String idempotencyKey, Roteiro roteiro, Instant agora) {
        return new VideoJob(UUID.randomUUID(), ownerId, idempotencyKey, roteiro,
                JobStatus.PENDENTE, 0, agora, null, agora);
    }

    public VideoJob iniciar() {
        exigir(JobStatus.PENDENTE);
        return com(JobStatus.EXECUTANDO, tentativas + 1, proximaTentativaEm, null);
    }

    public VideoJob concluir() {
        exigir(JobStatus.EXECUTANDO);
        return com(JobStatus.CONCLUIDO, tentativas, proximaTentativaEm, null);
    }

    /** Falha transitoria volta para a fila com espera crescente, ate {@link #MAX_TENTATIVAS}. */
    public VideoJob falhar(String codigo, boolean transitoria, Instant agora) {
        exigir(JobStatus.EXECUTANDO);
        if (transitoria && tentativas < MAX_TENTATIVAS) {
            Duration espera = ESPERA_INICIAL.multipliedBy(1L << (tentativas - 1));
            return com(JobStatus.PENDENTE, tentativas, agora.plus(espera), codigo);
        }
        return com(JobStatus.FALHOU, tentativas, proximaTentativaEm, codigo);
    }

    public String filename() {
        return id + ".mp4";
    }

    private void exigir(JobStatus esperado) {
        if (status != esperado) {
            throw new IllegalStateException("Transicao invalida: job " + id + " esta em " + status);
        }
    }

    private VideoJob com(JobStatus novoStatus, int novasTentativas, Instant proxima, String erro) {
        return new VideoJob(id, ownerId, idempotencyKey, roteiro, novoStatus, novasTentativas, proxima, erro, criadoEm);
    }
}
