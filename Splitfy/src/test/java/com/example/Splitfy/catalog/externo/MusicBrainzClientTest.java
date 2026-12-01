package com.example.Splitfy.catalog.externo;

import com.example.Splitfy.catalog.exception.CatalogoExternoException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MusicBrainzClientTest {

    private static final String RADIOHEAD = "a74b1b7f-71a5-4011-9441-d0b5e4122711";
    private static final String OK_COMPUTER = "b1392450-e666-3926-a536-22c65f834433";

    private final List<HttpRequest> requisicoes = new ArrayList<>();
    private final List<Long> esperas = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private MusicBrainzClient cliente(Function<HttpRequest, HttpResponse<String>> servidor) throws Exception {
        HttpClient http = mock(HttpClient.class);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(inv -> {
            HttpRequest request = inv.getArgument(0);
            requisicoes.add(request);
            return servidor.apply(request);
        });
        return new MusicBrainzClient("https://mb.teste/ws/2", "contato@exemplo.com", 1000, http, esperas::add);
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> resposta(int status, String corpo) {
        HttpResponse<String> resposta = mock(HttpResponse.class);
        when(resposta.statusCode()).thenReturn(status);
        when(resposta.body()).thenReturn(corpo);
        return resposta;
    }

    @Test
    void buscarArtistasEnviaUserAgentRespeitaIntervaloEUsaCache() throws Exception {
        MusicBrainzClient client = cliente(r -> resposta(200, """
                {"artists":[{"id":"%s","name":"Radiohead","country":"GB","disambiguation":"","life-span":{"begin":"1991"}}]}
                """.formatted(RADIOHEAD)));

        var artistas = client.buscarArtistas("Radiohead");
        client.buscarArtistas("Radiohead");
        client.buscarArtistas("AC/DC");

        assertThat(artistas).singleElement().satisfies(a -> {
            assertThat(a.fonte()).isEqualTo("MUSICBRAINZ");
            assertThat(a.idExterno()).isEqualTo(RADIOHEAD);
            assertThat(a.pais()).isEqualTo("GB");
            assertThat(a.desambiguacao()).isNull();
            assertThat(a.inicio()).isEqualTo("1991");
        });
        // A segunda busca igual veio do cache: só duas requisições reais.
        assertThat(requisicoes).hasSize(2);
        assertThat(requisicoes.getFirst().headers().firstValue("User-Agent"))
                .contains("Splitfy/1.0 ( contato@exemplo.com )");
        assertThat(requisicoes.getFirst().uri().toString()).contains("/artist?", "fmt=json", "query=Radiohead");
        // Caracteres especiais do Lucene são escapados ("/" vira "\/").
        assertThat(requisicoes.get(1).uri().getQuery()).contains("AC\\/DC");
        // A segunda requisição real precisou esperar o intervalo mínimo.
        assertThat(esperas).hasSize(1);
        assertThat(esperas.getFirst()).isPositive().isLessThanOrEqualTo(1000);
    }

    @Test
    void listarAlbunsIgnoraAoVivoEColetaneasEOrdenaPorAno() throws Exception {
        MusicBrainzClient client = cliente(r -> resposta(200, """
                {"release-groups":[
                  {"id":"%s","title":"OK Computer","first-release-date":"1997-05-21","secondary-types":[],
                   "artist-credit":[{"name":"Radiohead","joinphrase":""}]},
                  {"id":"11111111-1111-1111-1111-111111111111","title":"I Might Be Wrong","first-release-date":"2001","secondary-types":["Live"]},
                  {"id":"22222222-2222-2222-2222-222222222222","title":"Pablo Honey","first-release-date":"1993-02-22","secondary-types":[]},
                  {"id":"33333333-3333-3333-3333-333333333333","title":"Sem data","first-release-date":"","secondary-types":[]}
                ]}
                """.formatted(OK_COMPUTER)));

        var albuns = client.listarAlbuns(RADIOHEAD);

        assertThat(albuns).extracting(CatalogoExternoClient.AlbumExterno::titulo)
                .containsExactly("Pablo Honey", "OK Computer", "Sem data");
        assertThat(albuns.get(1).ano()).isEqualTo(1997);
        assertThat(albuns.get(1).artistaNome()).isEqualTo("Radiohead");
        assertThat(albuns.get(1).capaUrl()).isEqualTo("https://coverartarchive.org/release-group/" + OK_COMPUTER + "/front");
        assertThat(requisicoes.getFirst().uri().toString()).contains("type=album", "artist=" + RADIOHEAD);
    }

    @Test
    void listarAlbunsPercorrePaginasAteOTotal() throws Exception {
        StringBuilder aoVivo = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            aoVivo.append(i == 0 ? "" : ",").append("{\"id\":\"x").append(i)
                    .append("\",\"title\":\"Live ").append(i).append("\",\"secondary-types\":[\"Live\"]}");
        }
        MusicBrainzClient client = cliente(r -> r.uri().getQuery().contains("offset=0")
                ? resposta(200, "{\"release-group-count\":101,\"release-groups\":[" + aoVivo + "]}")
                : resposta(200, """
                        {"release-group-count":101,"release-groups":[{"id":"%s","title":"OK Computer",
                         "first-release-date":"1997","secondary-types":[]}]}""".formatted(OK_COMPUTER)));

        var albuns = client.listarAlbuns(RADIOHEAD);

        assertThat(albuns).extracting(CatalogoExternoClient.AlbumExterno::titulo).containsExactly("OK Computer");
        assertThat(requisicoes).hasSize(2);
        assertThat(requisicoes.get(1).uri().getQuery()).contains("offset=100");
    }

    @Test
    void obterAlbumEscolheEdicaoOficialMaisAntigaELeFaixas() throws Exception {
        MusicBrainzClient client = cliente(r -> {
            String uri = r.uri().toString();
            if (uri.contains("/release?")) {
                return resposta(200, """
                        {"releases":[
                          {"id":"aaaaaaaa-0000-0000-0000-000000000003","status":"Official","date":"2009-03-24"},
                          {"id":"aaaaaaaa-0000-0000-0000-000000000001","status":"Bootleg","date":"1990"},
                          {"id":"aaaaaaaa-0000-0000-0000-000000000002","status":"Official","date":"1997-05-21"},
                          {"id":"aaaaaaaa-0000-0000-0000-000000000004","status":"Official","date":""}
                        ]}""");
            }
            assertThat(uri).contains("/release/aaaaaaaa-0000-0000-0000-000000000002", "inc=recordings");
            return resposta(200, """
                    {"id":"aaaaaaaa-0000-0000-0000-000000000002","title":"OK Computer",
                     "release-group":{"id":"%s","title":"OK Computer","first-release-date":"1997-05-21"},
                     "artist-credit":[{"name":"Radiohead","artist":{"id":"%s","name":"Radiohead","country":"GB"}}],
                     "media":[{"position":1,"tracks":[
                        {"position":1,"title":"Airbag","length":284000,"recording":{"id":"r1","title":"Airbag"}},
                        {"position":2,"title":"Paranoid Android","length":null,"recording":{"id":"r2","length":383000}}
                     ]},{"position":2,"tracks":[{"position":1,"title":"Bônus","recording":{"id":"r3"}}]}]}
                    """.formatted(OK_COMPUTER, RADIOHEAD));
        });

        var album = client.obterAlbumComFaixas(OK_COMPUTER);

        assertThat(album.idEdicao()).isEqualTo("aaaaaaaa-0000-0000-0000-000000000002");
        assertThat(album.album().titulo()).isEqualTo("OK Computer");
        assertThat(album.album().ano()).isEqualTo(1997);
        assertThat(album.artista().idExterno()).isEqualTo(RADIOHEAD);
        assertThat(album.faixas()).hasSize(3);
        assertThat(album.faixas().get(0)).isEqualTo(new CatalogoExternoClient.FaixaExterna(1, 1, "Airbag", 284000, "r1"));
        assertThat(album.faixas().get(1).duracaoMs()).isEqualTo(383000);
        assertThat(album.faixas().get(2).disco()).isEqualTo(2);
        assertThat(album.faixas().get(2).duracaoMs()).isNull();
    }

    @Test
    void idInvalidoNemChegaAoServidor() throws Exception {
        MusicBrainzClient client = cliente(r -> resposta(200, "{}"));

        assertThatThrownBy(() -> client.listarAlbuns("../../admin"))
                .isInstanceOf(CatalogoExternoException.class)
                .satisfies(e -> assertThat(((CatalogoExternoException) e).getCodigo()).isEqualTo("PARAMETRO_INVALIDO"));
        assertThatThrownBy(() -> client.buscarArtistas("x")).isInstanceOf(CatalogoExternoException.class);
        assertThat(requisicoes).isEmpty();
    }

    @Test
    void naoEncontradoViraCodigo404() throws Exception {
        MusicBrainzClient client = cliente(r -> resposta(404, "{\"error\":\"Not Found\"}"));

        assertThatThrownBy(() -> client.listarAlbuns(RADIOHEAD))
                .isInstanceOf(CatalogoExternoException.class)
                .satisfies(e -> assertThat(((CatalogoExternoException) e).getStatus().value()).isEqualTo(404));
    }

    @Test
    void limiteExcedidoTentaDeNovoUmaVezEDepoisFicaIndisponivel() throws Exception {
        MusicBrainzClient client = cliente(r -> resposta(503, "slow down"));

        assertThatThrownBy(() -> client.buscarArtistas("Radiohead"))
                .isInstanceOf(CatalogoExternoException.class)
                .satisfies(e -> assertThat(((CatalogoExternoException) e).getCodigo()).isEqualTo("CATALOGO_EXTERNO_INDISPONIVEL"));
        assertThat(requisicoes).hasSize(2);
    }

    @Test
    void falhaDeRedeViraIndisponivel() throws Exception {
        MusicBrainzClient client = cliente(r -> {
            throw new RuntimeException(new IOException("sem rede"));
        });

        assertThatThrownBy(() -> client.buscarArtistas("Radiohead"))
                .isInstanceOf(CatalogoExternoException.class)
                .satisfies(e -> assertThat(((CatalogoExternoException) e).getStatus().value()).isEqualTo(503));
    }
}
