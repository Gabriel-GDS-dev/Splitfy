package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.externo.ArtistaImportService;
import com.example.Splitfy.catalog.externo.AlbumImportService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

/** Integra a importação de faixas com a deduplicação do catálogo da equipe. */
@Component
public class LocalCatalogoImportResolver implements CatalogoImportResolver {
    private final ArtistaImportService artistas;
    private final AlbumImportService albuns;
    public LocalCatalogoImportResolver(ArtistaImportService artistas, AlbumImportService albuns) {
        this.artistas = artistas; this.albuns = albuns;
    }
    private com.example.Splitfy.catalog.externo.CatalogoExternoClient.ArtistaExterno artista(CatalogoExternoClient.AlbumExterno a) {
        return new com.example.Splitfy.catalog.externo.CatalogoExternoClient.ArtistaExterno("MUSICBRAINZ", a.artistaId(), a.artista(), null, null, null);
    }
    private com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumExterno album(CatalogoExternoClient.AlbumExterno a) {
        return new com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumExterno("MUSICBRAINZ", a.idExterno(), a.titulo(), a.ano(), a.capaUrl(), a.artistaId(), a.artista());
    }
    private Artista encontrarArtista(CatalogoExternoClient.AlbumExterno a) {
        return artistas.encontrarExistentes(List.of(artista(a))).get(a.artistaId());
    }
    @Override public Long artistaLocal(CatalogoExternoClient.AlbumExterno a) {
        Artista local = encontrarArtista(a); return local == null ? null : local.getId();
    }
    @Override public Long albumLocal(CatalogoExternoClient.AlbumExterno a) {
        var local = albuns.encontrarExistentes(List.of(album(a)), encontrarArtista(a)).get(a.idExterno());
        return local == null ? null : local.getId();
    }
    @Override @Transactional public long resolverOuCriar(CatalogoExternoClient.AlbumExterno a) {
        return albuns.resolverOuCriar(album(a), artistas.resolverOuCriar(artista(a))).getId();
    }
}
