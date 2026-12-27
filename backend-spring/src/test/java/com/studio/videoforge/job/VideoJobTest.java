package com.studio.videoforge.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.studio.videoforge.roteiro.Cena;
import com.studio.videoforge.roteiro.Roteiro;
import com.studio.videoforge.roteiro.Visual;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VideoJobTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private final VideoJob novo =
            VideoJob.novo(UUID.randomUUID(), "k", new Roteiro(1, "Gato", List.of(new Cena("Oi.", null, null, new Visual.Cor("#000000")))), T0);

    @Test
    void transientFailureRetriesWithBackoffThenFails() {
        VideoJob first = novo.iniciar().falhar("X", true, T0);
        assertEquals(JobStatus.PENDENTE, first.status());
        assertEquals(T0.plusSeconds(10), first.proximaTentativaEm());

        VideoJob second = first.iniciar().falhar("X", true, T0);
        assertEquals(T0.plusSeconds(20), second.proximaTentativaEm());

        VideoJob third = second.iniciar().falhar("X", true, T0);
        assertEquals(JobStatus.FALHOU, third.status());
        assertEquals(3, third.tentativas());
    }

    @Test
    void permanentFailureDoesNotRetry() {
        assertEquals(JobStatus.FALHOU, novo.iniciar().falhar("X", false, T0).status());
    }

    @Test
    void rejectsInvalidTransitions() {
        assertThrows(IllegalStateException.class, novo::concluir);
        assertThrows(IllegalStateException.class, () -> novo.iniciar().iniciar());
        assertThrows(IllegalStateException.class, () -> novo.iniciar().concluir().falhar("X", true, T0));
    }
}
