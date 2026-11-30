package com.example.Splitfy.catalog.externo;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Álbum do catálogo externo, marcado com a situação no catálogo local")
public record AlbumExternoResponse(
        @Schema(example = "MUSICBRAINZ") String fonte,
        @Schema(example = "b1392450-e666-3926-a536-22c65f834433") String idExterno,
        @Schema(example = "OK Computer") String titulo,
        @Schema(example = "1997") Integer ano,
        @Schema(description = "Capa por link (Cover Art Archive); o front usa a arte padrão se não carregar",
                example = "https://coverartarchive.org/release-group/b1392450-e666-3926-a536-22c65f834433/front") String capaUrl,
        @Schema(example = "a74b1b7f-71a5-4011-9441-d0b5e4122711") String artistaIdExterno,
        @Schema(example = "Radiohead") String artistaNome,
        @Schema(example = "false") boolean jaCadastrado,
        @Schema(description = "Id do álbum no Splitfy quando jaCadastrado", example = "null") Long idLocal) {
}
