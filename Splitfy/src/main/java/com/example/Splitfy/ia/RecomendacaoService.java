package com.example.Splitfy.ia;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecomendacaoService {
    private final JdbcTemplate jdbc;

    public RecomendacaoService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Recomendacoes recomendar(Long usuarioId, int limite, boolean personalizar) {
        if (usuarioId == null || usuarioId <= 0 || limite < 1 || limite > 50) {
            throw new IaException(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "O limite deve estar entre 1 e 50.");
        }
        Boolean existe = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario WHERE id = ?)", Boolean.class, usuarioId);
        if (!Boolean.TRUE.equals(existe)) {
            throw new IaException(HttpStatus.NOT_FOUND, "USUARIO_NAO_ENCONTRADO", "Usuário não encontrado.");
        }
        if (!personalizar) {
            return new Recomendacoes("POPULARES", popularesGlobais(limite));
        }

        List<ItemRecomendado> semelhantes = jdbc.query("""
                WITH preferencias AS (
                    SELECT musica_id FROM historico_reproducao WHERE usuario_id = ?
                    UNION
                    SELECT musica_id FROM avaliacao WHERE usuario_id = ? AND curtido = TRUE
                ), usuarios_parecidos AS (
                    SELECT h.usuario_id FROM historico_reproducao h
                    JOIN preferencias p ON p.musica_id = h.musica_id WHERE h.usuario_id <> ?
                    UNION
                    SELECT av.usuario_id FROM avaliacao av
                    JOIN preferencias p ON p.musica_id = av.musica_id
                    WHERE av.usuario_id <> ? AND av.curtido = TRUE
                ), candidatos AS (
                    SELECT h.musica_id, COUNT(*) AS frequencia
                    FROM historico_reproducao h
                    JOIN usuarios_parecidos u ON u.usuario_id = h.usuario_id
                    WHERE NOT EXISTS (SELECT 1 FROM preferencias p WHERE p.musica_id = h.musica_id)
                    GROUP BY h.musica_id
                )
                SELECT m.id, m.titulo, ar.nome AS artista
                FROM candidatos c JOIN musica m ON m.id = c.musica_id
                JOIN album al ON al.id = m.album_id JOIN artista ar ON ar.id = al.artista_id
                ORDER BY c.frequencia DESC, m.reproducoes DESC, m.id
                LIMIT ?
                """, (rs, row) -> new ItemRecomendado(rs.getLong("id"), rs.getString("titulo"),
                        rs.getString("artista"), "Pessoas com gostos parecidos ouviram esta música."),
                usuarioId, usuarioId, usuarioId, usuarioId, limite);
        if (!semelhantes.isEmpty()) {
            return new Recomendacoes("HISTORICO_E_CURTIDAS", semelhantes);
        }

        List<Long> generos = jdbc.query("""
                SELECT m.genero_id FROM (
                    SELECT musica_id FROM historico_reproducao WHERE usuario_id = ?
                    UNION ALL
                    SELECT musica_id FROM avaliacao WHERE usuario_id = ? AND curtido = TRUE
                ) p JOIN musica m ON m.id = p.musica_id
                GROUP BY m.genero_id ORDER BY COUNT(*) DESC, m.genero_id LIMIT 1
                """, (rs, row) -> rs.getLong(1), usuarioId, usuarioId);
        if (!generos.isEmpty()) {
            List<ItemRecomendado> doGenero = populares(usuarioId, limite, generos.getFirst());
            if (!doGenero.isEmpty()) return new Recomendacoes("GENERO_FAVORITO", doGenero);
        }
        return new Recomendacoes("POPULARES", populares(usuarioId, limite, null));
    }

    private List<ItemRecomendado> populares(Long usuarioId, int limite, Long generoId) {
        String sql = """
                SELECT m.id, m.titulo, ar.nome AS artista
                FROM musica m JOIN album al ON al.id = m.album_id
                JOIN artista ar ON ar.id = al.artista_id
                WHERE NOT EXISTS (
                    SELECT 1 FROM historico_reproducao h WHERE h.usuario_id = ? AND h.musica_id = m.id
                ) AND NOT EXISTS (
                    SELECT 1 FROM avaliacao av WHERE av.usuario_id = ? AND av.musica_id = m.id AND av.curtido = TRUE
                )
                """ + (generoId == null ? "" : " AND m.genero_id = ? ")
                + " ORDER BY m.reproducoes DESC, m.id LIMIT ?";
        Object[] parametros = generoId == null
                ? new Object[]{usuarioId, usuarioId, limite}
                : new Object[]{usuarioId, usuarioId, generoId, limite};
        String motivo = generoId == null ? "Popular no catálogo." : "Do seu gênero favorito.";
        return jdbc.query(sql, (rs, row) -> new ItemRecomendado(rs.getLong("id"),
                rs.getString("titulo"), rs.getString("artista"), motivo), parametros);
    }

    private List<ItemRecomendado> popularesGlobais(int limite) {
        return jdbc.query("""
                SELECT m.id, m.titulo, ar.nome AS artista
                FROM musica m JOIN album al ON al.id = m.album_id
                JOIN artista ar ON ar.id = al.artista_id
                ORDER BY m.reproducoes DESC, m.id LIMIT ?
                """, (rs, row) -> new ItemRecomendado(rs.getLong("id"), rs.getString("titulo"),
                rs.getString("artista"), "Popular no catálogo."), limite);
    }

    public record Recomendacoes(String origem, List<ItemRecomendado> itens) {
    }

    public record ItemRecomendado(Long musicaId, String titulo, String artista, String motivo) {
    }
}
