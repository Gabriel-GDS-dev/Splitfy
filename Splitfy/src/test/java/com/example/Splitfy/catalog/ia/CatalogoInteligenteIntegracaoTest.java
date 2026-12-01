package com.example.Splitfy.catalog.ia;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CatalogoInteligenteIntegracaoTest {
    static final String ALBUM = "a0000000-0000-0000-0000-000000000001";
    static final String ARTISTA = "a0000000-0000-0000-0000-000000000002";
    static final String FAIXA = "a0000000-0000-0000-0000-000000000003";
    static final String OUTRA = "a0000000-0000-0000-0000-000000000004";
    @Autowired JdbcTemplate jdbc;
    @Autowired ImportacaoService importacao;
    @Autowired GeneroInteligenteService genero;
    @Autowired BuscaInteligenteService busca;
    @Autowired MockMvc mvc;
    @Autowired jakarta.persistence.EntityManager entityManager;
    @MockitoBean CatalogoExternoClient externo;
    @MockitoBean CatalogoIaClient ia;
    @MockitoBean com.example.Splitfy.catalog.service.BuscaMusicalService buscaFontes;
    @BeforeEach void preparar() {
        jdbc.update("INSERT INTO usuario(id,nome,email,senha_hash,data_nascimento,role) VALUES (87651,'Teste IA','ia@teste.local','hash','2000-01-01','ADMIN')");
        when(ia.gerarJson(anyString(), anyString(), anyMap(), anyMap())).thenReturn(Optional.empty());
        when(externo.listarAlbuns(ARTISTA)).thenReturn(List.of(ALBUM));
        when(externo.obterAlbumComFaixas(ALBUM)).thenReturn(album(List.of(faixa(FAIXA, "Faixa IA", 180000))));
    }
    static CatalogoExternoClient.Faixa faixa(String id, String titulo, Integer ms) {
        return new CatalogoExternoClient.Faixa(id, titulo, 1, ms, List.of("rock"));
    }
    static CatalogoExternoClient.AlbumExterno album(List<CatalogoExternoClient.Faixa> faixas) {
        return new CatalogoExternoClient.AlbumExterno(ALBUM, "Album IA", 2000, ARTISTA, "Artista IA", null, List.of("rock"), faixas);
    }
    static ImportacaoService.Pedido pedido() { return new ImportacaoService.Pedido("ALBUM", "MUSICBRAINZ", ALBUM, List.of(ALBUM), false, false); }
    long importar() { var p = importacao.iniciar(pedido(), 87651); importacao.continuar(p.id()); return p.id(); }
    long musica() { return jdbc.queryForObject("SELECT id FROM musica WHERE id_externo=?", Long.class, FAIXA); }
    @Test void previaNaoGravaEReimportacaoNaoDuplica() {
        int antes = jdbc.queryForObject("SELECT COUNT(*) FROM musica", Integer.class);
        int artistasAntes = jdbc.queryForObject("SELECT COUNT(*) FROM artista", Integer.class);
        assertThat(importacao.previa(pedido()).totais()).containsEntry("faixasNovas", 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artista", Integer.class)).isEqualTo(artistasAntes);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM musica", Integer.class)).isEqualTo(antes);
        var primeira = importacao.buscar(importar());
        assertThat(primeira.status()).isEqualTo("CONCLUIDA"); assertThat(primeira.faixasCriadas()).isEqualTo(1);
        assertThat(importacao.continuar(primeira.id())).isEqualTo(primeira);
        var segunda = importacao.buscar(importar());
        assertThat(segunda.faixasCriadas()).isZero(); assertThat(segunda.faixasIgnoradas()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM musica", Integer.class)).isEqualTo(antes + 1);
        assertThat(importacao.previa(pedido()).albuns().getFirst().jaCadastrado()).isTrue();
    }
    @Test void faixaSemDuracaoNaoDerrubaAsDemais() {
        when(externo.obterAlbumComFaixas(ALBUM)).thenReturn(album(List.of(faixa(FAIXA, "Boa", 123000), faixa(OUTRA, "Problema", null))));
        var p = importacao.buscar(importar());
        assertThat(p.status()).isEqualTo("CONCLUIDA_COM_ERROS"); assertThat(p.faixasCriadas()).isEqualTo(1);
        assertThat(p.erros()).anySatisfy(e -> assertThat(e.mensagem()).contains("Duracao"));
    }
    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void savepointRecuperaErroRealDeBancoSemPerderAsOutrasFaixas() {
        jdbc.execute("ALTER TABLE musica ADD CONSTRAINT teste_faixa_ia CHECK (titulo <> 'Erro SQL IA')");
        try {
            when(externo.obterAlbumComFaixas(ALBUM)).thenReturn(album(List.of(faixa(OUTRA, "Erro SQL IA", 123000), faixa(FAIXA, "Boa", 123000))));
            var p = importacao.buscar(importar());
            assertThat(p.status()).isEqualTo("CONCLUIDA_COM_ERROS"); assertThat(p.faixasCriadas()).isEqualTo(1);
            assertThat(musica()).isPositive();
        } finally {
            jdbc.execute("ALTER TABLE musica DROP CONSTRAINT teste_faixa_ia");
            jdbc.update("DELETE FROM musica WHERE id_externo IN (?,?)", FAIXA, OUTRA);
            jdbc.update("DELETE FROM catalogo_importacao_referencia WHERE id_externo IN (?,?)", ALBUM, ARTISTA);
            jdbc.update("DELETE FROM album WHERE titulo='Album IA' AND artista_id IN (SELECT id FROM artista WHERE nome='Artista IA')");
            jdbc.update("DELETE FROM artista WHERE nome='Artista IA'");
            jdbc.update("DELETE FROM importacao_erro WHERE importacao_id IN (SELECT id FROM importacao WHERE criado_por=87651)");
            jdbc.update("DELETE FROM importacao_item WHERE importacao_id IN (SELECT id FROM importacao WHERE criado_por=87651)");
            jdbc.update("DELETE FROM importacao WHERE criado_por=87651");
            jdbc.update("DELETE FROM usuario WHERE id=87651");
        }
    }
    @Test void cancelamentoPreservaEstadoENaoConsultaCatalogo() {
        var p = importacao.iniciar(pedido(), 87651);
        assertThat(importacao.cancelar(p.id()).status()).isEqualTo("CANCELADA");
        assertThat(importacao.continuar(p.id()).status()).isEqualTo("CANCELADA");
        verify(externo, never()).obterAlbumComFaixas(anyString());
    }
    @Test void indisponibilidadeDoCatalogoViraFalhaConsultavel() {
        when(externo.obterAlbumComFaixas(ALBUM)).thenThrow(new CatalogoIaException(503, "CATALOGO_INDISPONIVEL", "Fonte indisponivel"));
        var p = importacao.buscar(importar());
        assertThat(p.status()).isEqualTo("FALHOU"); assertThat(p.erros()).hasSize(1);
    }
    @Test void generoPorTagsSugereSemAlterarEAplicaQuandoConfirmado() {
        long rock = JdbcIds.inserir(jdbc, "INSERT INTO genero(nome) VALUES (?)", "Rock");
        importar(); long id = musica();
        long anterior = jdbc.queryForObject("SELECT genero_id FROM musica WHERE id=?", Long.class, id);
        var s = genero.classificar(id, false);
        assertThat(s.origem()).isEqualTo("TAGS"); assertThat(s.sugestao().id()).isEqualTo(rock);
        assertThat(jdbc.queryForObject("SELECT genero_id FROM musica WHERE id=?", Long.class, id)).isEqualTo(anterior);
        assertThat(genero.classificar(id, true).aplicado()).isTrue();
        assertThat(jdbc.queryForObject("SELECT genero_id FROM musica WHERE id=?", Long.class, id)).isEqualTo(rock);
        verifyNoInteractions(ia);
    }
    @Test void generoInventadoOuBaixaConfiancaUsaPadraoExistente() {
        importar(); long id = musica();
        when(ia.gerarJson(anyString(), anyString(), anyMap(), anyMap())).thenReturn(Optional.of(JsonMapper.builder().build().readTree("{\"generoId\":99999999,\"confianca\":0.95}")));
        var s = genero.classificar(id, false);
        assertThat(s.origem()).isEqualTo("PADRAO"); assertThat(s.sugestao().nome()).isEqualTo("Sem classificação");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM genero WHERE id=?", Integer.class, s.sugestao().id())).isEqualTo(1);
        long jazz = JdbcIds.inserir(jdbc, "INSERT INTO genero(nome) VALUES (?)", "Jazz");
        when(ia.gerarJson(anyString(), anyString(), anyMap(), anyMap())).thenReturn(Optional.of(JsonMapper.builder().build().readTree("{\"generoId\":" + jazz + ",\"confianca\":0.5}")));
        assertThat(genero.classificar(id, false).origem()).isEqualTo("PADRAO");
    }
    @Test void buscaAplicaGeneroArtistaETermoEReutilizaInterpretacao() {
        long rock = JdbcIds.inserir(jdbc, "INSERT INTO genero(nome) VALUES (?)", "Rock"); importar();
        jdbc.update("UPDATE musica SET genero_id=? WHERE id=?", rock, musica());
        var node = JsonMapper.builder().build().readTree("{\"termos\":[\"Faixa\"],\"generos\":[\"Rock\"],\"artistas\":[\"Artista IA\"]}");
        when(ia.gerarJson(eq("busca_inteligente"), anyString(), anyMap(), anyMap())).thenReturn(Optional.of(node));
        var r = busca.buscar("rock do artista IA para teste de cache", 20);
        assertThat(r.usouIa()).isTrue(); assertThat(r.resultados()).extracting(m -> m.id()).contains(musica());
        busca.buscar("rock do artista IA para teste de cache", 1);
        verify(ia, times(1)).gerarJson(eq("busca_inteligente"), anyString(), anyMap(), anyMap());
    }
    @Test void buscaSemIaOuComFiltroInvalidoUsaTituloEValidaLimite() {
        importar(); assertThat(busca.buscar("Faixa IA", 20).usouIa()).isFalse();
        assertThat(busca.buscar("Faixa IA", 20).resultados()).hasSize(1);
        when(ia.gerarJson(anyString(), anyString(), anyMap(), anyMap())).thenReturn(Optional.of(JsonMapper.builder().build().readTree("{\"termos\":[],\"generos\":[\"inventado\"],\"artistas\":[]}")));
        assertThat(busca.buscar("Faixa IA", 20).usouIa()).isFalse();
        assertThatThrownBy(() -> busca.buscar("teste", 0)).isInstanceOf(CatalogoIaException.class);
    }
    @Test void permissoesContratosHttpEEntradasInvalidas() throws Exception {
        var user = jwt().jwt(j -> j.subject("87651")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var admin = jwt().jwt(j -> j.subject("87651")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        String body = "{\"tipo\":\"ALBUM\",\"fonte\":\"MUSICBRAINZ\",\"idExterno\":\"" + ALBUM + "\"}";
        mvc.perform(post("/api/importacoes").contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        for (String rota : List.of("/api/importacoes", "/api/importacoes/previa", "/api/importacoes/1/continuar", "/api/musicas/1/classificar-genero"))
            mvc.perform(post(rota).with(user).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(get("/api/importacoes/1").with(user)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/importacoes/1").with(user)).andExpect(status().isForbidden());
        mvc.perform(post("/api/musicas/busca-inteligente").with(user).contentType("application/json").content("{\"consulta\":\"teste\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.usouIa").value(false));
        mvc.perform(post("/api/importacoes/previa").with(admin).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totais.faixasNovas").value(1));
        mvc.perform(post("/api/importacoes").with(admin).contentType("application/json").content(body))
                .andExpect(status().isAccepted()).andExpect(header().exists("Location")).andExpect(jsonPath("$.status").value("PENDENTE"));
        mvc.perform(post("/api/importacoes/previa").with(admin).contentType("application/json").content(body.replace(ALBUM, "invalido")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"));
        mvc.perform(get("/api/importacoes/99999999").with(admin)).andExpect(status().isNotFound());
    }
    @Test void albumForaDoArtistaNaoPodeSerImportado() {
        assertThatThrownBy(() -> importacao.iniciar(new ImportacaoService.Pedido("ARTISTA", "MUSICBRAINZ", ARTISTA, List.of(OUTRA), false, false), 87651))
                .isInstanceOf(CatalogoIaException.class).hasMessageContaining("nao pertence");
    }
    @Test void processaUmAlbumPorChamadaESomaProgresso() {
        String outroAlbum = "a0000000-0000-0000-0000-000000000005";
        when(externo.listarAlbuns(ARTISTA)).thenReturn(List.of(ALBUM, outroAlbum));
        when(externo.obterAlbumComFaixas(outroAlbum)).thenReturn(new CatalogoExternoClient.AlbumExterno(outroAlbum, "Outro album IA", 2001,
                ARTISTA, "Artista IA", null, List.of(), List.of(faixa(OUTRA, "Outra faixa IA", 100000))));
        var p = importacao.iniciar(new ImportacaoService.Pedido("ARTISTA", "MUSICBRAINZ", ARTISTA, List.of(ALBUM, outroAlbum), false, false), 87651);
        var primeiro = importacao.continuar(p.id());
        assertThat(primeiro.status()).isEqualTo("EM_ANDAMENTO"); assertThat(primeiro.albunsProcessados()).isEqualTo(1);
        var segundo = importacao.continuar(p.id());
        assertThat(segundo.status()).isEqualTo("CONCLUIDA"); assertThat(segundo.faixasCriadas()).isEqualTo(2);
        assertThat(segundo.albunsProcessados()).isEqualTo(2);
    }
    @Test void iaPodeSugerirGeneroExistenteComAltaConfianca() {
        importar(); long id = musica();
        long jazz = JdbcIds.inserir(jdbc, "INSERT INTO genero(nome) VALUES (?)", "Jazz");
        when(ia.gerarJson(eq("genero"), anyString(), anyMap(), anyMap())).thenReturn(Optional.of(
                JsonMapper.builder().build().readTree("{\"generoId\":" + jazz + ",\"confianca\":0.82}")));
        var s = genero.classificar(id, true);
        assertThat(s.sugestao().id()).isEqualTo(jazz); assertThat(s.confianca()).isEqualTo(0.82);
        assertThat(s.origem()).isEqualTo("TAGS_E_IA"); assertThat(s.aplicado()).isTrue();
    }
    @Test void cotaEsgotadaRetorna429NoContratoHttp() throws Exception {
        when(ia.gerarJson(anyString(), anyString(), anyMap(), anyMap())).thenThrow(new CatalogoIaException(429, "LIMITE_IA", "Limite diario de IA atingido."));
        mvc.perform(post("/api/musicas/busca-inteligente").with(jwt().jwt(j -> j.subject("87651")))
                        .contentType("application/json").content("{\"consulta\":\"consulta para esgotar cota\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.codigo").value("LIMITE_IA"));
    }

    private com.example.Splitfy.catalog.service.BuscaMusicalService.Resposta linksEncontrados() {
        var youtube = new com.example.Splitfy.catalog.service.BuscaMusicalService.Resultado("YOUTUBE", "Faixa IA Official Audio", "Artista IA - Topic", "Album IA", "https://www.youtube.com/watch?v=abcdefghijk", null, 180);
        var spotify = new com.example.Splitfy.catalog.service.BuscaMusicalService.Resultado("SPOTIFY", "Faixa IA", "Artista IA", "Album IA", "https://open.spotify.com/track/1234567890123456789012", null, 180);
        return new com.example.Splitfy.catalog.service.BuscaMusicalService.Resposta(List.of(youtube, spotify), List.of(), true, true);
    }
    @Test void importacaoBuscaLinksPorPadraoESalvaYoutubeESpotify() {
        when(buscaFontes.buscar("Artista IA Faixa IA")).thenReturn(linksEncontrados());
        var pedido = new ImportacaoService.Pedido("ALBUM", "MUSICBRAINZ", ALBUM, List.of(ALBUM), null, false);
        var job = importacao.iniciar(pedido, 87651);
        var fim = importacao.continuar(job.id());
        assertThat(fim.status()).isEqualTo("CONCLUIDA");
        var row = jdbc.queryForMap("SELECT youtube_url,spotify_url FROM musica WHERE id=?", musica());
        assertThat(row.get("youtube_url")).isEqualTo("https://www.youtube.com/watch?v=abcdefghijk");
        assertThat(row.get("spotify_url")).isEqualTo("https://open.spotify.com/track/1234567890123456789012");
        verify(buscaFontes).buscar("Artista IA Faixa IA");
    }
    @Test void reimportacaoRecuperaLinksDeFaixaExistenteSemDuplicar() {
        importar(); long id = musica();
        when(buscaFontes.buscar(anyString())).thenReturn(linksEncontrados());
        var job = importacao.iniciar(new ImportacaoService.Pedido("ALBUM", "MUSICBRAINZ", ALBUM, List.of(ALBUM), true, false), 87651);
        var fim = importacao.continuar(job.id());
        assertThat(fim.faixasCriadas()).isZero(); assertThat(fim.faixasIgnoradas()).isEqualTo(1);
        assertThat(musica()).isEqualTo(id);
        assertThat(jdbc.queryForObject("SELECT youtube_url FROM musica WHERE id=?", String.class,id)).contains("abcdefghijk");
        reset(buscaFontes);
        var segundo = importacao.iniciar(new ImportacaoService.Pedido("ALBUM", "MUSICBRAINZ", ALBUM, List.of(ALBUM), true, false), 87651);
        importacao.continuar(segundo.id()); verifyNoInteractions(buscaFontes);
    }
    @Test void semLinksImportacaoPreservaFaixaEInformaAviso() {
        when(buscaFontes.buscar(anyString())).thenReturn(new com.example.Splitfy.catalog.service.BuscaMusicalService.Resposta(List.of(), List.of("YouTube sem cota"), false, true));
        var job = importacao.iniciar(new ImportacaoService.Pedido("ALBUM", "MUSICBRAINZ", ALBUM, List.of(ALBUM), true, false), 87651);
        var fim = importacao.continuar(job.id());
        assertThat(fim.status()).isEqualTo("CONCLUIDA_COM_ERROS"); assertThat(fim.faixasCriadas()).isEqualTo(1);
        assertThat(fim.erros()).extracting(e -> e.mensagem()).anyMatch(m -> m.contains("sem cota"));
        assertThat(jdbc.queryForObject("SELECT youtube_url FROM musica WHERE id=?", String.class,musica())).isNull();
    }
    @Test void resolverFontesExigeAdminEReaproveitaLinksSalvos() throws Exception {
        importar(); long id=musica();
        when(buscaFontes.buscar(anyString())).thenReturn(linksEncontrados());
        var user=jwt().jwt(j -> j.subject("87651")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var admin=jwt().jwt(j -> j.subject("87651")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(post("/api/musicas/"+id+"/resolver-fontes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/musicas/"+id+"/resolver-fontes").with(user)).andExpect(status().isForbidden());
        mvc.perform(post("/api/musicas/"+id+"/resolver-fontes").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.musica.youtubeUrl").value("https://www.youtube.com/watch?v=abcdefghijk"));
        // O serviço retorna os links já salvos, sem nova consulta externa.
        entityManager.clear();
        mvc.perform(post("/api/musicas/"+id+"/resolver-fontes").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.musica.youtubeUrl").value("https://www.youtube.com/watch?v=abcdefghijk"));
        verify(buscaFontes,times(1)).buscar(anyString());
        mvc.perform(post("/api/musicas/999999999/resolver-fontes").with(admin)).andExpect(status().isNotFound());
    }
}
