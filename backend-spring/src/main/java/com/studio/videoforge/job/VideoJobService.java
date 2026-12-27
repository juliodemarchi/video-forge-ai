package com.studio.videoforge.job;

import com.studio.videoforge.render.AssetCatalog;
import com.studio.videoforge.roteiro.Roteiro;
import com.studio.videoforge.roteiro.Visual;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("jobs")
public class VideoJobService {

    /** Dono fixo ate existir login; as consultas ja filtram por dono. */
    static final UUID LOCAL_OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final int MAX_ACTIVE_JOBS = 20;

    private final VideoJobRepository repository;
    private final AssetCatalog assets;

    public VideoJobService(VideoJobRepository repository, AssetCatalog assets) {
        this.repository = repository;
        this.assets = assets;
    }

    public VideoJob submit(String idempotencyKey, Roteiro roteiro) {
        if (!idempotencyKey.matches("[\\x21-\\x7E]{1,100}")) {
            throw new IllegalArgumentException("Idempotency-Key deve ter de 1 a 100 caracteres ASCII, sem espacos.");
        }
        Optional<VideoJob> existing = repository.findByKey(LOCAL_OWNER, idempotencyKey);
        if (existing.isPresent()) {
            return sameRequest(existing.get(), roteiro);
        }
        // Depois da checagem acima: repetir um pedido funciona mesmo se a imagem ja foi apagada.
        exigirImagens(roteiro);
        if (repository.countActive() >= MAX_ACTIVE_JOBS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Fila cheia. Tente mais tarde.");
        }
        VideoJob job = VideoJob.novo(LOCAL_OWNER, idempotencyKey, roteiro, Instant.now());
        if (repository.insertIfAbsent(job)) {
            return job;
        }
        // Outra requisicao com a mesma chave venceu a corrida.
        return sameRequest(repository.findByKey(LOCAL_OWNER, idempotencyKey).orElseThrow(), roteiro);
    }

    public Optional<VideoJob> find(UUID id) {
        return repository.findByIdAndOwner(id, LOCAL_OWNER);
    }

    private void exigirImagens(Roteiro roteiro) {
        for (int i = 0; i < roteiro.cenas().size(); i++) {
            if (roteiro.cenas().get(i).visual() instanceof Visual.Imagem imagem && assets.find(imagem).isEmpty()) {
                throw new IllegalArgumentException(
                        "cenas[" + i + "].visual: imagem '" + imagem.assetId() + "' nao encontrada.");
            }
        }
    }

    private static VideoJob sameRequest(VideoJob existing, Roteiro roteiro) {
        if (!existing.roteiro().equals(roteiro)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key ja usada com outro conteudo.");
        }
        return existing;
    }
}
