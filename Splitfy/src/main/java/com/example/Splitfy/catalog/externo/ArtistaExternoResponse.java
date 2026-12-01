package com.example.Splitfy.catalog.externo;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Artista do catálogo externo, marcado com a situação no catálogo local")
public record ArtistaExternoResponse(
        @Schema(example = "MUSICBRAINZ") String fonte,
        @Schema(example = "a74b1b7f-71a5-4011-9441-d0b5e4122711") String idExterno,
        @Schema(example = "Radiohead") String nome,
        @Schema(example = "GB") String pais,
        @Schema(example = "English rock band") String desambiguacao,
        @Schema(example = "1991") String inicio,
        @Schema(description = "true se já existe no Splitfy (pelo id externo ou, em cadastros manuais, pelo nome)", example = "true") boolean jaCadastrado,
        @Schema(description = "Id do artista no Splitfy quando jaCadastrado", example = "12") Long idLocal) {
}
