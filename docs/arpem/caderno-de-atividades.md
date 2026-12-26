# ARPEM — Caderno de Atividades e Checklist de Engenharia

## Checklist de Auditoria (6 Blocos)

### 1. Engenharia de Software (Fundamentos)
- [x] Versionamento limpo com Conventional Commits (`feat`, `test`, `docs`, `chore`).
- [x] Testes unitários e de contrato HTTP (`JUnit 5` + `@WebMvcTest`).
- [ ] Pipeline CI/CD no GitHub Actions (Maven test + lint Python).
- [ ] Observabilidade estruturada (`correlationId` / `jobId` nos logs e métricas básicas).

### 2. Arquitetura de Sistemas (System Design)
- [ ] `VideoSequenceAllocator` isolado fora da JVM (lock em arquivo ou sequência transacional).
- [ ] `Idempotency-Key` no `POST /api/videos/generate`.
- [ ] Fila assíncrona com máquina de estados explícita, *retry* com *backoff* e DLQ.
- [ ] Orquestração multi-cena via JSON (texto, overlay, duração e mídia por cena).

### 3. Domain-Driven Design (DDD)
- [ ] Linguagem Ubíqua consolidada entre `Job`, `Cena`, `Artefato` e `Owner`.
- [ ] Transições de estado do job protegidas dentro da entidade/agregado.

### 4. Redes e Segurança (Networking & AppSec)
- [x] Proteção contra *path traversal* com validação canônica em `VideoArtifactService`.
- [ ] Autenticação e autorização (JWT/OIDC ou contas convite) antes da abertura do link público.
- [ ] Isolamento por dono (`ownerId` / anti-IDOR) para acesso aos vídeos gerados.
- [ ] `.env.example` documentado e zero segredos versionados.

### 5. Armazenamento e Nuvem (AWS / Deploy)
- [ ] `docker-compose.yml` reproduzível (API + worker + dependências).
- [ ] Storage de objetos desacoplado (ex.: S3 com política de *Lifecycle* para temporários).

### 6. Filtro Final de Maturidade
- [x] Combate ao *overengineering*: não replicar animação 3D completa no MVP web.
- [x] ADRs iniciadas em `docs/adr/`.
- [ ] README principal atualizado com diagrama de arquitetura e instruções de execução.

## Diário de Atividades
- **Concluído:** Merge `42015f2` na `main`; remoção da branch `feat/async-job-pipeline`; validação do e-mail `juliodemarc@gmail.com` no Git; ativação de *Private contributions* no GitHub; consolidação do quiz de Spring Boot / REST.
- **Em andamento:** Migração da governança ARPEM para `docs/arpem/` e desenho da interface `VideoSequenceAllocator`.
- **Próximo foco técnico:** Implementar `VideoSequenceAllocator` + `Idempotency-Key` + desenho de `ownerId` para o link compartilhável.
