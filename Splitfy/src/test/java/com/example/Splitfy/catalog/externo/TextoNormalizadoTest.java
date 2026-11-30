package com.example.Splitfy.catalog.externo;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TextoNormalizadoTest {

    @Test
    void normalizarRemoveAcentoPontuacaoEMaiusculas() {
        assertThat(TextoNormalizado.normalizar("  Titãs!! ")).isEqualTo("titas");
        assertThat(TextoNormalizado.normalizar("AC/DC")).isEqualTo("ac dc");
        assertThat(TextoNormalizado.normalizar("Beyoncé")).isEqualTo("beyonce");
        assertThat(TextoNormalizado.normalizar(null)).isEmpty();
    }

    @Test
    void normalizarTituloIgnoraMarcasDeEdicao() {
        assertThat(TextoNormalizado.normalizarTitulo("OK Computer (Remastered 2011)")).isEqualTo("ok computer");
        assertThat(TextoNormalizado.normalizarTitulo("1989 [Deluxe Edition]")).isEqualTo("1989");
        assertThat(TextoNormalizado.normalizarTitulo("Abbey Road - 2019 Remaster")).isEqualTo("abbey road");
        assertThat(TextoNormalizado.normalizarTitulo("Cabeça Dinossauro")).isEqualTo("cabeca dinossauro");
        // Título que é só a marca não fica vazio.
        assertThat(TextoNormalizado.normalizarTitulo("(Deluxe)")).isEqualTo("deluxe");
    }

    @Test
    void similaridadeUsaLevenshteinSobreTextoNormalizado() {
        assertThat(TextoNormalizado.similaridade("Titãs", "titas")).isEqualTo(1.0);
        assertThat(TextoNormalizado.similaridade("Radiohead", "Radiohed")).isCloseTo(0.888, within(0.001));
        assertThat(TextoNormalizado.similaridade("Pitty", "Madonna")).isLessThan(0.3);
        assertThat(TextoNormalizado.levenshtein("kitten", "sitting")).isEqualTo(3);
    }

    @Test
    void limitarCortaNoTamanhoDaColuna() {
        assertThat(TextoNormalizado.limitar("  abcdef  ", 3)).isEqualTo("abc");
        assertThat(TextoNormalizado.limitar(null, 3)).isNull();
    }
}
