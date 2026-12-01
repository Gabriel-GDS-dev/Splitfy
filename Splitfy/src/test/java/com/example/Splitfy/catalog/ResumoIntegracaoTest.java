package com.example.Splitfy.catalog;

import java.time.YearMonth;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ResumoIntegracaoTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    private org.springframework.test.web.servlet.request.RequestPostProcessor user(long id) {
        return jwt().jwt(t -> t.subject(Long.toString(id))).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
    @Test void resumoAtualizaNoMesESomenteDonoAcessa() throws Exception {
        long id = 990001;
        jdbc.update("INSERT INTO usuario(id,nome,email,senha_hash,data_nascimento) VALUES (?, 'Resumo', 'resumo@teste.local', 'x', DATE '2000-01-01')", id);
        String path = "/api/usuarios/" + id;
        mvc.perform(get(path + "/resumo").param("periodo",YearMonth.now().toString()).with(user(id+1))).andExpect(status().isForbidden());
        mvc.perform(get(path + "/perfil").with(user(id+1))).andExpect(status().isForbidden());
        mvc.perform(get(path + "/perfil/preferencia-ia").with(user(id))).andExpect(status().isOk()).andExpect(jsonPath("$.permitirPersonalizacao").value(false));
        mvc.perform(get(path + "/resumo").param("periodo","invalido").with(user(id))).andExpect(status().isBadRequest());
        mvc.perform(get(path + "/resumo").param("periodo",YearMonth.now().toString()).with(user(id))).andExpect(status().isOk()).andExpect(jsonPath("$.totalReproducoes").value(0));
        jdbc.update("INSERT INTO artista(id,nome) VALUES (990001,'Artista resumo')");
        jdbc.update("INSERT INTO album(id,titulo,artista_id) VALUES (990001,'Album resumo',990001)");
        jdbc.update("INSERT INTO genero(id,nome) VALUES (990001,'Genero resumo')");
        jdbc.update("INSERT INTO musica(id,titulo,duracao_segundos,album_id,genero_id) VALUES (990001,'Faixa resumo',180,990001,990001)");
        jdbc.update("INSERT INTO historico_reproducao(usuario_id,musica_id,reproduzido_em) VALUES (?,990001,?)", id, Timestamp.valueOf(LocalDateTime.now()));
        mvc.perform(get(path + "/resumo").param("periodo",YearMonth.now().toString()).with(user(id))).andExpect(status().isOk()).andExpect(jsonPath("$.totalReproducoes").value(1));
        mvc.perform(post(path + "/perfil").with(user(id)).contentType("application/json").content("{\"nomeExibicao\":\"Resumo\"}")).andExpect(status().isCreated());
        mvc.perform(put(path + "/perfil/preferencia-ia").with(user(id)).contentType("application/json").content("{\"permitirPersonalizacao\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.permitirPersonalizacao").value(true));
        mvc.perform(put(path + "/perfil/preferencia-ia").with(user(id+1)).contentType("application/json").content("{\"permitirPersonalizacao\":false}")).andExpect(status().isForbidden());
    }
}
