package com.example.Splitfy.ia;

import tools.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

@Service
public class IaService {
    private final IaProperties properties;
    private final IaQuotaService quota;
    private final IaClient client;
    private final ConcurrentHashMap<String, EntradaCache> cache = new ConcurrentHashMap<>();
    private static final Duration VALIDADE_CACHE = Duration.ofMinutes(10);

    public IaService(IaProperties properties, IaQuotaService quota, IaClient client) {
        this.properties = properties;
        this.quota = quota;
        this.client = client;
    }

    public JsonNode gerarJson(Long usuarioId, boolean admin, String recurso,
                              String instrucao, JsonNode dados, JsonNode esquema) {
        if (!properties.isEnabled()) throw IaException.desabilitada();
        if (!properties.disponivel()) throw IaException.indisponivel();
        if (recurso == null || !recurso.matches("[a-z0-9-]{1,80}")
                || instrucao == null || instrucao.isBlank() || dados == null || esquema == null
                || !esquema.isObject()) {
            throw new IllegalArgumentException("Parâmetros de IA inválidos.");
        }
        String chave = chaveCache(usuarioId, recurso, instrucao, dados, esquema, properties.getModelo());
        EntradaCache existente = cache.get(chave);
        if (existente != null && Instant.now().isBefore(existente.expiraEm())) {
            return existente.resposta().deepCopy();
        }
        long usoId = quota.reservar(usuarioId, admin, recurso);
        try {
            IaClient.Resultado resultado = client.gerarJson(instrucao, dados, esquema, properties.getModelo());
            quota.concluir(usoId, resultado);
            if (cache.size() >= 1000) cache.clear();
            cache.put(chave, new EntradaCache(resultado.json().deepCopy(), Instant.now().plus(VALIDADE_CACHE)));
            return resultado.json().deepCopy();
        } catch (RuntimeException erro) {
            throw IaException.indisponivel();
        }
    }

    private String chaveCache(Long usuarioId, String recurso, String instrucao,
                              JsonNode dados, JsonNode esquema, String modelo) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String parte : new String[]{String.valueOf(usuarioId), recurso, instrucao,
                    dados.toString(), esquema.toString(), modelo}) {
                digest.update(parte.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException erro) {
            throw new IllegalStateException("SHA-256 indisponível.", erro);
        }
    }

    private record EntradaCache(JsonNode resposta, Instant expiraEm) {
    }
}
