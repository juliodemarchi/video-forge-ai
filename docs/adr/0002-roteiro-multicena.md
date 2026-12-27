# ADR 0002 — Roteiro Multi-cena

- **Status:** Aceita
- **Data:** 2026-12-26
- **Contexto:** o `prompt` livre não descreve cenas, e o gerador atual não desenha o que o texto pede.

## Decisão
`POST /api/videos/jobs` recebe um **roteiro** em JSON no lugar do `prompt`:

```json
{
  "versao": 1,
  "titulo": "Como fazer enxerto",
  "cenas": [
    {
      "narracao": "O enxerto une raiz forte a copa produtiva.",
      "overlay": "Raiz forte + copa produtiva",
      "visual": { "tipo": "IMAGEM", "assetId": "muda-01" }
    },
    {
      "overlay": "Resultado",
      "duracaoMs": 2000,
      "visual": { "tipo": "COR", "valor": "#1E3A2F" }
    }
  ]
}
```

| Campo | Regra |
|---|---|
| `versao` | Sempre `1` |
| `titulo` | Obrigatório, até 100 caracteres |
| `cenas` | De 1 a 10 |
| `narracao` | Até 300 caracteres; o áudio define a duração da cena |
| `overlay` | Opcional, até 80 caracteres |
| `duracaoMs` | De 500 a 10000, obrigatório só em cena sem narração e proibido nas demais |
| `visual` | `IMAGEM` com `assetId`, ou `COR` com `#RRGGBB` |
| Roteiro inteiro | Até 64 KB e 60 s estimados, a 15 caracteres de narração por segundo |

## Glossário

| Termo | Significado |
|---|---|
| **Roteiro** | Descrição completa e imutável de um vídeo |
| **Cena** | Trecho do vídeo, com um visual e, opcionalmente, narração e overlay |
| **Narração** | Texto que será falado e virará legenda |
| **Overlay** | Texto de destaque na tela, que não é falado |
| **Visual** | Fundo da cena: imagem ou cor |
| **Asset** | Imagem do catálogo local, conhecida pelo `assetId` |
| **Job** | Pedido de renderizar um roteiro, com estado e tentativas |
| **Tentativa** | Uma execução do render de um job |
| **Artefato** | MP4 publicado por um job concluído |
| **Dono** | Quem criou o job e pode consultá-lo |

## Visão por nível

### Sênior — decisão, trade-offs e riscos
- **Objeto existente é objeto válido:** as regras ficam nos construtores de `Roteiro`, `Cena` e `Visual`. Custo: se um limite diminuir no futuro, jobs antigos podem deixar de ser lidos; nesse caso, crie uma nova `versao`.
- **O cliente nunca envia caminho, URL ou opção do FFmpeg**, só `assetId`.
- **Campo desconhecido é erro:** um campo digitado errado não pode ser ignorado em silêncio.
- **Anotações do Jackson no domínio:** evitam uma camada de DTOs idêntica às classes do domínio.
- **Fora do contrato por enquanto:** voz, formato e opção de desligar legendas. Só existe uma opção de cada.
- **Critério de aceite:** toda entrada inválida responde 4xx e indica o campo, sem citar classes internas.

### Júnior — casos de teste e checklist
- [x] `assetId` com `../`, URL, extensão ou hífen inicial.
- [x] Cena com narração e duração ao mesmo tempo, ou sem nenhuma das duas.
- [x] Limites de cenas, caracteres e duração.
- [x] Byte nulo, surrogate sem par, campo desconhecido, JSON quebrado e corpo grande demais.

### Pleno — implementação e evidências
- Contrato: pacote `roteiro` e `RoteiroParserTest`.
- API e persistência: `VideoJobIntegrationTest`.
- Migração `V2__roteiro.sql`: jobs no formato antigo ficam arquivados em `video_job_prompt`.
- Limitações: o worker fica desligado até a etapa 2.2, a existência do asset ainda não é verificada, e os 60 s são uma estimativa até haver áudio.
