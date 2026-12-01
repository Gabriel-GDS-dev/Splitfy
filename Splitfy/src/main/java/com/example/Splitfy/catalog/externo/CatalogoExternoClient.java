package com.example.Splitfy.catalog.externo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Fonte de metadados (artistas, álbuns e faixas) usada pela importação automática.
 * A implementação padrão é o {@link MusicBrainzClient}; outra fonte pode ser trocada sem mexer nos services.
 * Falhas de rede viram {@code CatalogoExternoException} (503) e ids inexistentes viram 404.
 */
public interface CatalogoExternoClient {

    /** Nome gravado em {@code fonte_externa} (ex.: MUSICBRAINZ). */
    String fonte();

    List<ArtistaExterno> buscarArtistas(String consulta);

    /** Álbuns de estúdio do artista, do mais antigo para o mais novo. */
    List<AlbumExterno> listarAlbuns(String idArtista);

    /** Álbum com as faixas de uma edição escolhida (a oficial mais antiga). */
    AlbumComFaixas obterAlbumComFaixas(String idAlbum);

    @Schema(description = "Artista encontrado no catálogo externo")
    record ArtistaExterno(
            @Schema(example = "MUSICBRAINZ") String fonte,
            @Schema(example = "a74b1b7f-71a5-4011-9441-d0b5e4122711") String idExterno,
            @Schema(example = "Radiohead") String nome,
            @Schema(description = "Código do país na fonte", example = "GB") String pais,
            @Schema(description = "Texto que diferencia homônimos", example = "English rock band") String desambiguacao,
            @Schema(description = "Início da carreira como veio da fonte (ano ou data)", example = "1991") String inicio) {
    }

    @Schema(description = "Álbum encontrado no catálogo externo")
    record AlbumExterno(
            @Schema(example = "MUSICBRAINZ") String fonte,
            @Schema(example = "b1392450-e666-3926-a536-22c65f834433") String idExterno,
            @Schema(example = "OK Computer") String titulo,
            @Schema(example = "1997") Integer ano,
            @Schema(example = "https://coverartarchive.org/release-group/b1392450-e666-3926-a536-22c65f834433/front") String capaUrl,
            @Schema(example = "a74b1b7f-71a5-4011-9441-d0b5e4122711") String artistaIdExterno,
            @Schema(example = "Radiohead") String artistaNome) {
    }

    @Schema(description = "Faixa de uma edição do álbum")
    record FaixaExterna(
            @Schema(description = "Número do disco (1 para álbuns simples)", example = "1") int disco,
            @Schema(description = "Posição da faixa no disco", example = "1") int numero,
            @Schema(example = "Airbag") String titulo,
            @Schema(description = "Duração em milissegundos; nula se a fonte não informar", example = "284000") Integer duracaoMs,
            @Schema(description = "Id da gravação na fonte (estável entre edições)", example = "6c9ff8c5-e6a8-4a4c-a6a4-4f6e2d5e9d1a") String idExterno) {
    }

    record AlbumComFaixas(AlbumExterno album, ArtistaExterno artista, String idEdicao, List<FaixaExterna> faixas) {
    }
}
