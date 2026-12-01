package com.example.Splitfy.catalog.ia;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.*;

/** Adaptador temporario: reaproveita os registros locais sem mudar os modulos de artista/album. */
@Component
public class LocalCatalogoImportResolver implements CatalogoImportResolver {
    private final JdbcTemplate jdbc;
    public LocalCatalogoImportResolver(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private Long referencia(String tipo, String externo) {
        var ids = jdbc.queryForList("SELECT r.id_local FROM catalogo_importacao_referencia r JOIN "
                + (tipo.equals("ALBUM") ? "album" : "artista")
                + " t ON t.id=r.id_local WHERE r.tipo=? AND r.fonte='MUSICBRAINZ' AND r.id_externo=?", Long.class, tipo, externo);
        return ids.isEmpty() ? null : ids.getFirst();
    }
    @Override public Long artistaLocal(CatalogoExternoClient.AlbumExterno album) {
        Long ref = referencia("ARTISTA", album.artistaId());
        if (ref != null) return ref;
        var ids = jdbc.query("SELECT id,nome FROM artista ORDER BY id", (rs, row) ->
                Map.entry(rs.getLong("id"), rs.getString("nome")));
        var matches = ids.stream().filter(e -> TextoCatalogo.normalizar(e.getValue()).equals(TextoCatalogo.normalizar(album.artista()))).toList();
        if (matches.size() > 1) throw new CatalogoIaException(409, "CATALOGO_AMBIGUO", "Mais de um artista local corresponde ao nome. Revise o catalogo.");
        return matches.isEmpty() ? null : matches.getFirst().getKey();
    }
    @Override public Long albumLocal(CatalogoExternoClient.AlbumExterno album) {
        Long ref = referencia("ALBUM", album.idExterno());
        if (ref != null) return ref;
        Long artista = artistaLocal(album);
        if (artista == null) return null;
        var matches = jdbc.query("SELECT id,titulo FROM album WHERE artista_id=? ORDER BY id", (rs, row) ->
                Map.entry(rs.getLong("id"), rs.getString("titulo")), artista).stream()
                .filter(e -> TextoCatalogo.normalizar(e.getValue()).equals(TextoCatalogo.normalizar(album.titulo()))).toList();
        if (matches.size() > 1) throw new CatalogoIaException(409, "CATALOGO_AMBIGUO", "Mais de um album local corresponde ao titulo. Revise o catalogo.");
        return matches.isEmpty() ? null : matches.getFirst().getKey();
    }
    @Override public long resolverOuCriar(CatalogoExternoClient.AlbumExterno album) {
        Long artista = artistaLocal(album);
        if (artista == null) artista = JdbcIds.inserir(jdbc, "INSERT INTO artista(nome) VALUES (?)", album.artista());
        salvarReferencia("ARTISTA", album.artistaId(), artista);
        Long id = albumLocal(album);
        if (id == null) id = JdbcIds.inserir(jdbc, "INSERT INTO album(titulo,ano_lancamento,capa_url,artista_id) VALUES (?,?,?,?)",
                album.titulo(), album.ano(), album.capaUrl(), artista);
        salvarReferencia("ALBUM", album.idExterno(), id);
        return id;
    }
    private void salvarReferencia(String tipo, String externo, long local) {
        // Chamado sob o lock de importacao; substitui mapeamento caso o registro local tenha sido removido.
        jdbc.update("DELETE FROM catalogo_importacao_referencia WHERE tipo=? AND fonte='MUSICBRAINZ' AND id_externo=?", tipo, externo);
        jdbc.update("INSERT INTO catalogo_importacao_referencia(tipo,fonte,id_externo,id_local) VALUES (?,'MUSICBRAINZ',?,?)", tipo, externo, local);
    }
}
