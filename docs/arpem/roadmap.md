# ARPEM — Roadmap de Evolução e Changelog Vivo

## Fases do Projeto

### Fase 1 — Base, Segurança Local e Testes (Concluída)
- [x] Estrutura Spring Boot 3.4.0 / Java 21 + `ml-engine-python`.
- [x] Validação canônica de caminhos contra *path traversal* em `VideoArtifactService`.
- [x] Validação local de renderização FFmpeg (`libx264`, `yuv420p`, `+faststart`).
- [x] Merge `42015f2` na `main` com expansão da suíte de testes.

### Fase 2 — Concorrência, Idempotência e Resiliência (Próxima)
- [x] Extrair interface `VideoSequenceAllocator` com fallback local e lock em arquivo.
- [x] `Idempotency-Key` em `POST /api/videos/jobs` (o `POST /api/videos/generate` síncrono segue sem ela).
- [x] Estruturar máquina de estados do job (`PENDENTE` → `EXECUTANDO` → `CONCLUIDO` / `FALHOU`), persistida em Postgres.
- [x] Separar erros transitórios (*retry* com *backoff*) de permanentes (`FALHOU` + `erro_codigo` no lugar de DLQ).

### Fase 3 — Pipeline de Short e Link Compartilhável
- [x] Contrato JSON multi-cena (roteiro, *overlays* e durações), na ADR 0002.
- [ ] Render multi-cena vertical a partir do roteiro.
- [ ] Integrar TTS com *timestamps* e geração de legendas (`.srt`/`.ass`) na composição FFmpeg.
- [ ] Implementar autenticação e `ownerId` em jobs/vídeos (anti-IDOR).
- [ ] Publicar demo com HTTPS, *rate limit* e armazenamento desacoplado.

### Fase 4 — Acabamento de Portfólio (Ótica Pleno)
- [x] GitHub Actions (testes Java + lint Python).
- [ ] `docker-compose.yml` e `.env.example`.
- [ ] ADRs atualizadas cobrindo *trade-offs* de custo, fila, armazenamento e renderização.

## Changelog Vivo
- **2026-12-26:** Documentação migrada do Google Drive para `docs/arpem/` e `docs/adr/`.
- **2026-12-26:** Merge `42015f2` (`feat/async-job-pipeline` → `main`) concluído e branch removida.
- **2026-12-22:** Auditoria inicial do repositório em `f0561ce` e validação de 11 testes Maven.
