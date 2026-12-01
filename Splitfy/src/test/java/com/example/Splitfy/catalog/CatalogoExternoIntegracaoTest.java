package com.example.Splitfy.catalog;

import com.example.Splitfy.catalog.entity.Album;
import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.exception.CatalogoExternoException;
import com.example.Splitfy.catalog.externo.AlbumImportService;
import com.example.Splitfy.catalog.externo.ArtistaImportService;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumComFaixas;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumExterno;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.ArtistaExterno;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.FaixaExterna;
import com.example.Splitfy.ia.IaException;
import com.example.Splitfy.ia.IaService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Nenhum teste chama o MusicBrainz ou a IA de verdade: os dois são substituídos por mocks.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CatalogoExternoIntegracaoTest {

    private static final String MB = "MUSICBRAINZ";
    private static final String RADIOHEAD = "a74b1b7f-71a5-4011-9441-d0b5e4122711";
    private static final String OUTRO = "0383dadf-2a4e-4d10-a46a-e9e041da8eb3";
    private static final String OK_COMPUTER = "b1392450-e666-3926-a536-22c65f834433";
    private static final String KID_A = "ad8a6e3f-34d6-4b1e-9e1b-79d0a9b3b8a1";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ArtistaImportService artistaImportService;
    @Autowired AlbumImportService albumImportService;
    @PersistenceContext EntityManager entityManager;

    @MockitoBean CatalogoExternoClient client;
    @MockitoBean IaService iaService;

    private final ArtistaExterno radiohead = new ArtistaExterno(MB, RADIOHEAD, "Radiohead", "GB", null, "1991");
    private final AlbumExterno okComputer = new AlbumExterno(MB, OK_COMPUTER, "OK Computer", 1997,
            "https://coverartarchive.org/release-group/" + OK_COMPUTER + "/front", RADIOHEAD, "Radiohead");
    private final AlbumExterno kidA = new AlbumExterno(MB, KID_A, "Kid A", 2000, null, RADIOHEAD, "Radiohead");

    @BeforeEach
    void dadosLocais() {
        // Radiohead cadastrado à mão (sem id externo), com acento/maiúsculas diferentes, e um álbum.
        jdbc.update("INSERT INTO artista (id, nome) VALUES (96001, 'RádioHead')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (96001, 'OK Computer (Remastered)', 96001)");
        when(client.fonte()).thenReturn(MB);
    }

    @Test
    void endpointsExigemAdmin() throws Exception {
        mvc.perform(get("/api/catalogo-externo/artistas").param("q", "Radiohead")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/catalogo-externo/artistas").param("q", "Radiohead").with(usuario()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/catalogo-externo/albuns/" + OK_COMPUTER).with(usuario())).andExpect(status().isForbidden());
        mvc.perform(get("/api/artistas/duplicatas").with(usuario())).andExpect(status().isForbidden());
        mvc.perform(post("/api/artistas/mesclar").with(usuario()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"origemId\":1,\"destinoId\":2}")).andExpect(status().isForbidden());
        // O CRUD comum de artista continua aberto para USER.
        mvc.perform(get("/api/artistas/96001").with(usuario())).andExpect(status().isOk());
        verify(client, never()).buscarArtistas(anyString());
    }

    @Test
    void buscaMarcaJaCadastradoPeloNomeEDepoisPeloIdExterno() throws Exception {
        when(client.buscarArtistas("Radiohead")).thenReturn(List.of(
                radiohead, new ArtistaExterno(MB, OUTRO, "Radiohead Tribute", "BR", "banda cover", null)));

        mvc.perform(get("/api/catalogo-externo/artistas").param("q", "Radiohead").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idExterno").value(RADIOHEAD))
                .andExpect(jsonPath("$[0].jaCadastrado").value(true))
                .andExpect(jsonPath("$[0].idLocal").value(96001))
                .andExpect(jsonPath("$[1].jaCadastrado").value(false))
                .andExpect(jsonPath("$[1].idLocal").doesNotExist());

        // resolverOuCriar reaproveita o cadastro manual e passa a guardar o id externo.
        Artista primeiro = artistaImportService.resolverOuCriar(radiohead);
        Artista segundo = artistaImportService.resolverOuCriar(radiohead);
        assertThat(primeiro.getId()).isEqualTo(96001L).isEqualTo(segundo.getId());
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT id_externo FROM artista WHERE id = 96001", String.class)).isEqualTo(RADIOHEAD);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artista WHERE id_externo = ?", Long.class, RADIOHEAD)).isEqualTo(1);

        mvc.perform(get("/api/catalogo-externo/artistas").param("q", "Radiohead").with(admin()))
                .andExpect(jsonPath("$[0].idLocal").value(96001));
    }

    @Test
    void resolverOuCriarArtistaNovoEIdempotente() {
        ArtistaExterno novo = new ArtistaExterno(MB, OUTRO, "Banda Nova", "BR", null, "2001-05-10");

        Artista criado = artistaImportService.resolverOuCriar(novo);
        Artista denovo = artistaImportService.resolverOuCriar(novo);
        entityManager.flush();

        assertThat(criado.getId()).isNotNull().isEqualTo(denovo.getId());
        assertThat(criado.getFonteExterna()).isEqualTo(MB);
        assertThat(criado.getPais()).isEqualTo("BR");
        assertThat(criado.getInicioCarreira()).hasToString("2001-05-10");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artista WHERE id_externo = ?", Long.class, OUTRO)).isEqualTo(1);
    }

    @Test
    void resolverOuCriarAlbumReaproveitaTituloSemEdicaoENaoDuplica() {
        Artista artista = artistaImportService.resolverOuCriar(radiohead);

        Album ok1 = albumImportService.resolverOuCriar(okComputer, artista);
        Album ok2 = albumImportService.resolverOuCriar(okComputer, artista);
        Album kid1 = albumImportService.resolverOuCriar(kidA, artista);
        Album kid2 = albumImportService.resolverOuCriar(kidA, artista);
        entityManager.flush();

        // "OK Computer (Remastered)" cadastrado à mão foi reconhecido e vinculado; "Kid A" foi criado uma vez só.
        assertThat(ok1.getId()).isEqualTo(96001L).isEqualTo(ok2.getId());
        assertThat(ok1.getAnoLancamento()).isEqualTo(1997);
        assertThat(ok1.getCapaUrl()).contains("coverartarchive.org");
        assertThat(kid1.getId()).isNotEqualTo(96001L).isEqualTo(kid2.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM album WHERE artista_id = 96001", Long.class)).isEqualTo(2);
    }

    @Test
    void listarAlbunsEObterAlbumMarcamJaCadastrado() throws Exception {
        artistaImportService.resolverOuCriar(radiohead);
        when(client.listarAlbuns(RADIOHEAD)).thenReturn(List.of(okComputer, kidA));
        when(client.obterAlbumComFaixas(KID_A)).thenReturn(new AlbumComFaixas(kidA, radiohead, "edicao-1",
                List.of(new FaixaExterna(1, 1, "Everything in Its Right Place", 251000, "rec-1"),
                        new FaixaExterna(1, 2, "Kid A", 284000, "rec-2"))));

        mvc.perform(get("/api/catalogo-externo/artistas/{id}/albuns", RADIOHEAD).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].titulo").value("OK Computer"))
                .andExpect(jsonPath("$[0].jaCadastrado").value(true))
                .andExpect(jsonPath("$[0].idLocal").value(96001))
                .andExpect(jsonPath("$[1].jaCadastrado").value(false));

        mvc.perform(get("/api/catalogo-externo/albuns/{id}", KID_A).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.album.titulo").value("Kid A"))
                .andExpect(jsonPath("$.album.jaCadastrado").value(false))
                .andExpect(jsonPath("$.artista.jaCadastrado").value(true))
                .andExpect(jsonPath("$.artista.idLocal").value(96001))
                .andExpect(jsonPath("$.totalFaixas").value(2))
                .andExpect(jsonPath("$.faixas[1].duracaoMs").value(284000));
        // Consultar não grava nada.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM album WHERE titulo = 'Kid A'", Long.class)).isZero();
    }

    @Test
    void falhaDoCatalogoExternoViraErroComCodigo() throws Exception {
        when(client.buscarArtistas("Radiohead")).thenThrow(CatalogoExternoException.indisponivel());
        when(client.listarAlbuns("x")).thenThrow(CatalogoExternoException.parametroInvalido("Id externo inválido"));

        mvc.perform(get("/api/catalogo-externo/artistas").param("q", "Radiohead").with(admin()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("CATALOGO_EXTERNO_INDISPONIVEL"))
                .andExpect(jsonPath("$.mensagem").exists());
        mvc.perform(get("/api/catalogo-externo/artistas/x/albuns").with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PARAMETRO_INVALIDO"));
    }

    @Test
    void duplicatasListaParesEDegradaSemIa() throws Exception {
        jdbc.update("INSERT INTO artista (id, nome, pais) VALUES (96011, 'Titãs', 'Brasil')");
        jdbc.update("INSERT INTO artista (id, nome) VALUES (96012, 'titas')");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (96011, 'Cabeça Dinossauro', 96011)");
        // Homônimos com ids externos diferentes na mesma fonte não são duplicatas.
        jdbc.update("INSERT INTO artista (id, nome, fonte_externa, id_externo) VALUES (96013, 'Nirvana', 'MUSICBRAINZ', 'n-1')");
        jdbc.update("INSERT INTO artista (id, nome, fonte_externa, id_externo) VALUES (96014, 'Nirvana', 'MUSICBRAINZ', 'n-2')");
        when(iaService.gerarJson(anyLong(), anyBoolean(), anyString(), anyString(), any(), any()))
                .thenThrow(IaException.desabilitada());

        mvc.perform(get("/api/artistas/duplicatas").param("limiar", "0.9").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96011 && @.artistaB.id == 96012)].similaridade").value(1.0))
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96011)].classificacao").value("PROVAVEL"))
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96011)].destinoSugeridoId").value(96011))
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96013)]").isEmpty())
                .andExpect(jsonPath("$.iaConsultada").value(false));

        // Com usarIa=true e IA desligada, a lista vem igual e só aparece o aviso (nunca 500).
        jdbc.update("INSERT INTO artista (id, nome) VALUES (96015, 'Radiohed')");
        mvc.perform(get("/api/artistas/duplicatas").param("limiar", "0.8").param("usarIa", "true").with(admin(96099)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avisoIa").value("IA_DESABILITADA"))
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96001 && @.artistaB.id == 96015)].classificacao").value("REVISAR"));

        mvc.perform(get("/api/artistas/duplicatas").param("limiar", "2").with(admin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicatasUsaIaSomenteComoSugestaoValidada() throws Exception {
        jdbc.update("INSERT INTO artista (id, nome) VALUES (96021, 'Radiohed')");
        var resposta = JsonMapper.builder().build().readTree("""
                {"avaliacoes":[{"par":0,"mesmoArtista":true,"confianca":1.7,"motivo":"Erro de digitação."},
                               {"par":99,"mesmoArtista":true,"confianca":1,"motivo":"par inventado"}]}""");
        when(iaService.gerarJson(eq(96099L), eq(true), eq("duplicatas-artista"), anyString(), any(), any()))
                .thenReturn(resposta);

        mvc.perform(get("/api/artistas/duplicatas").param("limiar", "0.8").param("usarIa", "true").with(admin(96099)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iaConsultada").value(true))
                .andExpect(jsonPath("$.avisoIa").doesNotExist())
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96001 && @.artistaB.id == 96021)].sugestaoIa.mesmoArtista").value(true))
                // Confiança fora de 0..1 é limitada.
                .andExpect(jsonPath("$.pares[?(@.artistaA.id == 96001 && @.artistaB.id == 96021)].sugestaoIa.confianca").value(1.0));
        // Sugestão não altera o banco.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artista WHERE id IN (96001, 96021)", Long.class)).isEqualTo(2);
    }

    @Test
    void mesclarMoveAlbunsExcluiOrigemETransfereIdExterno() throws Exception {
        jdbc.update("INSERT INTO artista (id, nome, fonte_externa, id_externo) VALUES (96031, 'Radio Head', 'MUSICBRAINZ', ?)", RADIOHEAD);
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (96031, 'OK Computer', 96031)");
        jdbc.update("INSERT INTO album (id, titulo, artista_id) VALUES (96032, 'Kid A', 96031)");

        mvc.perform(post("/api/artistas/mesclar").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"origemId\":96031,\"destinoId\":96001}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destino.id").value(96001))
                .andExpect(jsonPath("$.origemExcluidaId").value(96031))
                .andExpect(jsonPath("$.albunsMovidos").value(2))
                .andExpect(jsonPath("$.avisos.length()").value(1))
                .andExpect(jsonPath("$.avisos[0]").value(org.hamcrest.Matchers.containsString("OK Computer")));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM album WHERE artista_id = 96001", Long.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artista WHERE id = 96031", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT id_externo FROM artista WHERE id = 96001", String.class)).isEqualTo(RADIOHEAD);

        // Mesclar de novo não quebra: a origem já não existe.
        mvc.perform(post("/api/artistas/mesclar").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"origemId\":96031,\"destinoId\":96001}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/artistas/mesclar").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"origemId\":96001,\"destinoId\":96001}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/artistas/mesclar").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"origemId\":null,\"destinoId\":96001}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void swaggerTemGrupoIaEImportacao() throws Exception {
        mvc.perform(get("/v3/api-docs/ia-e-importacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/catalogo-externo/artistas'].get").exists())
                .andExpect(jsonPath("$.paths['/api/catalogo-externo/artistas/{idExterno}/albuns'].get").exists())
                .andExpect(jsonPath("$.paths['/api/catalogo-externo/albuns/{idExterno}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/artistas/duplicatas'].get").exists())
                .andExpect(jsonPath("$.paths['/api/artistas/mesclar'].post.security").exists());
    }

    private static RequestPostProcessor usuario() {
        return jwt().jwt(t -> t.subject("96098")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static RequestPostProcessor admin() {
        return admin(96099);
    }

    private static RequestPostProcessor admin(long id) {
        return jwt().jwt(t -> t.subject(Long.toString(id))).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
