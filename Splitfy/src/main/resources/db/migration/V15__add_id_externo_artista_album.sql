-- Identificador do registro em um catálogo externo (ex.: MusicBrainz) para importar sem duplicar.
-- O plano reservava V12, mas V11-V14 já estavam ocupadas no main quando esta migration foi criada.
ALTER TABLE artista ADD COLUMN fonte_externa VARCHAR(20);
ALTER TABLE artista ADD COLUMN id_externo VARCHAR(64);
ALTER TABLE artista ADD CONSTRAINT ck_artista_externo_completo
    CHECK ((fonte_externa IS NULL AND id_externo IS NULL) OR (fonte_externa IS NOT NULL AND id_externo IS NOT NULL));

ALTER TABLE album ADD COLUMN fonte_externa VARCHAR(20);
ALTER TABLE album ADD COLUMN id_externo VARCHAR(64);
ALTER TABLE album ADD CONSTRAINT ck_album_externo_completo
    CHECK ((fonte_externa IS NULL AND id_externo IS NULL) OR (fonte_externa IS NOT NULL AND id_externo IS NOT NULL));

-- Em PostgreSQL e H2, linhas com NULL não conflitam em índice único,
-- então o índice só vale de fato para registros com id externo (cadastros manuais continuam livres).
CREATE UNIQUE INDEX uk_artista_fonte_id_externo ON artista (fonte_externa, id_externo);
CREATE UNIQUE INDEX uk_album_fonte_id_externo ON album (fonte_externa, id_externo);
