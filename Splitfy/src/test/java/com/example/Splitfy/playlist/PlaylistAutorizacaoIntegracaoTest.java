package com.example.Splitfy.playlist;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PlaylistAutorizacaoIntegracaoTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void usuarioSoAlteraAsPropriasPlaylistsEAvaliacoesEAdminAlteraQualquerUma() throws Exception {
        long dono = 95001L;
        long outro = 95002L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Dono', 'aut-dono@teste.local', 'x', DATE '2000-01-01')", dono);
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Outro', 'aut-outro@teste.local', 'x', DATE '2000-01-01')", outro);
        jdbc.update("INSERT INTO artista (id, nome) VALUES (95001, 'Artista aut')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (95001, 'Album aut', 95001)");
        jdbc.update("INSERT INTO genero (id, nome) VALUES (95001, 'Genero aut')");
        jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (95001, 'Faixa aut', 180, 95001, 95001)");
        jdbc.update("INSERT INTO playlist (id, nome, usuario_id) VALUES (95001, 'Do dono', ?)", dono);

        // Outro usuário tentando agir em nome do dono: 403.
        mvc.perform(post("/api/playlists").with(usuario(outro)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Invasao\",\"usuarioId\":" + dono + "}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/playlists/95001/musicas").with(usuario(outro)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"musicaId\":95001,\"usuarioId\":" + dono + "}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/playlists/95001").param("usuarioId", Long.toString(dono)).with(usuario(outro)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/avaliacoes").with(usuario(outro)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + dono + ",\"musicaId\":95001,\"curtido\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/avaliacoes/" + dono + "/95001").with(usuario(outro)))
                .andExpect(status().isForbidden());

        // O próprio dono pode.
        mvc.perform(post("/api/playlists/95001/musicas").with(usuario(dono)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"musicaId\":95001,\"usuarioId\":" + dono + "}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/avaliacoes").with(usuario(dono)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + dono + ",\"musicaId\":95001,\"curtido\":true}"))
                .andExpect(status().isCreated());

        // ADMIN pode agir pelo dono.
        RequestPostProcessor admin = jwt().jwt(t -> t.subject(Long.toString(outro)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(delete("/api/playlists/95001/musicas/95001").param("usuarioId", Long.toString(dono)).with(admin))
                .andExpect(status().isNoContent());
    }

    private static RequestPostProcessor usuario(long id) {
        return jwt().jwt(t -> t.subject(Long.toString(id))).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
