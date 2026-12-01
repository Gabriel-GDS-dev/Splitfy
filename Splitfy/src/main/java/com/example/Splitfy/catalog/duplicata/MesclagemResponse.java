package com.example.Splitfy.catalog.duplicata;

import com.example.Splitfy.catalog.dto.ArtistaResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Resultado da mesclagem")
public record MesclagemResponse(
        @Schema(description = "Artista que ficou, já com os álbuns da origem") ArtistaResponse destino,
        @Schema(example = "2") Long origemExcluidaId,
        @Schema(example = "3") int albunsMovidos,
        @Schema(description = "Pontos para o ADMIN conferir, como álbuns com o mesmo título no destino")
        List<String> avisos) {
}
