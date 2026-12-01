package com.example.Splitfy.catalog.ia;

import tools.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Optional;

/** Contrato restrito ao catalogo, substituivel por um adaptador para IaClient da equipe. */
public interface CatalogoIaClient {
    Optional<JsonNode> gerarJson(String recurso, String instrucao, Map<String, Object> dados, Map<String, Object> esquema);
}
