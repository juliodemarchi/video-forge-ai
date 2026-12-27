-- Jobs antigos guardam um prompt, que o novo contrato nao le. Ficam arquivados em vez de apagados.
ALTER TABLE video_job RENAME TO video_job_prompt;
DROP INDEX video_job_ativos;

CREATE TABLE video_job (
    id                   uuid PRIMARY KEY,
    owner_id             uuid         NOT NULL,
    idempotency_key      varchar(100) NOT NULL,
    roteiro              jsonb        NOT NULL,
    status               varchar(20)  NOT NULL
        CHECK (status IN ('PENDENTE', 'EXECUTANDO', 'CONCLUIDO', 'FALHOU')),
    tentativas           int          NOT NULL,
    proxima_tentativa_em timestamptz  NOT NULL,
    erro_codigo          varchar(50),
    criado_em            timestamptz  NOT NULL,
    UNIQUE (owner_id, idempotency_key)
);

CREATE INDEX video_job_ativos ON video_job (criado_em) WHERE status IN ('PENDENTE', 'EXECUTANDO');
