# ADR 0001 — Pipeline Assíncrono de Vídeos e Defesa Canônica de Artefatos

- **Status:** Aceita (em evolução)
- **Data:** 2026-12-26
- **Contexto:** `video-forge-ai` (`com.studio.videoforge`)

## Decisão
1. Separar controle HTTP (Spring Boot) do processamento pesado (`ml-engine-python` + `FFmpeg` com `-t` travado à duração do áudio e `-movflags +faststart`).
2. Evoluir o contrato de prompt simples para JSON multi-cena + TTS + legendas `.srt`/`.ass`.
3. Manter defesa canônica obrigatória em `VideoArtifactService` (`Path.normalize()` + `startsWith(baseDir)`).
4. Centralizar governança e ADRs em `docs/` no GitHub.
