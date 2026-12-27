# ADR 0003 — Render Multi-cena

- **Status:** Aceita
- **Data:** 2026-12-26
- **Contexto:** transformar um roteiro (ADR 0002) em um MP4 vertical, em um PC com cerca de 6 GB de RAM.

## Decisão
1. O Java valida o roteiro, resolve cada `assetId` e grava um **plano de cenas** em JSON. O Python só lê o plano e renderiza.
2. `render_job.py` desenha os quadros com Pillow e os envia direto para um único FFmpeg.
3. Saída fixa: 720×1280, 30 fps, H.264, sem áudio até a etapa 2.3.
4. As imagens ficam em `data/assets/<assetId>.jpg|.jpeg|.png`, fora do Git.
5. `POST /api/videos/generate` foi removido: toda geração passa pela fila.

## Visão por nível

### Sênior — decisão, trade-offs e riscos
- **Pillow no lugar dos filtros `zoompan` e `drawtext`:** o texto do usuário nunca vira sintaxe do FFmpeg. Custo: mais uso de CPU.
- **Um FFmpeg só, sem arquivos por cena:** não há etapa de concatenação nem quadros em disco.
- **Sem GPU:** o render não importa PyTorch, então a placa fica livre.
- **Direitos de uso:** o catálogo é local, e cabe a quem publica verificar a licença de cada imagem.
- **Critérios de aceite:** todas as cenas na ordem e com a duração pedida; imagem inválida nunca derruba o worker.

### Júnior — casos de teste e checklist
- [x] JPG e PNG, imagem horizontal e vertical, cena só com cor.
- [x] Acentos, aspas, `%`, `:` e palavra maior que a linha.
- [x] Arquivo que não é imagem, formato não aceito, imagem com mais de 40 megapixels e imagem ausente.
- [x] Falta de memória tem nova tentativa; imagem inválida, não.

### Pleno — implementação e evidências
- Render: `render_job.py` e `test_render_job.py`, que gera e inspeciona um MP4 real no CI.
- Integração com o Java: `PythonVideoRenderer`, `AssetCatalog` e `PythonVideoRendererTest`.
- Medição no PC de desenvolvimento: 60 s de vídeo com 10 imagens em cerca de 20 s. O timeout é de 300 s.
- Limitações: imagens fora de 9:16 são cortadas nas bordas, o overlay tem posição fixa e pode cobrir parte da imagem, emojis não são desenhados e a duração das cenas narradas é estimada.
