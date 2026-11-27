package com.example.Splitfy.ia;

import tools.jackson.databind.JsonNode;

public interface IaClient {
    Resultado gerarJson(String instrucao, JsonNode dados, JsonNode esquema, String modelo);

    record Resultado(JsonNode json, int tokensEntrada, int tokensSaida) {
    }
}
