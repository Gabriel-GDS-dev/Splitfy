package com.example.Splitfy.catalog.externo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Álbum do catálogo externo com as faixas da edição escolhida (a oficial mais antiga)")
public record AlbumComFaixasResponse(
        AlbumExternoResponse album,
        @Schema(description = "Artista principal do álbum; pode ser nulo se a fonte não informar") ArtistaExternoResponse artista,
        @Schema(description = "Id da edição (release) usada para listar as faixas", example = "6e6b2a2d-0e4c-4b8e-8c0c-1b6e0c7d6c1e") String idEdicao,
        @Schema(example = "12") int totalFaixas,
        List<CatalogoExternoClient.FaixaExterna> faixas) {
}
