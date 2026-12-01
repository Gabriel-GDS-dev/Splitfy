
package com.example.Splitfy.catalog.service;

import com.example.Splitfy.catalog.dto.ResumoUsuarioResponse;
import com.example.Splitfy.catalog.entity.ResumoUsuario;
import com.example.Splitfy.catalog.exception.UsuarioNotFoundException;
import com.example.Splitfy.catalog.repository.ResumoUsuarioRepository;
import com.example.Splitfy.catalog.repository.UsuarioRepository;
import com.example.Splitfy.ia.IaProperties;
import com.example.Splitfy.ia.IaService;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class ResumoUsuarioService {

    private final JdbcTemplate jdbcTemplate;
    private final UsuarioRepository usuarioRepository;
    private final ResumoUsuarioRepository resumoRepository;
    private final PerfilService perfilService;
    private final IaService iaService;
    private final IaProperties iaProperties;
    private final ObjectMapper objectMapper;

    public ResumoUsuarioService(
            JdbcTemplate jdbcTemplate,
            UsuarioRepository usuarioRepository,
            ResumoUsuarioRepository resumoRepository,
            PerfilService perfilService,
            IaService iaService,
            IaProperties iaProperties,
            ObjectMapper objectMapper) {

        this.jdbcTemplate = jdbcTemplate;
        this.usuarioRepository = usuarioRepository;
        this.resumoRepository = resumoRepository;
        this.perfilService = perfilService;
        this.iaService = iaService;
        this.iaProperties = iaProperties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ResumoUsuarioResponse gerarResumo(Long usuarioId, String periodo) {

        if (!usuarioRepository.existsById(usuarioId)) {
            throw new UsuarioNotFoundException("Usuario nao encontrado.");
        }

        YearMonth mes;
        try { mes = YearMonth.parse(periodo); }
        catch (RuntimeException erro) { throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Informe o periodo no formato AAAA-MM."); }
        if (mes.isAfter(YearMonth.now())) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "O periodo nao pode ser futuro.");
        String periodoFormatado = mes.toString();

        // Verifica se já existe um resumo salvo para o usuário e o mês.
        var resumoExistente = resumoRepository
                .findByUsuarioIdAndPeriodo(usuarioId, periodoFormatado);

        if (resumoExistente.isPresent() && mes.isBefore(YearMonth.now())) {
            return converterResposta(resumoExistente.get());
        }

        LocalDateTime inicio = mes.atDay(1).atStartOfDay();
        LocalDateTime fim = mes.plusMonths(1).atDay(1).atStartOfDay();

        // Estatísticas gerais do mês.
        Long totalReproducoes = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM historico_reproducao
                WHERE usuario_id = ?
                  AND reproduzido_em >= ?
                  AND reproduzido_em < ?
                """,
                Long.class,
                usuarioId, inicio, fim
        );

        Long segundosOuvidos = jdbcTemplate.queryForObject(
                """
                SELECT COALESCE(SUM(m.duracao_segundos), 0)
                FROM historico_reproducao h
                JOIN musica m ON m.id = h.musica_id
                WHERE h.usuario_id = ?
                  AND h.reproduzido_em >= ?
                  AND h.reproduzido_em < ?
                """,
                Long.class,
                usuarioId, inicio, fim
        );

        double horasOuvidas = segundosOuvidos / 3600.0;

        List<ResumoUsuarioResponse.ItemResumo> topMusicas =
                buscarTopMusicas(usuarioId, inicio, fim);

        List<ResumoUsuarioResponse.ItemResumo> topArtistas =
                buscarTopArtistas(usuarioId, inicio, fim);

        List<ResumoUsuarioResponse.ItemResumo> topGeneros =
                buscarTopGeneros(usuarioId, inicio, fim);

        // Sem reproduções, não há necessidade de chamar a IA.
        if (totalReproducoes == null || totalReproducoes == 0) {
            String texto = "Você ainda não possui reproduções registradas neste mês. "
                    + "Que tal explorar novas músicas?";

            ResumoUsuario resumo = salvarResumo(
                    usuarioId,
                    periodoFormatado,
                    totalReproducoes == null ? 0L : totalReproducoes,
                    horasOuvidas,
                    topMusicas,
                    topArtistas,
                    topGeneros,
                    texto,
                    false
            );

            return converterResposta(resumo);
        }

        // Verifica se o usuário autorizou a personalização por IA.
        boolean permiteIa = perfilService.buscarPreferenciaIa(usuarioId);

        String texto;
        boolean textoGeradoPorIa = false;

        if (permiteIa && iaProperties.disponivel()) {
            try {
                texto = gerarTextoIa(
                        usuarioId,
                        totalReproducoes,
                        horasOuvidas,
                        topMusicas,
                        topArtistas,
                        topGeneros
                );

                textoGeradoPorIa = true;

            } catch (RuntimeException erro) {
                texto = gerarTextoPadrao(
                        totalReproducoes,
                        horasOuvidas,
                        topMusicas,
                        topArtistas,
                        topGeneros
                );
            }

        } else {
            texto = gerarTextoPadrao(
                    totalReproducoes,
                    horasOuvidas,
                    topMusicas,
                    topArtistas,
                    topGeneros
            );
        }

        ResumoUsuario resumo = salvarResumo(
                usuarioId,
                periodoFormatado,
                totalReproducoes,
                horasOuvidas,
                topMusicas,
                topArtistas,
                topGeneros,
                texto,
                textoGeradoPorIa
        );

        return converterResposta(resumo);
    }

    private List<ResumoUsuarioResponse.ItemResumo> buscarTopMusicas(
            Long usuarioId, LocalDateTime inicio, LocalDateTime fim) {

        return jdbcTemplate.query(
                """
                SELECT m.id, m.titulo, COUNT(*) AS reproducoes
                FROM historico_reproducao h
                JOIN musica m ON m.id = h.musica_id
                WHERE h.usuario_id = ?
                  AND h.reproduzido_em >= ?
                  AND h.reproduzido_em < ?
                GROUP BY m.id, m.titulo
                ORDER BY reproducoes DESC
                LIMIT 5
                """,
                (rs, rowNum) -> new ResumoUsuarioResponse.ItemResumo(
                        rs.getLong("id"),
                        rs.getString("titulo"),
                        rs.getLong("reproducoes")
                ),
                usuarioId, inicio, fim
        );
    }

    private List<ResumoUsuarioResponse.ItemResumo> buscarTopArtistas(
            Long usuarioId, LocalDateTime inicio, LocalDateTime fim) {

        return jdbcTemplate.query(
                """
                SELECT a.id, a.nome, COUNT(*) AS reproducoes
                FROM historico_reproducao h
                JOIN musica m ON m.id = h.musica_id
                JOIN album al ON al.id = m.album_id
                JOIN artista a ON a.id = al.artista_id
                WHERE h.usuario_id = ?
                  AND h.reproduzido_em >= ?
                  AND h.reproduzido_em < ?
                GROUP BY a.id, a.nome
                ORDER BY reproducoes DESC
                LIMIT 5
                """,
                (rs, rowNum) -> new ResumoUsuarioResponse.ItemResumo(
                        rs.getLong("id"),
                        rs.getString("nome"),
                        rs.getLong("reproducoes")
                ),
                usuarioId, inicio, fim
        );
    }

    private List<ResumoUsuarioResponse.ItemResumo> buscarTopGeneros(
            Long usuarioId, LocalDateTime inicio, LocalDateTime fim) {

        return jdbcTemplate.query(
                """
                SELECT g.id, g.nome, COUNT(*) AS reproducoes
                FROM historico_reproducao h
                JOIN musica m ON m.id = h.musica_id
                JOIN genero g ON g.id = m.genero_id
                WHERE h.usuario_id = ?
                  AND h.reproduzido_em >= ?
                  AND h.reproduzido_em < ?
                GROUP BY g.id, g.nome
                ORDER BY reproducoes DESC
                LIMIT 5
                """,
                (rs, rowNum) -> new ResumoUsuarioResponse.ItemResumo(
                        rs.getLong("id"),
                        rs.getString("nome"),
                        rs.getLong("reproducoes")
                ),
                usuarioId, inicio, fim
        );
    }

    private String gerarTextoIa(
            Long usuarioId,
            Long totalReproducoes,
            double horasOuvidas,
            List<ResumoUsuarioResponse.ItemResumo> topMusicas,
            List<ResumoUsuarioResponse.ItemResumo> topArtistas,
            List<ResumoUsuarioResponse.ItemResumo> topGeneros) {

        Map<String, Object> dados = new LinkedHashMap<>();
        dados.put("totalReproducoes", totalReproducoes);
        dados.put("horasOuvidas", horasOuvidas);
        dados.put("topMusicas", topMusicas);
        dados.put("topArtistas", topArtistas);
        dados.put("topGeneros", topGeneros);

        JsonNode dadosJson = objectMapper.valueToTree(dados);

        ObjectNode esquema = objectMapper.createObjectNode();
        esquema.put("type", "object");

        ObjectNode properties = esquema.putObject("properties");
        properties.putObject("texto").put("type", "string");

        esquema.putArray("required").add("texto");
        esquema.put("additionalProperties", false);

        JsonNode resposta = iaService.gerarJson(
                usuarioId,
                false,
                "resumo-mensal",
                """
                Crie um pequeno resumo mensal musical em português.
                Utilize as estatísticas fornecidas para criar um texto
                personalizado e descontraído, com duas ou três frases.
                Não invente informações que não estejam nos dados.
                Retorne apenas o texto solicitado no formato JSON.
                """,
                dadosJson,
                esquema
        );

        String texto = resposta.path("texto").asString("");

        if (texto.isBlank()) {
            throw new IllegalStateException("A IA retornou um texto vazio.");
        }

        return texto;
    }

    private String gerarTextoPadrao(
            Long totalReproducoes,
            double horasOuvidas,
            List<ResumoUsuarioResponse.ItemResumo> topMusicas,
            List<ResumoUsuarioResponse.ItemResumo> topArtistas,
            List<ResumoUsuarioResponse.ItemResumo> topGeneros) {

        StringBuilder texto = new StringBuilder();

        texto.append("Neste mês, você reproduziu ")
                .append(totalReproducoes)
                .append(" músicas e passou aproximadamente ")
                .append(String.format("%.1f", horasOuvidas))
                .append(" horas ouvindo música.");

        if (!topArtistas.isEmpty()) {
            texto.append(" Seu artista mais ouvido foi ")
                    .append(topArtistas.get(0).nome())
                    .append(".");
        }

        if (!topGeneros.isEmpty()) {
            texto.append(" O gênero que mais se destacou foi ")
                    .append(topGeneros.get(0).nome())
                    .append(".");
        }

        return texto.toString();
    }

    private ResumoUsuario salvarResumo(
            Long usuarioId,
            String periodo,
            Long totalReproducoes,
            double horasOuvidas,
            List<ResumoUsuarioResponse.ItemResumo> topMusicas,
            List<ResumoUsuarioResponse.ItemResumo> topArtistas,
            List<ResumoUsuarioResponse.ItemResumo> topGeneros,
            String texto,
            boolean textoGeradoPorIa) {

        ObjectNode numeros = objectMapper.createObjectNode();

        numeros.put("totalReproducoes", totalReproducoes);
        numeros.put("horasOuvidas", horasOuvidas);
        numeros.set("topMusicas", objectMapper.valueToTree(topMusicas));
        numeros.set("topArtistas", objectMapper.valueToTree(topArtistas));
        numeros.set("topGeneros", objectMapper.valueToTree(topGeneros));
        numeros.put("textoGeradoPorIa", textoGeradoPorIa);

        ResumoUsuario resumo = resumoRepository.findByUsuarioIdAndPeriodo(usuarioId, periodo).orElseGet(ResumoUsuario::new);
        resumo.setUsuarioId(usuarioId);
        resumo.setPeriodo(periodo);
        resumo.setNumeros(numeros.toString());
        resumo.setTexto(texto);
        resumo.setGeradoEm(LocalDateTime.now());

        return resumoRepository.save(resumo);
    }

    private ResumoUsuarioResponse converterResposta(ResumoUsuario resumo) {

        try {
            JsonNode numeros = objectMapper.readTree(resumo.getNumeros());

            return new ResumoUsuarioResponse(
                    resumo.getPeriodo(),
                    numeros.path("totalReproducoes").asLong(),
                    numeros.path("horasOuvidas").asDouble(),
                    converterItens(numeros.path("topMusicas")),
                    converterItens(numeros.path("topArtistas")),
                    converterItens(numeros.path("topGeneros")),
                    resumo.getTexto(),
                    numeros.path("textoGeradoPorIa").asBoolean(false),
                    resumo.getGeradoEm()
            );

        } catch (Exception erro) {
            throw new IllegalStateException(
                    "Não foi possível recuperar os dados do resumo mensal.", erro
            );
        }
    }

    private List<ResumoUsuarioResponse.ItemResumo> converterItens(JsonNode lista) {

        List<ResumoUsuarioResponse.ItemResumo> itens = new ArrayList<>();

        if (lista != null && lista.isArray()) {
            for (JsonNode item : lista) {
                itens.add(new ResumoUsuarioResponse.ItemResumo(
                        item.path("id").asLong(),
                        item.path("nome").asString(""),
                        item.path("reproducoes").asLong()
                ));
            }
        }

        return itens;
    }
}
