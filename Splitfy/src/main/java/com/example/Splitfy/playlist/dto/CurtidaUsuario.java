package com.example.Splitfy.playlist.dto;

import java.time.LocalDateTime;

public record CurtidaUsuario(
        Long musicaId,
        LocalDateTime curtidoEm
) {
}
