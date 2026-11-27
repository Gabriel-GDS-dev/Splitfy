package com.example.Splitfy.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MusicaResponse(
        Long id,
        String titulo,
        Integer duracaoSegundos,
        Integer numeroFaixa,
        Long reproducoes,
        Long albumId,
        Long generoId,
        String generoNome,
        LocalDateTime criadoEm,
        String spotifyUrl,
        String youtubeUrl,
        String fontePreferida,
        boolean audioDisponivel,
        Boolean registrado
) {
    public MusicaResponse(Long id, String titulo, Integer duracaoSegundos, Integer numeroFaixa,
                          Long reproducoes, Long albumId, Long generoId, String generoNome,
                          LocalDateTime criadoEm, String spotifyUrl, String youtubeUrl,
                          String fontePreferida, boolean audioDisponivel) {
        this(id, titulo, duracaoSegundos, numeroFaixa, reproducoes, albumId, generoId,
                generoNome, criadoEm, spotifyUrl, youtubeUrl, fontePreferida, audioDisponivel, null);
    }

    public MusicaResponse comRegistro(boolean valor) {
        return new MusicaResponse(id, titulo, duracaoSegundos, numeroFaixa, reproducoes, albumId,
                generoId, generoNome, criadoEm, spotifyUrl, youtubeUrl, fontePreferida,
                audioDisponivel, valor);
    }
}
