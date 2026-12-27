# ADR 0001 — Pipeline Assíncrono de Vídeos e Defesa Canônica de Artefatos

- **Status:** Aceita (em evolução)
- **Data:** 2026-12-26
- **Contexto:** `video-forge-ai` (`com.studio.videoforge`)

## Decisão
1. Separar controle HTTP (Spring Boot) do processamento pesado (`ml-engine-python` + `FFmpeg` com `-movflags +faststart`; travar a duração ao áudio fica para a etapa 2.3).
2. Evoluir o contrato de prompt simples para JSON multi-cena + TTS + legendas `.srt`/`.ass`.
3. Manter defesa canônica obrigatória em `VideoArtifactService` (`Path.normalize()` + `startsWith(baseDir)`).
4. Centralizar governança e ADRs em `docs/` no GitHub.

## Visão por nível

### Sênior — decisão, trade-offs e riscos
- **Fila em uma tabela do Postgres**, com um único worker: há uma GPU de 6 GB, e um broker seria mais uma peça para operar. Custo: só pode haver uma instância da aplicação por banco.
- **Quatro estados** (`PENDENTE`, `EXECUTANDO`, `CONCLUIDO`, `FALHOU`): etapas internas do render são progresso, não regra de negócio.
- **`FALHOU` + `erro_codigo` no lugar de DLQ:** a própria tabela guarda o que falhou e por quê.
- **API só em `127.0.0.1` enquanto não houver login.** Risco em aberto: `GET /api/videos` lista os vídeos de todos os donos e precisa mudar antes do link público.
- **Critérios de aceite:** a mesma `Idempotency-Key` nunca cria dois jobs; um job interrompido volta para a fila; um vídeo incompleto nunca é publicado.

### Júnior — casos de teste e checklist
- [x] Mesma chave e mesmo conteúdo; mesma chave e outro conteúdo; chamadas simultâneas.
- [x] Fila cheia, job de outro dono e id inexistente.
- [x] Falha transitória, falha permanente e job interrompido.
- [x] Nome com `../`, byte nulo e link simbólico.

### Pleno — implementação e evidências
- Invariantes do job: `VideoJob` e `VideoJobTest`.
- Fila, idempotência e isolamento por dono: `VideoJobIntegrationTest`.
- Caminhos e links simbólicos: `VideoArtifactServiceTest`.
- Limitações: vídeos não são apagados automaticamente, e `POST /api/videos/generate` ainda roda fora da fila.
