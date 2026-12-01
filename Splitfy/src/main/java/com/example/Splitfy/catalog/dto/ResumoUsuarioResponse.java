package com.example.Splitfy.catalog.dto;

import java.time.LocalDateTime;
import java.util.List;

public record ResumoUsuarioResponse(
        String periodo,
        long totalReproducoes,
        double horasOuvidas,
        List<ItemResumo> topMusicas,
        List<ItemResumo> topArtistas,
        List<ItemResumo> topGeneros,
        String texto,
        boolean textoGeradoPorIa,
        LocalDateTime geradoEm
) {
    public record ItemResumo(
            Long id,
            String nome,
            long reproducoes
    ) {
    }
}
