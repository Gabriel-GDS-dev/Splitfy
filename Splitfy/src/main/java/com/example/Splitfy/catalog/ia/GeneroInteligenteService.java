package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.dto.GeneroResponse;
import com.example.Splitfy.catalog.entity.Genero;
import com.example.Splitfy.catalog.exception.CatalogNotFoundException;
import com.example.Splitfy.catalog.repository.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class GeneroInteligenteService {
    public record Sugestao(Long musicaId, GeneroResponse sugestao, double confianca, String origem, boolean aplicado) {}
    private final GeneroRepository generos;
    private final MusicaRepository musicas;
    private final CatalogoIaClient ia;
    private final JdbcTemplate jdbc;
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("alternative rock", "rock alternativo"), Map.entry("hip hop", "hip hop"),
            Map.entry("electronic", "eletronica"), Map.entry("classical", "classica"),
            Map.entry("brazilian popular music", "mpb"), Map.entry("samba", "samba"),
            Map.entry("pop rock", "pop rock"), Map.entry("heavy metal", "metal"));
    public GeneroInteligenteService(GeneroRepository generos, MusicaRepository musicas,
                                  CatalogoIaClient ia, JdbcTemplate jdbc) {
        this.generos = generos; this.musicas = musicas; this.ia = ia; this.jdbc = jdbc;
    }
    @Transactional
    public Sugestao classificar(Long id, boolean aplicar) {
        var musica = musicas.findById(id).orElseThrow(() -> new CatalogNotFoundException("Musica nao encontrada."));
        List<String> tags = new ArrayList<>();
        tags.addAll(jdbc.queryForList("SELECT tag FROM musica_tag_externa WHERE musica_id=? ORDER BY tag", String.class, id));
        Sugestao sugestao = sugerir(id, musica.getTitulo(), tags);
        if (aplicar) {
            musica.setGenero(generos.findById(sugestao.sugestao().id()).orElseThrow());
            musicas.saveAndFlush(musica);
        }
        return new Sugestao(id, sugestao.sugestao(), sugestao.confianca(), sugestao.origem(), aplicar);
    }
    public Sugestao sugerir(Long musicaId, String titulo, List<String> tags) {
        List<Genero> candidatos = generos.findAll();
        List<Genero> compativeis = candidatos.stream().filter(g -> tags.stream().anyMatch(tag -> {
            String normal = TextoCatalogo.normalizar(tag);
            String nome = TextoCatalogo.normalizar(g.getNome());
            return nome.equals(normal) || nome.equals(ALIASES.get(normal));
        })).toList();
        if (compativeis.size() == 1) return resposta(musicaId, compativeis.getFirst(), 0.9, "TAGS");
        Map<String, Object> schema = Map.of("type", "object", "additionalProperties", false,
                "properties", Map.of("generoId", Map.of("type", "integer"), "confianca", Map.of("type", "number")),
                "required", List.of("generoId", "confianca"));
        var valor = ia.gerarJson("genero", "Escolha apenas um genero da lista existente. Se nao houver evidencia suficiente, retorne confianca zero.",
                Map.of("titulo", titulo, "tags", tags, "generos", candidatos.stream().map(g -> Map.of("id", g.getId(), "nome", g.getNome())).toList()), schema);
        if (valor.isPresent()) {
            var node = valor.get();
            double confianca = node.path("confianca").asDouble(-1);
            if (node.path("generoId").isIntegralNumber() && node.path("confianca").isNumber()
                    && Double.isFinite(confianca) && confianca >= 0.6 && confianca <= 1) {
                var escolhido = candidatos.stream().filter(g -> g.getId().equals(node.path("generoId").asLong())).findFirst();
                if (escolhido.isPresent()) return resposta(musicaId, escolhido.get(), confianca, tags.isEmpty() ? "IA" : "TAGS_E_IA");
            }
        }
        return resposta(musicaId, padrao(), 0, "PADRAO");
    }
    @Transactional
    public Genero padrao() {
        jdbc.queryForObject("SELECT id FROM catalogo_importacao_lock WHERE id=1 FOR UPDATE", Integer.class);
        // A importacao e serializada pelo lock do catalogo; o indice do nome protege outros fluxos.
        return generos.findAll().stream().filter(g -> TextoCatalogo.normalizar(g.getNome()).equals("sem classificacao"))
                .findFirst().orElseGet(() -> generos.saveAndFlush(new Genero("Sem classificação", "Genero ainda nao identificado.")));
    }
    private Sugestao resposta(Long id, Genero g, double confianca, String origem) {
        return new Sugestao(id, new GeneroResponse(g.getId(), g.getNome(), g.getDescricao()), confianca, origem, false);
    }
}
