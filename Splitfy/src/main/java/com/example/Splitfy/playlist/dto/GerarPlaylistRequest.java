package com.example.Splitfy.playlist.dto;

public record GerarPlaylistRequest(
        String prompt,
        Integer quantidade
) {
}
