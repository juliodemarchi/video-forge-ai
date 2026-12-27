# video-forge-ai

Sistema híbrido de **Text-to-Video** combinando **Java 21 + Spring Boot 3.4** (orquestração REST e `ProcessBuilder`) e **Python** (treino/inferência com PyTorch e síntese de vídeo via `FFmpeg`), com servidor de dataset em Linux (`SSH` / `rsync`).

## Jobs de geração (profile `jobs`)

Sem o profile, a API sobe sem banco. Com ele, os vídeos entram em uma fila salva no Postgres, processada um job por vez.

```bash
docker compose up -d
cd backend-spring
mvn spring-boot:run -Dspring-boot.run.profiles=jobs
```

Para usar outro Postgres, defina `DB_URL`, `DB_USER` e `DB_PASSWORD`.

```bash
curl -i -X POST localhost:8080/api/videos/jobs \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: teste-1' \
  -d '{"prompt":"rapaz andando na cidade"}'
curl localhost:8080/api/videos/jobs/<id>
```

- Estados: `PENDENTE` → `EXECUTANDO` → `CONCLUIDO` ou `FALHOU`. Falhas transitórias têm até 3 tentativas.
- Repetir a mesma `Idempotency-Key` devolve o mesmo job; com outro conteúdo, a resposta é 422.
- Rode apenas uma instância da aplicação por banco.
- Ainda não há login, por isso a API só aceita conexões do próprio computador (`127.0.0.1`).
