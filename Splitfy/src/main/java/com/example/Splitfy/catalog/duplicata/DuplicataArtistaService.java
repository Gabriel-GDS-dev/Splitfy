package com.example.Splitfy.catalog.duplicata;

import com.example.Splitfy.catalog.duplicata.DuplicatasResponse.ArtistaResumo;
import com.example.Splitfy.catalog.duplicata.DuplicatasResponse.ParDuplicado;
import com.example.Splitfy.catalog.duplicata.DuplicatasResponse.SugestaoIa;
import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.exception.DadosInvalidosException;
import com.example.Splitfy.catalog.externo.TextoNormalizado;
import com.example.Splitfy.catalog.repository.AlbumRepository;
import com.example.Splitfy.catalog.repository.ArtistaRepository;
import com.example.Splitfy.ia.IaException;
import com.example.Splitfy.ia.IaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Detecta artistas possivelmente duplicados comparando os nomes normalizados (Levenshtein).
 * Pares na faixa duvidosa (0,75 a 0,90) podem ser enviados à IA, que só sugere; quem mescla é o ADMIN.
 * Se a IA estiver desligada ou falhar, a lista sai do mesmo jeito, com avisoIa preenchido.
 */
@Service
public class DuplicataArtistaService {

    static final double PROVAVEL = 0.90;
    static final double REVISAR = 0.75;
    static final int MAXIMO_PARES = 100;
    static final int MAXIMO_PARES_IA = 20;
    static final String RECURSO_IA = "duplicatas-artista";

    private static final String INSTRUCAO_IA = """
            Você ajuda um administrador a limpar o catálogo de um app de música.
            Para cada par, diga se os dois registros são o MESMO artista (diferenças de acento, grafia,
            abreviação, artigo "The", "&" x "e") ou artistas diferentes (homônimos, países diferentes, nomes parecidos
            de bandas distintas). Use apenas os dados recebidos. Devolva uma avaliação para cada "par" recebido,
            com confianca entre 0 e 1 e um motivo curto em português.""";

    private final ArtistaRepository artistaRepository;
    private final AlbumRepository albumRepository;
    private final IaService iaService;
    private final JsonMapper json = JsonMapper.builder().build();

    public DuplicataArtistaService(ArtistaRepository artistaRepository, AlbumRepository albumRepository,
                                   IaService iaService) {
        this.artistaRepository = artistaRepository;
        this.albumRepository = albumRepository;
        this.iaService = iaService;
    }

    @Transactional(readOnly = true)
    public DuplicatasResponse listar(double limiar, boolean usarIa, Long usuarioId) {
        if (Double.isNaN(limiar) || limiar < 0.5 || limiar > 1.0) {
            throw new DadosInvalidosException("limiar deve estar entre 0.5 e 1.0");
        }
        Map<Long, Long> albunsPorArtista = new HashMap<>();
        for (Object[] linha : albumRepository.contarPorArtista()) {
            albunsPorArtista.put((Long) linha[0], (Long) linha[1]);
        }
        List<Artista> artistas = artistaRepository.findAll(org.springframework.data.domain.Sort.by("id"));
        List<String> nomes = artistas.stream().map(a -> TextoNormalizado.normalizar(a.getNome())).toList();

        List<ParDuplicado> pares = new ArrayList<>();
        for (int i = 0; i < artistas.size(); i++) {
            for (int j = i + 1; j < artistas.size(); j++) {
                Artista a = artistas.get(i);
                Artista b = artistas.get(j);
                if (homonimosDistintos(a, b)) {
                    continue;
                }
                String na = nomes.get(i);
                String nb = nomes.get(j);
                int maior = Math.max(na.length(), nb.length());
                // Atalho: se só a diferença de tamanho já derruba a similaridade abaixo do limiar, nem calcula.
                if (maior > 0 && 1.0 - (double) Math.abs(na.length() - nb.length()) / maior < limiar) {
                    continue;
                }
                double similaridade = TextoNormalizado.similaridade(na, nb);
                if (similaridade >= limiar) {
                    ArtistaResumo ra = resumo(a, albunsPorArtista);
                    ArtistaResumo rb = resumo(b, albunsPorArtista);
                    pares.add(new ParDuplicado(ra, rb, arredondar(similaridade), classificar(similaridade),
                            destinoSugerido(ra, rb), null));
                }
            }
        }
        pares.sort(Comparator.comparingDouble(ParDuplicado::similaridade).reversed()
                .thenComparing(p -> p.artistaA().id()).thenComparing(p -> p.artistaB().id()));
        if (pares.size() > MAXIMO_PARES) {
            pares = new ArrayList<>(pares.subList(0, MAXIMO_PARES));
        }

        boolean iaConsultada = false;
        String avisoIa = null;
        if (usarIa) {
            try {
                iaConsultada = consultarIa(pares, usuarioId);
            } catch (IaException e) {
                avisoIa = e.getCodigo();
            } catch (RuntimeException e) {
                avisoIa = "IA_INDISPONIVEL";
            }
        }
        return new DuplicatasResponse(limiar, pares.size(), iaConsultada, avisoIa, List.copyOf(pares));
    }

