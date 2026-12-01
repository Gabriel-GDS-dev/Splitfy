package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.dto.MusicaResponse;
import com.example.Splitfy.catalog.service.BuscaMusicalService;
import com.example.Splitfy.catalog.service.LinksMusicais;
import com.example.Splitfy.catalog.service.MusicaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class FonteReproducaoService {
    public record Links(String youtubeUrl, String spotifyUrl, List<String> avisos) {}
    public record Resposta(MusicaResponse musica, List<String> avisos) {}
    private final BuscaMusicalService busca;
    private final JdbcTemplate jdbc;
    private final MusicaService musicas;
    public FonteReproducaoService(BuscaMusicalService busca, JdbcTemplate jdbc, MusicaService musicas) {
        this.busca = busca; this.jdbc = jdbc; this.musicas = musicas;
    }
    // As chamadas externas acontecem sem transação/conexão do banco aberta.
    public Links buscar(String titulo, String artista, int segundos) {
        try {
            var resposta = busca.buscar(artista + " " + titulo);
            String youtube = selecionar(titulo, artista, segundos, resposta.resultados(), "YOUTUBE");
            String spotify = selecionar(titulo, artista, segundos, resposta.resultados(), "SPOTIFY");
            List<String> avisos = new ArrayList<>();
            if (youtube == null && spotify == null) {
                avisos.addAll(resposta.avisos());
                avisos.add("Nenhum link de reproducao com titulo, artista e duracao compativeis foi encontrado. Use Buscar links do album para tentar novamente.");
            }
            return new Links(youtube, spotify, List.copyOf(avisos));
        } catch (RuntimeException e) {
            return new Links(null, null, List.of("A busca de links esta indisponivel. Tente Buscar links do album novamente mais tarde."));
        }
    }
    private static String selecionar(String titulo, String artista, int segundos, List<BuscaMusicalService.Resultado> candidatos, String fonte) {
        var validos = candidatos.stream().filter(c -> fonte.equals(c.fonte())).filter(c -> {
            try { return (fonte.equals("YOUTUBE") ? LinksMusicais.youtube(c.url()) : LinksMusicais.spotify(c.url())) != null; }
            catch (RuntimeException e) { return false; }
        }).toList();
        return PontuacaoFonteMusical.escolher(titulo, artista, segundos, validos)
                .map(c -> fonte.equals("YOUTUBE") ? LinksMusicais.youtube(c.url()) : LinksMusicais.spotify(c.url())).orElse(null);
    }
    public void salvar(long musicaId, Links links) {
        jdbc.update("""
                UPDATE musica SET youtube_url=COALESCE(NULLIF(youtube_url,''),?),
                spotify_url=COALESCE(NULLIF(spotify_url,''),?) WHERE id=?
                """, links.youtubeUrl(), links.spotifyUrl(), musicaId);
    }
    public Resposta resolver(long id) {
        var atual = musicas.buscar(id);
        if (atual.youtubeUrl() != null && !atual.youtubeUrl().isBlank()
                || atual.spotifyUrl() != null && !atual.spotifyUrl().isBlank() || atual.audioDisponivel()) {
            return new Resposta(atual, List.of());
        }
        String artista = jdbc.queryForObject("SELECT ar.nome FROM musica m JOIN album a ON a.id=m.album_id JOIN artista ar ON ar.id=a.artista_id WHERE m.id=?", String.class, id);
        Links links = buscar(atual.titulo(), artista, atual.duracaoSegundos());
        salvar(id, links);
        var salvo = jdbc.queryForMap("SELECT youtube_url,spotify_url FROM musica WHERE id=?", id);
        var atualizado = new MusicaResponse(atual.id(), atual.titulo(), atual.duracaoSegundos(), atual.numeroFaixa(), atual.reproducoes(),
                atual.albumId(), atual.generoId(), atual.generoNome(), atual.criadoEm(), (String) salvo.get("spotify_url"),
                (String) salvo.get("youtube_url"), atual.fontePreferida(), atual.audioDisponivel());
        return new Resposta(atualizado, links.avisos());
    }
}
