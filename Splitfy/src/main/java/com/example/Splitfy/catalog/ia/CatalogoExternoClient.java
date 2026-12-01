package com.example.Splitfy.catalog.ia;

import java.util.List;

/** Ponto de integracao substituivel pelo cliente de catalogo da equipe. IDs sao MBIDs. */
public interface CatalogoExternoClient {
    record Faixa(String idExterno, String titulo, Integer numero, Integer duracaoMs, List<String> tags) {}
    record AlbumExterno(String idExterno, String titulo, Integer ano, String artistaId,
                        String artista, String capaUrl, List<String> tags, List<Faixa> faixas) {}
    List<String> listarAlbuns(String artistaId);
    AlbumExterno obterAlbumComFaixas(String albumId);
}
