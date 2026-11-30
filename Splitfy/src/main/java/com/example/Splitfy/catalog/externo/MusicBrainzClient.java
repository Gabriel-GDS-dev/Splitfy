package com.example.Splitfy.catalog.externo;

import com.example.Splitfy.catalog.exception.CatalogoExternoException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cliente do MusicBrainz (https://musicbrainz.org/doc/MusicBrainz_API): aberto e sem chave.
 * Regras da API respeitadas aqui: User-Agent identificando o app, no máximo ~1 requisição por segundo
 * (as chamadas são serializadas) e cache em memória para não repetir consultas.
 */
@Component
public class MusicBrainzClient implements CatalogoExternoClient {

    public static final String FONTE = "MUSICBRAINZ";
    private static final Pattern MBID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern LUCENE_ESPECIAIS = Pattern.compile("([+\\-!(){}\\[\\]^\"~*?:\\\\/&|])");
    private static final String CAPA = "https://coverartarchive.org/release-group/%s/front";
    private static final int CACHE_MAXIMO = 200;
    static final int MAXIMO_PAGINAS = 5;
    private static final long CACHE_VALIDADE_MS = Duration.ofHours(1).toMillis();

    /** Permite trocar o "dormir" nos testes, para não esperar o intervalo de verdade. */
    interface Espera {
        void dormir(long millis) throws InterruptedException;
    }

    private record EntradaCache(long expiraEm, JsonNode corpo) {
    }

    private final String baseUrl;
    private final String userAgent;
    private final long intervaloMinimoMs;
    private final HttpClient http;
    private final Espera espera;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Map<String, EntradaCache> cache = new LinkedHashMap<>(16, 0.75f, true);
    private long ultimaChamada;

    @Autowired
    public MusicBrainzClient(@Value("${splitfy.musicbrainz.base-url:https://musicbrainz.org/ws/2}") String baseUrl,
                             @Value("${splitfy.musicbrainz.contato:https://github.com/Gabriel-GDS-dev/Splitfy}") String contato,
                             @Value("${splitfy.musicbrainz.intervalo-minimo-ms:1100}") long intervaloMinimoMs) {
        this(baseUrl, contato, intervaloMinimoMs,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NORMAL).build(),
                Thread::sleep);
    }

    MusicBrainzClient(String baseUrl, String contato, long intervaloMinimoMs, HttpClient http, Espera espera) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.userAgent = "Splitfy/1.0 ( " + contato + " )";
        this.intervaloMinimoMs = intervaloMinimoMs;
        this.http = http;
        this.espera = espera;
    }

    @Override
    public String fonte() {
        return FONTE;
    }

    @Override
    public List<ArtistaExterno> buscarArtistas(String consulta) {
        String termo = consulta == null ? "" : consulta.strip();
        if (termo.length() < 2 || termo.length() > 100) {
            throw CatalogoExternoException.parametroInvalido("Informe de 2 a 100 caracteres para buscar o artista.");
        }
        String lucene = LUCENE_ESPECIAIS.matcher(termo).replaceAll("\\\\$1");
        JsonNode corpo = get("/artist?limit=10&query=" + enc(lucene), "Artista", termo);
        List<ArtistaExterno> artistas = new ArrayList<>();
        for (JsonNode a : corpo.path("artists")) {
            artistas.add(artista(a));
        }
        return artistas;
    }

    @Override
    public List<AlbumExterno> listarAlbuns(String idArtista) {
        validarMbid(idArtista);
        // Artistas grandes têm centenas de "álbuns" (bootlegs ao vivo etc.; o Radiohead tem ~390), e os de estúdio
        // podem estar em qualquer página. Percorre até MAXIMO_PAGINAS páginas de 100 (cada uma custa ~1 s).
        List<AlbumExterno> albuns = new ArrayList<>();
        for (int pagina = 0; pagina < MAXIMO_PAGINAS; pagina++) {
            int offset = pagina * 100;
            JsonNode corpo = get("/release-group?type=album&limit=100&offset=" + offset
                    + "&inc=artist-credits&artist=" + idArtista, "Artista", idArtista);
            JsonNode grupos = corpo.path("release-groups");
            for (JsonNode rg : grupos) {
                // Só álbuns de estúdio: ao vivo, coletâneas, remixes etc. vêm marcados em secondary-types.
                if (!rg.path("secondary-types").isEmpty()) {
                    continue;
                }
                albuns.add(album(rg, idArtista, nomeDoCredito(rg)));
            }
            int total = corpo.path("release-group-count").asInt(0);
            if (grupos.size() < 100 || offset + grupos.size() >= total) {
                break;
            }
        }
        albuns.sort(Comparator.comparing(AlbumExterno::ano, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AlbumExterno::titulo, String.CASE_INSENSITIVE_ORDER));
        return albuns;
    }

    @Override
    public AlbumComFaixas obterAlbumComFaixas(String idAlbum) {
        validarMbid(idAlbum);
        JsonNode edicoes = get("/release?limit=100&release-group=" + idAlbum, "Álbum", idAlbum).path("releases");
        if (edicoes.isEmpty()) {
            throw CatalogoExternoException.naoEncontrado("Álbum", idAlbum);
        }
        String idEdicao = escolherEdicao(edicoes);
        JsonNode edicao = get("/release/" + idEdicao + "?inc=recordings+artist-credits+release-groups", "Álbum", idAlbum);

        JsonNode credito = edicao.path("artist-credit").path(0).path("artist");
        ArtistaExterno artista = credito.isMissingNode() ? null : artista(credito);
        JsonNode rg = edicao.path("release-group");
        AlbumExterno album = album(rg.isMissingNode() ? edicao : rg,
                artista == null ? null : artista.idExterno(), artista == null ? null : artista.nome());
        if (!idAlbum.equals(album.idExterno())) {
            album = new AlbumExterno(FONTE, idAlbum, album.titulo(), album.ano(), String.format(CAPA, idAlbum),
                    album.artistaIdExterno(), album.artistaNome());
        }

        List<FaixaExterna> faixas = new ArrayList<>();
        int disco = 0;
        for (JsonNode midia : edicao.path("media")) {
            disco = midia.path("position").asInt(disco + 1);
            int posicao = 0;
            for (JsonNode faixa : midia.path("tracks")) {
                posicao = faixa.path("position").asInt(posicao + 1);
                JsonNode gravacao = faixa.path("recording");
                String titulo = texto(faixa, "title");
                if (titulo == null) {
                    titulo = texto(gravacao, "title");
                }
                JsonNode duracao = faixa.path("length").isNumber() ? faixa.path("length") : gravacao.path("length");
                faixas.add(new FaixaExterna(disco, posicao, titulo,
                        duracao.isNumber() ? duracao.asInt() : null, texto(gravacao, "id")));
            }
        }
        return new AlbumComFaixas(album, artista, idEdicao, List.copyOf(faixas));
    }

    /** Prefere a edição oficial mais antiga; datas ausentes vão para o fim. */
    static String escolherEdicao(JsonNode edicoes) {
        JsonNode melhor = null;
        for (JsonNode e : edicoes) {
            if (melhor == null || comparar(e, melhor) < 0) {
                melhor = e;
            }
        }
        return melhor.path("id").asText();
    }

    private static int comparar(JsonNode a, JsonNode b) {
        boolean oficialA = "Official".equalsIgnoreCase(a.path("status").asText(""));
        boolean oficialB = "Official".equalsIgnoreCase(b.path("status").asText(""));
        if (oficialA != oficialB) {
            return oficialA ? -1 : 1;
        }
        String dataA = a.path("date").asText("");
        String dataB = b.path("date").asText("");
        if (dataA.isEmpty() != dataB.isEmpty()) {
            return dataA.isEmpty() ? 1 : -1;
        }
        return dataA.compareTo(dataB);
    }

    private ArtistaExterno artista(JsonNode a) {
        return new ArtistaExterno(FONTE, texto(a, "id"), texto(a, "name"), texto(a, "country"),
                texto(a, "disambiguation"), texto(a.path("life-span"), "begin"));
    }

    private AlbumExterno album(JsonNode rg, String artistaId, String artistaNome) {
        String id = texto(rg, "id");
        return new AlbumExterno(FONTE, id, texto(rg, "title"), ano(texto(rg, "first-release-date")),
                id == null ? null : String.format(CAPA, id), artistaId, artistaNome);
    }

    private static String nomeDoCredito(JsonNode rg) {
        StringBuilder nome = new StringBuilder();
        for (JsonNode credito : rg.path("artist-credit")) {
            nome.append(credito.path("name").asText("")).append(credito.path("joinphrase").asText(""));
        }
        return nome.isEmpty() ? null : nome.toString().strip();
    }

    static Integer ano(String data) {
        if (data == null || data.length() < 4) {
            return null;
        }
        try {
            return Integer.parseInt(data.substring(0, 4));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String texto(JsonNode no, String campo) {
        JsonNode valor = no.path(campo);
        if (valor.isMissingNode() || valor.isNull()) {
            return null;
        }
        String texto = valor.asText().strip();
        return texto.isEmpty() ? null : texto;
    }

    private static void validarMbid(String id) {
        if (id == null || !MBID.matcher(id).matches()) {
            throw CatalogoExternoException.parametroInvalido(
                    "Id externo inválido: use o identificador do MusicBrainz (UUID em minúsculas).");
        }
    }

    private static String enc(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    private JsonNode get(String caminhoEConsulta, String recurso, String id) {
        String url = baseUrl + caminhoEConsulta + "&fmt=json";
        synchronized (cache) {
            EntradaCache entrada = cache.get(url);
            if (entrada != null && entrada.expiraEm() > System.currentTimeMillis()) {
                return entrada.corpo();
            }
        }
        JsonNode corpo = enviarRespeitandoLimite(url, recurso, id);
        synchronized (cache) {
            if (cache.size() >= CACHE_MAXIMO) {
                cache.remove(cache.keySet().iterator().next());
            }
            cache.put(url, new EntradaCache(System.currentTimeMillis() + CACHE_VALIDADE_MS, corpo));
        }
        return corpo;
    }

    // synchronized: garante uma chamada por vez e o intervalo mínimo entre elas, mesmo com várias requisições do front.
    private synchronized JsonNode enviarRespeitandoLimite(String url, String recurso, String id) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .GET().build();
        try {
            for (int tentativa = 0; ; tentativa++) {
                long aguardar = ultimaChamada + intervaloMinimoMs - System.currentTimeMillis();
                if (aguardar > 0) {
                    espera.dormir(aguardar);
                }
                HttpResponse<String> resposta = http.send(request, HttpResponse.BodyHandlers.ofString());
                ultimaChamada = System.currentTimeMillis();
                int status = resposta.statusCode();
                if (status >= 200 && status < 300) {
                    return json.readTree(resposta.body());
                }
                if (status == 404 || status == 400) {
                    throw CatalogoExternoException.naoEncontrado(recurso, id);
                }
                // 503 é a resposta do MusicBrainz quando o limite de requisições é excedido: tenta mais uma vez.
                if ((status == 503 || status == 429) && tentativa == 0) {
                    espera.dormir(intervaloMinimoMs);
                    continue;
                }
                throw CatalogoExternoException.indisponivel();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw CatalogoExternoException.indisponivel();
        } catch (IOException | RuntimeException e) {
            if (e instanceof CatalogoExternoException ce) {
                throw ce;
            }
            throw CatalogoExternoException.indisponivel();
        }
    }
}
