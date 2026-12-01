package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.service.BuscaMusicalService.Resultado;
import java.util.*;

public final class PontuacaoFonteMusical {
    private PontuacaoFonteMusical() {}
    public static int pontuar(String titulo, String artista, int segundos, Resultado candidato) {
        if (!"YOUTUBE".equals(candidato.fonte()) || candidato.duracaoSegundos() == null) return 0;
        int diferenca = Math.abs(segundos - candidato.duracaoSegundos());
        int pontos = diferenca <= 3 ? 50 : diferenca <= 8 ? 25 : 0;
        String canal = TextoCatalogo.normalizar(candidato.artista());
        String nome = TextoCatalogo.normalizar(artista);
        if (canal.endsWith("topic") || (!nome.isBlank() && canal.contains(nome))) pontos += 20;
        String video = TextoCatalogo.normalizar(candidato.titulo());
        String faixa = TextoCatalogo.normalizar(titulo);
        if (video.contains("official audio")) pontos += 15;
        for (String palavra : List.of("live", "cover", "karaoke", "remix", "reaction")) {
            if (Arrays.asList(video.split(" ")).contains(palavra) && !Arrays.asList(faixa.split(" ")).contains(palavra)) pontos -= 40;
        }
        // Duracao e canal sozinhos nao identificam a faixa.
        if (faixa.isBlank() || !video.contains(faixa)) return 0;
        return pontos;
    }
    public static Optional<Resultado> escolher(String titulo, String artista, int segundos, List<Resultado> candidatos) {
        return candidatos.stream().filter(c -> pontuar(titulo, artista, segundos, c) >= 60)
                .max(Comparator.comparingInt(c -> pontuar(titulo, artista, segundos, c)));
    }
}
