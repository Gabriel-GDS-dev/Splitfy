package com.example.Splitfy.catalog.duplicata;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Pares de artistas que podem ser o mesmo, do mais parecido para o menos parecido")
public record DuplicatasResponse(
        @Schema(example = "0.85") double limiar,
        @Schema(description = "Quantidade de pares devolvidos (no máximo 100)", example = "1") int total,
        @Schema(description = "true se a IA opinou em ao menos um par", example = "false") boolean iaConsultada,
        @Schema(description = "Código quando a IA foi pedida mas não respondeu (IA_DESABILITADA, IA_INDISPONIVEL, LIMITE_IA); a lista vem mesmo assim",
                example = "IA_DESABILITADA") String avisoIa,
        List<ParDuplicado> pares) {

    @Schema(description = "Par de artistas parecidos")
    public record ParDuplicado(
            ArtistaResumo artistaA,
            ArtistaResumo artistaB,
            @Schema(description = "0 a 1, sobre os nomes normalizados (Levenshtein)", example = "0.909") double similaridade,
            @Schema(description = "PROVAVEL (>= 0,90), REVISAR (0,75 a 0,90) ou POUCO_PROVAVEL (< 0,75)", example = "PROVAVEL") String classificacao,
            @Schema(description = "Quem deve ficar ao mesclar: o que tem id externo, depois o com mais álbuns, depois o mais antigo", example = "1") Long destinoSugeridoId,
            @Schema(description = "Opinião da IA; só para pares REVISAR quando usarIa=true. A IA sugere, quem mescla é o ADMIN") SugestaoIa sugestaoIa) {
    }

    @Schema(description = "Dados do artista para o ADMIN decidir")
    public record ArtistaResumo(
            @Schema(example = "1") Long id,
            @Schema(example = "Titãs") String nome,
            @Schema(example = "Brasil") String pais,
            @Schema(example = "MUSICBRAINZ") String fonteExterna,
            @Schema(example = "e7f8d7b0-1b5d-4ad0-a6f5-0a7a2f1ed1a1") String idExterno,
            @Schema(example = "3") long totalAlbuns) {
    }

    @Schema(description = "Resposta da IA para um par")
    public record SugestaoIa(
            @Schema(example = "true") boolean mesmoArtista,
            @Schema(example = "0.8") double confianca,
            @Schema(example = "Mesma banda; diferença apenas de acentuação.") String motivo) {
    }
}