    /** Envia só os pares duvidosos; devolve true se alguma sugestão foi aplicada à lista. */
    private boolean consultarIa(List<ParDuplicado> pares, Long usuarioId) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < pares.size() && indices.size() < MAXIMO_PARES_IA; i++) {
            if ("REVISAR".equals(pares.get(i).classificacao())) {
                indices.add(i);
            }
        }
        if (indices.isEmpty()) {
            return false;
        }
        ObjectNode dados = json.createObjectNode();
        ArrayNode lista = dados.putArray("pares");
        for (int i = 0; i < indices.size(); i++) {
            ParDuplicado p = pares.get(indices.get(i));
            ObjectNode item = lista.addObject();
            item.put("par", i);
            item.put("nomeA", p.artistaA().nome());
            item.put("paisA", Objects.toString(p.artistaA().pais(), ""));
            item.put("albunsA", p.artistaA().totalAlbuns());
            item.put("nomeB", p.artistaB().nome());
            item.put("paisB", Objects.toString(p.artistaB().pais(), ""));
            item.put("albunsB", p.artistaB().totalAlbuns());
        }
        JsonNode resposta = iaService.gerarJson(usuarioId, true, RECURSO_IA, INSTRUCAO_IA, dados, esquema());

        boolean aplicou = false;
        for (JsonNode avaliacao : resposta.path("avaliacoes")) {
            // Só aceita índices que foram enviados: a IA nunca escolhe um par por conta própria.
            if (!avaliacao.path("par").isIntegralNumber()) {
                continue;
            }
            int par = avaliacao.path("par").asInt();
            if (par < 0 || par >= indices.size()) {
                continue;
            }
            int posicao = indices.get(par);
            ParDuplicado original = pares.get(posicao);
            if (original.sugestaoIa() != null) {
                continue;
            }
            double confianca = Math.max(0, Math.min(1, avaliacao.path("confianca").asDouble(0)));
            String motivo = TextoNormalizado.limitar(avaliacao.path("motivo").asText(""), 200);
            SugestaoIa sugestao = new SugestaoIa(avaliacao.path("mesmoArtista").asBoolean(false),
                    arredondar(confianca), motivo);
            pares.set(posicao, new ParDuplicado(original.artistaA(), original.artistaB(), original.similaridade(),
                    original.classificacao(), original.destinoSugeridoId(), sugestao));
            aplicou = true;
        }
        return aplicou;
    }

    private JsonNode esquema() {
        return json.readTree("""
                {"type":"object","additionalProperties":false,"required":["avaliacoes"],
                 "properties":{"avaliacoes":{"type":"array","items":{"type":"object","additionalProperties":false,
                   "required":["par","mesmoArtista","confianca","motivo"],
                   "properties":{"par":{"type":"integer"},"mesmoArtista":{"type":"boolean"},
                                 "confianca":{"type":"number"},"motivo":{"type":"string"}}}}}}
                """);
    }

    // Dois registros com ids diferentes na MESMA fonte externa são, por definição, artistas distintos (homônimos).
    private static boolean homonimosDistintos(Artista a, Artista b) {
        return a.getIdExterno() != null && b.getIdExterno() != null
                && Objects.equals(a.getFonteExterna(), b.getFonteExterna())
                && !a.getIdExterno().equals(b.getIdExterno());
    }

    private static ArtistaResumo resumo(Artista a, Map<Long, Long> albuns) {
        return new ArtistaResumo(a.getId(), a.getNome(), a.getPais(), a.getFonteExterna(), a.getIdExterno(),
                albuns.getOrDefault(a.getId(), 0L));
    }

    static Long destinoSugerido(ArtistaResumo a, ArtistaResumo b) {
        if ((a.idExterno() != null) != (b.idExterno() != null)) {
            return a.idExterno() != null ? a.id() : b.id();
        }
        if (a.totalAlbuns() != b.totalAlbuns()) {
            return a.totalAlbuns() > b.totalAlbuns() ? a.id() : b.id();
        }
        return Math.min(a.id(), b.id());
    }

    static String classificar(double similaridade) {
        if (similaridade >= PROVAVEL) {
            return "PROVAVEL";
        }
        return similaridade >= REVISAR ? "REVISAR" : "POUCO_PROVAVEL";
    }

    private static double arredondar(double valor) {
        return Math.round(valor * 1000) / 1000.0;
    }
}
