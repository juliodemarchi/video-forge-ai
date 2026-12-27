# ARPEM — Relatório Geral de Engenharia e Portfólio (`video-forge-ai`)

## Visão Geral do Produto
O **video-forge-ai** (VideoForge) é um estúdio de criação e edição de vídeos curtos (formato *Shorts*, 9:16 / 4:5) a partir de roteiros e prompts, combinando orquestração web, inferência local em Python e composição determinística de mídia via FFmpeg.

## Estado Atual do Repositório
- **Repositório:** `juliodemarchi/video-forge-ai`
- **Branch principal:** `main` (sincronizada com `origin/main`)
- **Commit de referência:** `42015f2` (merge de `feat/async-job-pipeline` a partir de `f0561ce`; branch de feature removida local e remotamente)
- **Identidade Git:** `juliodemarchi <juliodemarc@gmail.com>`

## Stack e Componentes Principais
- **Backend e API (`backend-spring`):** Java 21, Spring Boot 3.4.0 (`com.studio.videoforge`), porta `8080`.
  - Controllers: `VideoArtifactController`, `VideoJobsApiController`.
  - Services: `VideoArtifactService`, `VideoJobService`; `VideoJobWorker` executa a fila e `PythonVideoRenderer` chama o Python.
  - Contrato: `Roteiro`, `Cena` e `Visual` (pacote `roteiro`); DTO `VideoInfo`.
- **Render (`ml-engine-python`):** `render_job.py`, com Pillow e FFmpeg.
- **Motor ML (`ml-engine-python`), fora da API:** `generate_video.py`, `train_video_model.py`, protótipo `TinyTextToLatentNet`, manifestos `dataset.jsonl` e checkpoints `.pt`.
- **Mídia e Renderização:** FFmpeg (`libx264`, `yuv420p` e `-movflags +faststart`). O vídeo ainda é mudo: áudio e legendas são a etapa 2.3.
- **Testes:** suíte JUnit 5 com MockMvc e, nos jobs, `@SpringBootTest` com Postgres embutido. Roda no GitHub Actions.

## Segurança e Invariantes Já Estabelecidas
- **Defesa contra *path traversal*:** normalização canônica (`Path.normalize()`), verificação de contenção (`startsWith(baseDir)`), recusa de *symlinks* (`NOFOLLOW_LINKS`) e rejeição de caracteres inválidos/separadores fora do contrato.
- **Respostas de erro padronizadas:** contratos REST via `ResponseEntity` sem exposição de *stack traces* internos.

## Histórico de Atualizações
| Data | Referência | Resumo |
| :--- | :--- | :--- |
| 2026-11-29 | `f0561ce` | Correção de timeout, prompt com hífen e tratamento de erros no service. |
| 2026-12-22 | Auditoria local | Mapeamento inicial da estrutura e validação de 11 testes Maven (`BUILD SUCCESS`). |
| 2026-12-26 | `42015f2` | Merge de `feat/async-job-pipeline` na `main` com expansão da suíte de testes (+5 arquivos). |
| 2026-12-26 | Governança | Migração da documentação ARPEM do Google Drive para `docs/` no GitHub. |
