package com.example.Splitfy.catalog.externo;

import com.example.Splitfy.catalog.entity.Album;
import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumComFaixas;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumExterno;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.ArtistaExterno;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Consulta o catálogo externo e marca, em cada resultado, se ele já existe no Splitfy (jaCadastrado/idLocal).
 * Não grava nada: quem grava é a importação, através de {@link ArtistaImportService} e {@link AlbumImportService}.
 */
@Service
public class CatalogoExternoService {

    private final CatalogoExternoClient client;
    private final ArtistaImportService artistaImportService;
    private final AlbumImportService albumImportService;

    public CatalogoExternoService(CatalogoExternoClient client, ArtistaImportService artistaImportService,
                                  AlbumImportService albumImportService) {
        this.client = client;
        this.artistaImportService = artistaImportService;
        this.albumImportService = albumImportService;
    }

    public List<ArtistaExternoResponse> buscarArtistas(String consulta) {
        List<ArtistaExterno> artistas = client.buscarArtistas(consulta);
        Map<String, Artista> locais = artistaImportService.encontrarExistentes(artistas);
        return artistas.stream().map(a -> artista(a, locais.get(a.idExterno()))).toList();
    }

    public List<AlbumExternoResponse> listarAlbuns(String idArtistaExterno) {
        List<AlbumExterno> albuns = client.listarAlbuns(idArtistaExterno);
        Artista artistaLocal = artistaLocal(idArtistaExterno, albuns.isEmpty() ? null : albuns.getFirst().artistaNome());
        Map<String, Album> locais = albumImportService.encontrarExistentes(albuns, artistaLocal);
        return albuns.stream().map(a -> album(a, locais.get(a.idExterno()))).toList();
    }

    public AlbumComFaixasResponse obterAlbum(String idAlbumExterno) {
        AlbumComFaixas externo = client.obterAlbumComFaixas(idAlbumExterno);
        ArtistaExterno artistaExterno = externo.artista();
        Artista artistaLocal = null;
        if (artistaExterno != null) {
            artistaLocal = artistaImportService.encontrarExistentes(List.of(artistaExterno)).get(artistaExterno.idExterno());
        }
        Album albumLocal = albumImportService.encontrarExistentes(List.of(externo.album()), artistaLocal)
                .get(externo.album().idExterno());
        return new AlbumComFaixasResponse(
                album(externo.album(), albumLocal),
                artistaExterno == null ? null : artista(artistaExterno, artistaLocal),
                externo.idEdicao(),
                externo.faixas().size(),
                externo.faixas());
    }

    private Artista artistaLocal(String idArtistaExterno, String nome) {
        ArtistaExterno chave = new ArtistaExterno(client.fonte(), idArtistaExterno, nome, null, null, null);
        return artistaImportService.encontrarExistentes(List.of(chave)).get(idArtistaExterno);
    }

    private static ArtistaExternoResponse artista(ArtistaExterno a, Artista local) {
        return new ArtistaExternoResponse(a.fonte(), a.idExterno(), a.nome(), a.pais(), a.desambiguacao(), a.inicio(),
                local != null, local == null ? null : local.getId());
    }

    private static AlbumExternoResponse album(AlbumExterno a, Album local) {
        return new AlbumExternoResponse(a.fonte(), a.idExterno(), a.titulo(), a.ano(), a.capaUrl(),
                a.artistaIdExterno(), a.artistaNome(), local != null, local == null ? null : local.getId());
    }
}
