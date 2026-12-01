package com.example.Splitfy.moderacao;

import com.example.Splitfy.ia.IaException;
import com.example.Splitfy.ia.IaProperties;
import com.example.Splitfy.ia.IaService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ModeracaoServiceTest {
    private final IaService ia = mock(IaService.class);

    private ModeracaoService servico(boolean habilitada) {
        IaProperties props = new IaProperties();
        props.setEnabled(habilitada);
        props.setApiKey(""); // sem chave: só regras
        return new ModeracaoService(props, ia);
    }

    @Test
    void comFlagDesligadaNadaEModerado() {
        assertThat(servico(false).analisar("seu filho da puta", 1L, false).decisao())
                .isEqualTo(ModeracaoService.Decisao.APROVADO);
    }

    @Test
    void regrasClassificamTextos() {
        ModeracaoService m = servico(true);
        assertThat(m.analisar("Rock pesado 2026").decisao()).isEqualTo(ModeracaoService.Decisao.APROVADO);
        assertThat(m.analisar("Músicas pra estudar à noite").decisao()).isEqualTo(ModeracaoService.Decisao.APROVADO);
        assertThat(m.analisar("SEU FILHO DA PUTÁ!!").decisao()).isEqualTo(ModeracaoService.Decisao.REJEITADO);
        assertThat(m.analisar("arrombado").categoria()).isEqualTo("OFENSIVO");
        assertThat(m.analisar("Som da p0rra", 1L, false).decisao()).isEqualTo(ModeracaoService.Decisao.EM_REVISAO);
        assertThat(m.analisar("seu c*zao").decisao()).isEqualTo(ModeracaoService.Decisao.EM_REVISAO);
        assertThat(m.analisar("http://a.com http://b.com www.c.com").categoria()).isEqualTo("SPAM");
        assertThat(m.analisar("me chama: fulano@email.com").categoria()).isEqualTo("DADOS_PESSOAIS");
        assertThat(m.analisar("zap 48 99999-1234").categoria()).isEqualTo("DADOS_PESSOAIS");
        verify(ia, never()).gerarJson(anyLong(), anyBoolean(), anyString(), anyString(), any(), any());
    }

    @Test
    void reprovadoGera422() {
        assertThatThrownBy(() -> servico(true).exigirPublicavel("viado", 1L, false))
                .isInstanceOf(IaException.class)
                .extracting(erro -> ((IaException) erro).getCodigo()).isEqualTo("CONTEUDO_REJEITADO");
    }
}
