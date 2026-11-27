package com.example.Splitfy.ia;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.http.HttpMethod.POST;

class OpenAiIaClientTest {
    @Test
    void enviaEsquemaEstritoEExtraiJsonETokensSemAcessoExterno() {
        ObjectMapper mapper = new ObjectMapper();
        IaProperties properties = new IaProperties();
        properties.setApiKey("chave-de-teste");
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.openai.com/v1");
        MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
        RestClient clienteHttp = builder.build();
        servidor.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(POST))
                .andExpect(header("Authorization", "Bearer chave-de-teste"))
                .andExpect(request -> {
                    String corpo = ((MockClientHttpRequest) request).getBodyAsString();
                    var json = mapper.readTree(corpo);
                    assertThat(json.path("store").asBoolean()).isFalse();
                    assertThat(json.path("text").path("format").path("strict").asBoolean()).isTrue();
                    assertThat(json.path("input").get(1).path("content").asText()).contains("texto_externo");
                    assertThat(corpo).doesNotContain("chave-de-teste");
                })
                .andRespond(withSuccess("""
                        {"status":"completed","output":[{"content":[{"type":"output_text","text":"{\\"motivo\\":\\"teste\\"}"}]}],
                         "usage":{"input_tokens":12,"output_tokens":4}}
                        """, MediaType.APPLICATION_JSON));
        var resultado = new OpenAiIaClient(properties, clienteHttp).gerarJson(
                "Retorne o motivo.", mapper.readTree("{\"titulo\":\"Faixa\"}"),
                mapper.readTree("{\"type\":\"object\"}"), "gpt-4o-mini");
        assertThat(resultado.json().path("motivo").asText()).isEqualTo("teste");
        assertThat(resultado.tokensEntrada()).isEqualTo(12);
        assertThat(resultado.tokensSaida()).isEqualTo(4);
        servidor.verify();
    }

    @Test
    void erroTemporarioFazUmaNovaTentativa() {
        IaProperties properties = new IaProperties();
        properties.setApiKey("chave-de-teste");
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.openai.com/v1");
        MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
        servidor.expect(requestTo("https://api.openai.com/v1/responses")).andRespond(withServerError());
        servidor.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess("""
                        {"status":"completed","output":[{"content":[{"type":"output_text","text":"{}"}]}],
                         "usage":{"input_tokens":3,"output_tokens":2}}
                        """, MediaType.APPLICATION_JSON));
        var resultado = new OpenAiIaClient(properties, builder.build()).gerarJson("Retorne JSON.",
                new ObjectMapper().readTree("{}"), new ObjectMapper().readTree("{\"type\":\"object\"}"), "gpt-4o-mini");
        assertThat(resultado.tokensEntrada()).isEqualTo(3);
        servidor.verify();
    }

    @Test
    void respostaInvalidaViraErroControlado() {
        IaProperties properties = new IaProperties();
        properties.setApiKey("chave-de-teste");
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.openai.com/v1");
        MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
        servidor.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess("""
                        {"status":"completed","output":[{"content":[{"type":"output_text","text":"texto livre"}]}]}
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> new OpenAiIaClient(properties, builder.build()).gerarJson("Retorne JSON.",
                new ObjectMapper().readTree("{}"), new ObjectMapper().readTree("{\"type\":\"object\"}"), "gpt-4o-mini"))
                .isInstanceOf(IaException.class)
                .extracting(erro -> ((IaException) erro).getCodigo()).isEqualTo("IA_INDISPONIVEL");
        servidor.verify();
    }
}
