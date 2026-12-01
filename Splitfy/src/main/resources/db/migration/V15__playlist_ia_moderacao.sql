-- Victor: playlist gerada por IA e moderação do texto público da playlist.
-- A avaliação (V9) não tem texto livre, então a moderação foi aplicada ao nome/descrição da playlist.
ALTER TABLE playlist ADD COLUMN gerada_por_ia BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE playlist ADD COLUMN moderacao_status VARCHAR(12) NOT NULL DEFAULT 'APROVADA';
ALTER TABLE playlist ADD CONSTRAINT ck_playlist_moderacao_status
    CHECK (moderacao_status IN ('APROVADA', 'EM_REVISAO'));
