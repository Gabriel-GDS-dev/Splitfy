ALTER TABLE perfil
    ADD COLUMN permite_personalizacao BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE resumo_usuario (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuario(id),
    periodo VARCHAR(7) NOT NULL,
    numeros TEXT NOT NULL,
    texto TEXT NOT NULL,
    gerado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_resumo_usuario_periodo UNIQUE (usuario_id, periodo)
);
