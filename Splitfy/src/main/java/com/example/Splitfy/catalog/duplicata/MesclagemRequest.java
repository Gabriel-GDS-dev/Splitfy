package com.example.Splitfy.catalog.duplicata;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "Artista de origem (será excluído) e de destino (recebe os álbuns)")
public record MesclagemRequest(
        @Schema(example = "2") @NotNull @Positive Long origemId,
        @Schema(example = "1") @NotNull @Positive Long destinoId) {
}
