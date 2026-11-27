package com.example.Splitfy.ia;

import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {"splitfy.ia.enabled=true", "splitfy.ia.api-key=chave-falsa",
        "splitfy.ia.limite-user=1"})
class IaQuotaIntegracaoTest {
    @Autowired IaService ia;
    @Autowired IaQuotaService quota;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean IaClient client;

    @Test
    void clienteFalsoGravaUsoECotaBloqueiaNovaChamada() throws Exception {
        long usuario = 92001L;
        ObjectMapper mapper = new ObjectMapper();
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'IA', 'ia-cota@teste.local', 'x', DATE '2000-01-01')", usuario);
        when(client.gerarJson(anyString(), any(), any(), anyString()))
                .thenReturn(new IaClient.Resultado(mapper.readTree("{\"motivo\":\"teste\"}"), 12, 4));
        var esquema = mapper.readTree("{\"type\":\"object\",\"properties\":{\"motivo\":{\"type\":\"string\"}},\"required\":[\"motivo\"],\"additionalProperties\":false}");
        var dados = mapper.readTree("{\"musicaId\":1}");
        assertThat(ia.gerarJson(usuario, false, "teste", "Escreva um motivo.", dados, esquema)
                .path("motivo").asText()).isEqualTo("teste");
        assertThat(ia.gerarJson(usuario, false, "teste", "Escreva um motivo.", dados, esquema)
                .path("motivo").asText()).isEqualTo("teste");
        var outrosDados = mapper.readTree("{\"musicaId\":2}");
        assertThatThrownBy(() -> ia.gerarJson(usuario, false, "teste", "Escreva um motivo.", outrosDados, esquema))
                .isInstanceOf(IaException.class)
                .extracting(erro -> ((IaException) erro).getCodigo()).isEqualTo("LIMITE_IA");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ia_uso WHERE usuario_id = ? AND sucesso = TRUE AND tokens_entrada = 12 AND tokens_saida = 4", Long.class, usuario)).isEqualTo(1);
        verify(client, times(1)).gerarJson(anyString(), any(), any(), anyString());
    }

    @Test
    void falhaDoProvedorFicaRegistradaSemExporErroInterno() {
        long usuario = 92002L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Falha', 'ia-falha@teste.local', 'x', DATE '2000-01-01')", usuario);
        when(client.gerarJson(anyString(), any(), any(), anyString()))
                .thenThrow(new IllegalStateException("detalhe privado do provedor"));
        ObjectMapper mapper = new ObjectMapper();
        assertThatThrownBy(() -> ia.gerarJson(usuario, false, "teste-falha", "Responda em JSON.",
                mapper.readTree("{}"), mapper.readTree("{\"type\":\"object\"}")))
                .isInstanceOf(IaException.class)
                .extracting(erro -> ((IaException) erro).getCodigo()).isEqualTo("IA_INDISPONIVEL");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ia_uso WHERE usuario_id = ? AND sucesso = FALSE", Long.class, usuario)).isEqualTo(1);
    }

    @Test
    void reservasSimultaneasRespeitamUmaUnicaVaga() throws Exception {
        long usuario = 92003L;
        jdbc.update("INSERT INTO usuario (id, nome, email, senha_hash, data_nascimento) VALUES (?, 'Concorrente', 'ia-concorrente@teste.local', 'x', DATE '2000-01-01')", usuario);
        CountDownLatch inicio = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var tarefa = (java.util.concurrent.Callable<String>) () -> {
                inicio.await();
                try {
                    quota.reservar(usuario, false, "concorrencia");
                    return "OK";
                } catch (IaException erro) {
                    return erro.getCodigo();
                }
            };
            var respostas = List.of(executor.submit(tarefa), executor.submit(tarefa));
            inicio.countDown();
            assertThat(List.of(respostas.get(0).get(10, TimeUnit.SECONDS),
                    respostas.get(1).get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "LIMITE_IA");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ia_uso WHERE usuario_id = ?", Long.class, usuario)).isEqualTo(1);
    }
}
