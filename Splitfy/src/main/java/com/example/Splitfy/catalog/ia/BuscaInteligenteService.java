package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.dto.MusicaResponse;
import com.example.Splitfy.catalog.repository.GeneroRepository;
import com.example.Splitfy.catalog.service.MusicaService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class BuscaInteligenteService {
    public record Interpretacao(List<String> termos, List<String> generos, List<String> artistas) {}
    public record Resposta(Interpretacao interpretacao, boolean usouIa, List<MusicaResponse> resultados) {}
    private record Cache(long ate, Interpretacao interpretacao) {}
    private final Map<String, Cache> cache = new LinkedHashMap<>();
    private final CatalogoIaClient ia;
    private final GeneroRepository generos;
    private final MusicaService musicas;
    private final JdbcTemplate jdbc;
    public BuscaInteligenteService(CatalogoIaClient ia, GeneroRepository generos, MusicaService musicas, JdbcTemplate jdbc) {
        this.ia = ia; this.generos = generos; this.musicas = musicas; this.jdbc = jdbc;
    }
    public Resposta buscar(String consulta, int limite) {
        if (consulta == null || consulta.isBlank() || consulta.length() > 500 || limite < 1 || limite > 100)
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Consulta deve ter de 1 a 500 caracteres e limite de 1 a 100.");
        var gs = generos.findAll();
        String chave = TextoCatalogo.normalizar(consulta) + gs.stream().map(g -> g.getId() + ":" + g.getNome()).toList();
        Interpretacao filtros = null;
        synchronized (cache) {
            var salvo = cache.get(chave);
            if (salvo != null && salvo.ate > System.currentTimeMillis()) filtros = salvo.interpretacao;
        }
        if (filtros == null) {
            var array = Map.of("type", "array", "items", Map.of("type", "string"));
            Map<String, Object> esquema = Map.of("type", "object", "additionalProperties", false,
                    "properties", Map.of("termos", array, "generos", array, "artistas", array),
                    "required", List.of("termos", "generos", "artistas"));
            var valor = ia.gerarJson("busca_inteligente", "Extraia filtros de busca: termos do titulo, nomes de generos da lista e nomes de artistas. Nao invente filtros de humor que nao existem no catalogo. Nunca produza SQL.",
                    Map.of("consulta", consulta.trim(), "generos", gs.stream().map(g -> g.getNome()).toList()), esquema);
            if (valor.isPresent()) {
                var node = valor.get();
                var termos = strings(node.path("termos")); var nomes = strings(node.path("generos")); var artistas = strings(node.path("artistas"));
                if (termos != null && nomes != null && artistas != null && (!termos.isEmpty() || !nomes.isEmpty() || !artistas.isEmpty())
                        && nomes.stream().allMatch(n -> gs.stream().anyMatch(g -> g.getNome().equalsIgnoreCase(n)))) {
                    filtros = new Interpretacao(termos, nomes, artistas);
                    synchronized (cache) {
                        if (cache.size() >= 200) cache.remove(cache.keySet().iterator().next());
                        cache.put(chave, new Cache(System.currentTimeMillis() + 600_000, filtros));
                    }
                }
            }
        }
        if (filtros == null) return new Resposta(new Interpretacao(List.of(consulta.trim()), List.of(), List.of()), false,
                musicas.listar(consulta.trim(), null, null).stream().limit(limite).toList());
        // Valores sao parametros, nunca fragmentos SQL gerados pelo modelo.
        StringBuilder sql = new StringBuilder("SELECT m.id FROM musica m JOIN genero g ON g.id=m.genero_id JOIN album a ON a.id=m.album_id JOIN artista ar ON ar.id=a.artista_id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        for (String termo : filtros.termos()) { sql.append(" AND LOWER(m.titulo) LIKE ? ESCAPE '!'"); args.add("%" + escapar(termo.toLowerCase(Locale.ROOT)) + "%"); }
        if (!filtros.generos().isEmpty()) {
            sql.append(" AND LOWER(g.nome) IN (").append(String.join(",", Collections.nCopies(filtros.generos().size(), "?"))).append(")");
            filtros.generos().forEach(g -> args.add(g.toLowerCase(Locale.ROOT)));
        }
        if (!filtros.artistas().isEmpty()) {
            sql.append(" AND (");
            for (int i = 0; i < filtros.artistas().size(); i++) {
                if (i > 0) sql.append(" OR ");
                sql.append("LOWER(ar.nome) LIKE ? ESCAPE '!'"); args.add("%" + escapar(filtros.artistas().get(i).toLowerCase(Locale.ROOT)) + "%");
            }
            sql.append(")");
        }
        sql.append(" ORDER BY m.titulo,m.id LIMIT ?"); args.add(limite);
        var ids = jdbc.queryForList(sql.toString(), Long.class, args.toArray());
        return new Resposta(filtros, true, ids.stream().map(musicas::buscar).toList());
    }
    private static String escapar(String s) { return s.replace("!", "!!").replace("%", "!%").replace("_", "!_"); }
    private static List<String> strings(tools.jackson.databind.JsonNode node) {
        if (!node.isArray() || node.size() > 10) return null;
        List<String> valores = new ArrayList<>();
        for (var n : node) {
            if (!n.isString() || n.asText().isBlank() || n.asText().length() > 150) return null;
            valores.add(n.asText().trim());
        }
        return List.copyOf(valores);
    }
}
