package com.example.Splitfy.playlist.dto;

import java.util.List;

public record RascunhoPlaylistResponse(
        String nomeSugerido,
        String descricao,
        String aviso,
        boolean usouIa,
        List<MusicaRascunho> musicas
) {
    public record MusicaRascunho(Long id, String titulo, String artista, String genero) {
    }
}
