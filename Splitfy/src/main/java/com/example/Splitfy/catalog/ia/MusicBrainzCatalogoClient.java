package com.example.Splitfy.catalog.ia;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Component
public class MusicBrainzCatalogoClient implements CatalogoExternoClient {
    private record Cache(long ate, JsonNode valor) {}
    private final Map<String, Cache> cache = new LinkedHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String base, userAgent;
    private long proximaChamada;
    public MusicBrainzCatalogoClient(
            @Value("${splitfy.musicbrainz.base-url:https://musicbrainz.org/ws/2/}") String base,
            @Value("${splitfy.musicbrainz.user-agent:Splitfy/1.0 (https://github.com/Gabriel-GDS-dev/Splitfy)}") String userAgent) {
        this.base = base.replaceAll("/+$", "") + "/"; this.userAgent = userAgent;
    }
    @Override public List<String> listarAlbuns(String artistaId) {
        String id = TextoCatalogo.mbid(artistaId);
        List<String> ids = new ArrayList<>();
        for (int offset = 0; ; offset += 100) {
            JsonNode page = get("release-group?artist=" + id + "&type=album&limit=100&offset=" + offset);
            for (JsonNode a : page.path("release-groups")) ids.add(a.path("id").asText());
            if (ids.size() >= page.path("release-group-count").asInt() || page.path("release-groups").isEmpty()) break;
            if (ids.size() >= 1000) throw new CatalogoIaException(400, "CATALOGO_MUITO_GRANDE", "Importe a discografia em partes de ate 1000 albuns.");
        }
        return List.copyOf(ids);
    }
    @Override public AlbumExterno obterAlbumComFaixas(String albumId) {
        String id = TextoCatalogo.mbid(albumId);
        JsonNode grupo = get("release-group/" + id + "?inc=artists+tags");
        List<JsonNode> edicoes = new ArrayList<>();
        for (int offset = 0; ; offset += 100) {
            JsonNode page = get("release?release-group=" + id + "&limit=100&offset=" + offset);
            page.path("releases").forEach(edicoes::add);
            if (edicoes.size() >= page.path("release-count").asInt() || page.path("releases").isEmpty()) break;
            if (offset >= 900) break;
        }
        JsonNode edicao = edicoes.stream().filter(e -> e.path("status").asText().equals("Official"))
                .min(Comparator.comparing((JsonNode e) -> e.path("date").asText("").isBlank() ? "9999" : e.path("date").asText())
                        .thenComparing(e -> e.path("id").asText())).orElseThrow(() ->
                        new CatalogoIaException(404, "ALBUM_NAO_ENCONTRADO", "Album sem edicao oficial disponivel."));
        JsonNode detalhe = get("release/" + TextoCatalogo.mbid(edicao.path("id").asText()) + "?inc=recordings+artist-credits+tags");
        List<Faixa> faixas = new ArrayList<>();
        int numero = 0;
        for (JsonNode disco : detalhe.path("media")) {
            for (JsonNode f : disco.path("tracks")) {
                JsonNode rec = f.path("recording");
                int ms = f.path("length").asInt(rec.path("length").asInt(0));
                faixas.add(new Faixa(f.path("id").asText(), f.path("title").asText(rec.path("title").asText()),
                        ++numero, ms > 0 ? ms : null, tags(rec)));
            }
        }
        JsonNode artista = grupo.path("artist-credit").path(0).path("artist");
        String data = grupo.path("first-release-date").asText("");
        Integer ano = data.matches("\\d{4}.*") ? Integer.valueOf(data.substring(0, 4)) : null;
        return new AlbumExterno(id, grupo.path("title").asText(), ano, artista.path("id").asText(),
                artista.path("name").asText(), "https://coverartarchive.org/release-group/" + id + "/front", tags(grupo), List.copyOf(faixas));
    }
    private static List<String> tags(JsonNode node) {
        List<String> valores = new ArrayList<>();
        for (JsonNode tag : node.path("tags")) if (!tag.path("name").asText().isBlank()) valores.add(tag.path("name").asText());
        return List.copyOf(valores);
    }
    private synchronized JsonNode get(String caminho) {
        Cache salvo = cache.get(caminho);
        if (salvo != null && salvo.ate > System.currentTimeMillis()) return salvo.valor;
        try {
            long espera = proximaChamada - System.currentTimeMillis();
            if (espera > 0) Thread.sleep(espera);
            proximaChamada = System.currentTimeMillis() + 1100;
            var req = HttpRequest.newBuilder(URI.create(base + caminho + (caminho.contains("?") ? "&" : "?") + "fmt=json"))
                    .header("User-Agent", userAgent).header("Accept", "application/json").timeout(Duration.ofSeconds(10)).GET().build();
            var res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 404) throw new CatalogoIaException(404, "CATALOGO_NAO_ENCONTRADO", "Registro nao encontrado no MusicBrainz.");
            if (res.statusCode() != 200 || res.body().length() > 4_000_000) throw new IllegalStateException();
            JsonNode valor = json.readTree(res.body());
            if (cache.size() >= 200) cache.remove(cache.keySet().iterator().next());
            cache.put(caminho, new Cache(System.currentTimeMillis() + 600_000, valor));
            return valor;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CatalogoIaException(503, "CATALOGO_INDISPONIVEL", "Consulta ao catalogo interrompida.");
        } catch (CatalogoIaException e) { throw e; }
        catch (Exception e) { throw new CatalogoIaException(503, "CATALOGO_INDISPONIVEL", "MusicBrainz temporariamente indisponivel."); }
    }
}
