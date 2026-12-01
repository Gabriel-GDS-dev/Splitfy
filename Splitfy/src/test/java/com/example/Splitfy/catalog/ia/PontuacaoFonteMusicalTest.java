package com.example.Splitfy.catalog.ia;

import com.example.Splitfy.catalog.service.BuscaMusicalService.Resultado;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class PontuacaoFonteMusicalTest {
    Resultado video(String titulo, String canal, Integer segundos) { return new Resultado("YOUTUBE", titulo, canal, "", "https://www.youtube.com/watch?v=abcdefghijk", "", segundos); }
    @Test void aceitaAudioOficialMasRejeitaCoverEDuracaoDesconhecida() {
        var oficial = video("Airbag Official Audio", "Radiohead - Topic", 284);
        var cover = video("Airbag cover live", "Radiohead cover", 284);
        assertThat(PontuacaoFonteMusical.pontuar("Airbag", "Radiohead", 284, oficial)).isEqualTo(85);
        assertThat(PontuacaoFonteMusical.escolher("Airbag", "Radiohead", 284, List.of(cover, oficial))).contains(oficial);
        assertThat(PontuacaoFonteMusical.escolher("Airbag", "Radiohead", 284, List.of(cover, video("Airbag", "Radiohead", null)))).isEmpty();
    }
    @Test void naoAceitaOutraMusicaApenasPorTerMesmoCanalEDuracao() {
        assertThat(PontuacaoFonteMusical.escolher("Airbag", "Radiohead", 284, List.of(video("Outra Faixa Official Audio", "Radiohead - Topic", 284)))).isEmpty();
    }
}
