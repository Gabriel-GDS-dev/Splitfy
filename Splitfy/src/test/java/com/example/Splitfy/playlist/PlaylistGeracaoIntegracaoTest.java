package com.example.Splitfy.playlist;

import com.example.Splitfy.ia.IaClient;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"splitfy.ia.enabled=true", "splitfy.ia.api-key=chave-falsa"})
@AutoConfigureMockMvc
class PlaylistGeracaoIntegracaoTest {
    private static final long USUARIO = 94001L;
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean IaClient client;

    @BeforeEach
    void catalogo() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM usuario WHERE id = ?", Long.class, USUARIO) > 0) return;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Victor', 'playlist-ia@teste.local', 'x', DATE '2000-01-01')", USUARIO);
        jdbc.update("INSERT INTO artista (id, nome) VALUES (94001, 'Banda Gerador')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (94001, 'Album Gerador', 94001)");
        jdbc.update("INSERT INTO genero (id, nome) VALUES (94001, 'Metal gerador')");
        for (int i = 1; i <= 6; i++) {
            jdbc.update("INSERT INTO musica (id, titulo, duracao_segundos, album_id, genero_id) VALUES (?, ?, 200, 94001, 94001)",
                    94000 + i, "Faixa gerador " + i);
        }
    }

    @Test
    void rascunhoSoTemMusicasDoCatalogoSemRepetidasENaQuantidadePedida() throws Exception {
        when(client.gerarJson(anyString(), any(), any(), anyString())).thenReturn(new IaClient.Resultado(
                JSON.readTree("{\"nome\":\"Treino pesado\",\"descricao\":\"Para suar\",\"ids\":[94002,999999,94002,94003]}"), 50, 20));

        String corpo = mvc.perform(post("/api/playlists/gerar").with(usuario())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"metal gerador para treino\",\"quantidade\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usouIa").value(true))
                .andExpect(jsonPath("$.nomeSugerido").value("Treino pesado"))
                .andExpect(jsonPath("$.musicas[0].id").value(94002))
                .andExpect(jsonPath("$.musicas[1].id").value(94003))
                .andReturn().getResponse().getContentAsString();

        JsonNode musicas = JSON.readTree(corpo).path("musicas");
        assertThat(musicas.size()).isEqualTo(5);
        Set<Long> ids = new HashSet<>();
        for (JsonNode musica : musicas) {
            long id = musica.path("id").asLong();
            assertThat(id).isNotEqualTo(999999L);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM musica WHERE id = ?", Long.class, id)).isEqualTo(1);
            ids.add(id);
        }
        assertThat(ids).hasSize(5);
        // O rascunho não grava playlist.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM playlist WHERE usuario_id = ?", Long.class, USUARIO)).isZero();
    }

    @Test
    void falhaDaIaMontaRascunhoPorRegrasComAviso() throws Exception {
        when(client.gerarJson(anyString(), any(), any(), anyString())).thenThrow(new IllegalStateException("fora do ar"));
        mvc.perform(post("/api/playlists/gerar").with(usuario())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"banda gerador no domingo\",\"quantidade\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usouIa").value(false))
                .andExpect(jsonPath("$.aviso").value(org.hamcrest.Matchers.containsString("A IA não respondeu")))
                .andExpect(jsonPath("$.musicas.length()").value(5))
                .andExpect(jsonPath("$.musicas[0].artista").value("Banda Gerador"));
    }

    @Test
    void validaPedidoAutenticacaoEConteudoOfensivo() throws Exception {
        mvc.perform(post("/api/playlists/gerar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"rock\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/playlists/gerar").with(usuario()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"rock\",\"quantidade\":31}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/playlists/gerar").with(usuario()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/playlists/gerar").with(usuario()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"musicas pro meu chefe filho da puta\"}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.codigo").value("CONTEUDO_REJEITADO"));
        verify(client, never()).gerarJson(anyString(), any(), any(), anyString());
    }

    @Test
    void nomeDePlaylistOfensivoNaoEPublicadoESuspeitoFicaPrivadoEmRevisao() throws Exception {
        long dono = 94002L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Dono', 'playlist-mod@teste.local', 'x', DATE '2000-01-01')", dono);
        RequestPostProcessor token = jwt().jwt(t -> t.subject(Long.toString(dono)))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        mvc.perform(post("/api/playlists").with(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Seu filho da puta\",\"publica\":true,\"usuarioId\":" + dono + "}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.codigo").value("CONTEUDO_REJEITADO"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM playlist WHERE usuario_id = ?", Long.class, dono)).isZero();

        mvc.perform(post("/api/playlists").with(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Treino pesado\",\"publica\":true,\"usuarioId\":" + dono + ",\"geradaPorIa\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geradaPorIa").value(true))
                .andExpect(jsonPath("$.publica").value(true))
                .andExpect(jsonPath("$.moderacaoStatus").value("APROVADA"));
        verify(client, never()).gerarJson(anyString(), any(), any(), anyString());

        when(client.gerarJson(anyString(), any(), any(), anyString())).thenReturn(new IaClient.Resultado(
                JSON.readTree("{\"decisao\":\"EM_REVISAO\",\"categoria\":\"OFENSIVO\",\"motivo\":\"palavrao\"}"), 10, 5));
        mvc.perform(post("/api/playlists").with(token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Som da p0rra\",\"publica\":true,\"usuarioId\":" + dono + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geradaPorIa").value(false))
                .andExpect(jsonPath("$.publica").value(false))
                .andExpect(jsonPath("$.moderacaoStatus").value("EM_REVISAO"));
    }

    private static RequestPostProcessor usuario() {
        return jwt().jwt(t -> t.subject(Long.toString(USUARIO))).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
}
