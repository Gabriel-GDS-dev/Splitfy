CREATE TABLE ia_uso (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    recurso VARCHAR(80) NOT NULL,
    modelo VARCHAR(100) NOT NULL,
    tokens_entrada INTEGER NOT NULL DEFAULT 0 CHECK (tokens_entrada >= 0),
    tokens_saida INTEGER NOT NULL DEFAULT 0 CHECK (tokens_saida >= 0),
    sucesso BOOLEAN NOT NULL DEFAULT FALSE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_ia_uso_usuario_criado_em ON ia_uso (usuario_id, criado_em);
