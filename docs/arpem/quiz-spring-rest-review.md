# Revisão do Quiz — Backend Spring Boot e Endpoints REST

1. **Qual é o papel de `static/index.html` na arquitetura Java 21 / Spring Boot 3.4.0 (`com.studio.videoforge`) na porta `8080`?**
   - **Resposta:** Servir a interface estática inicial do estúdio diretamente pela aplicação na porta `8080`.

2. **Por que a rota `GET /api/videos/{filename:.+}` utiliza o modificador `:.+` no path variable?**
   - **Resposta:** Para evitar que o mapeamento trunque ou descarte a extensão do arquivo após o ponto.

3. **Em um teste JUnit 5 de `VideoArtifactService`, qual combinação comprova defesa eficaz contra *path traversal*?**
   - **Resposta:** Rejeitar entradas como `../config.yml` via normalização + `startsWith(baseDir)` e confirmar que nenhum arquivo fora do diretório é lido.

4. **Qual é o principal benefício de padronizar erros em `ResponseEntity` (via DTO e handler centralizado) nos endpoints `/api/videos/*`?**
   - **Resposta:** Garantir status HTTP coerentes e JSON previsível sem expor *stack traces* internos.

5. **Ao testar `VideoArtifactController` com JUnit 5, qual cenário de borda exige atenção especial entre caracteres inválidos e *path traversal*?**
   - **Resposta:** Entradas com barras invertidas, bytes nulos ou nomes ocultos que passam no regex inicial mas falham na verificação canônica do serviço.
