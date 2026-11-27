package com.example.Splitfy.ia;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IaIntegracaoTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void statusSegurancaRecomendacaoEPlayRepetido() throws Exception {
        long usuario = 91001L;
        long outro = 91002L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'U1', 'ia-u1@teste.local', 'x', DATE '2000-01-01')", usuario);
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'U2', 'ia-u2@teste.local', 'x', DATE '2000-01-01')", outro);
        jdbc.update("INSERT INTO artista (id, nome) VALUES (91001, 'Artista')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (91001, 'Album', 91001)");
        jdbc.update("INSERT INTO genero (id, nome) VALUES (91001, 'Rock teste')");
        jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (91001, 'Faixa comum', 180, 91001, 91001)");
        jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (91002, 'Faixa recomendada', 180, 91001, 91001)");
        jdbc.update("INSERT INTO historico_reproducao (usuario_id, musica_id) VALUES (?, 91001)", outro);
        jdbc.update("INSERT INTO historico_reproducao (usuario_id, musica_id) VALUES (?, 91002)", outro);

        mvc.perform(get("/api/ia/status")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ia/status").with(user(usuario)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.habilitado").value(false));
        mvc.perform(get("/api/admin/ia/uso").with(user(usuario))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/ia/uso").with(jwt().jwt(token -> token.subject(Long.toString(usuario)))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/ia/uso").param("de", "2026-11-30")
                        .param("ate", "2026-11-01")
                        .with(jwt().jwt(token -> token.subject(Long.toString(usuario)))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PERIODO_INVALIDO"));
        mvc.perform(get("/v3/api-docs/ia-personalizacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/usuarios/{usuarioId}/recomendacoes'].get.security").exists());
        mvc.perform(get("/api/usuarios/{id}/recomendacoes", outro).with(user(usuario)))
                .andExpect(status().isForbidden());

        String play = "{\"usuarioId\":" + usuario + "}";
        mvc.perform(post("/api/musicas/91001/play").with(user(usuario))
                        .contentType(MediaType.APPLICATION_JSON).content(play))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrado").value(true));
        mvc.perform(post("/api/musicas/91001/play").with(user(usuario))
                        .contentType(MediaType.APPLICATION_JSON).content(play))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrado").value(false));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM historico_reproducao WHERE usuario_id = ? AND musica_id = 91001", Long.class, usuario)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT reproducoes FROM musica WHERE id = 91001", Long.class)).isEqualTo(1);

        // Expired duplicate window allows the same listener to register a new play.
        jdbc.update("UPDATE historico_reproducao SET reproduzido_em = ? WHERE usuario_id = ? AND musica_id = 91001",
                Timestamp.valueOf(LocalDateTime.now().minusSeconds(11)), usuario);
        mvc.perform(post("/api/musicas/91001/play").with(user(usuario))
                        .contentType(MediaType.APPLICATION_JSON).content(play))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrado").value(true));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM historico_reproducao WHERE usuario_id = ? AND musica_id = 91001", Long.class, usuario)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT reproducoes FROM musica WHERE id = 91001", Long.class)).isEqualTo(2);

        mvc.perform(get("/api/usuarios/{id}/recomendacoes", usuario).with(user(usuario)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.origem").value("POPULARES"));
        String resposta = mvc.perform(get("/api/usuarios/{id}/recomendacoes", usuario)
                        .param("personalizar", "true").with(user(usuario)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.origem").value("HISTORICO_E_CURTIDAS"))
                .andExpect(jsonPath("$.itens[0].musicaId").value(91002))
                .andReturn().getResponse().getContentAsString();
        assertThat(new ObjectMapper().readTree(resposta).path("itens").size()).isEqualTo(1);
    }

    @Test
    void semHistoricoUsaPopularesEComHistoricoSemParesUsaGeneroFavorito() throws Exception {
        long usuario = 93001L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Novo', 'ia-novo@teste.local', 'x', DATE '2000-01-01')", usuario);
        jdbc.update("INSERT INTO artista (id, nome) VALUES (93001, 'Artista novo')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (93001, 'Album novo', 93001)");
        jdbc.update("INSERT INTO genero (id, nome) VALUES (93001, 'Genero novo')");
        jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (93001, 'Ouvida', 180, 93001, 93001)");
        jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (93002, 'Outra do genero', 180, 93001, 93001)");
        mvc.perform(get("/api/usuarios/{id}/recomendacoes", usuario).param("personalizar", "true")
                        .param("limite", "1").with(user(usuario)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.origem").value("POPULARES"));
        jdbc.update("INSERT INTO historico_reproducao (usuario_id, musica_id) VALUES (?, 93001)", usuario);
        mvc.perform(get("/api/usuarios/{id}/recomendacoes", usuario).param("personalizar", "true")
                        .param("limite", "1").with(user(usuario)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.origem").value("GENERO_FAVORITO"))
                .andExpect(jsonPath("$.itens[0].musicaId").value(93002));
        mvc.perform(get("/api/usuarios/{id}/recomendacoes", usuario).param("limite", "0")
                        .with(user(usuario)))
                .andExpect(status().isBadRequest());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor user(long id) {
        return jwt().jwt(token -> token.subject(Long.toString(id)))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
