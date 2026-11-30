package com.example.Splitfy.catalog.externo;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

// Regras determinísticas para comparar nomes vindos de fontes diferentes ("Titãs" x "titas", "AC/DC" x "AC DC").
public final class TextoNormalizado {

    private static final Pattern ACENTOS = Pattern.compile("\\p{M}+");
    private static final Pattern NAO_ALFANUMERICO = Pattern.compile("[^\\p{L}\\p{N}]+");
    // "(Remastered 2011)", "[Deluxe Edition]", "- 2011 Remaster" etc. não mudam a identidade do álbum.
    private static final Pattern EDICAO = Pattern.compile(
            "\\s*([(\\[][^)\\]]*(remaster|deluxe|edition|edição|edicao|expanded|anniversary|bonus)[^)\\]]*[)\\]]"
                    + "|-\\s*[^-]*(remaster|deluxe|edition|expanded|anniversary)[^-]*$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private TextoNormalizado() {
    }

    /** Minúsculas, sem acento, sem pontuação e com espaços simples. */
    public static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String semAcento = ACENTOS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
        return NAO_ALFANUMERICO.matcher(semAcento.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    /** Como {@link #normalizar}, mas antes remove marcas de edição (remaster, deluxe...). */
    public static String normalizarTitulo(String titulo) {
        if (titulo == null) {
            return "";
        }
        String limpo = EDICAO.matcher(titulo).replaceAll("");
        String normalizado = normalizar(limpo);
        // Se o título era só a marca de edição, mantém o original normalizado.
        return normalizado.isEmpty() ? normalizar(titulo) : normalizado;
    }

    /** Similaridade entre 0 e 1 baseada na distância de Levenshtein dos textos já normalizados. */
    public static double similaridade(String a, String b) {
        String x = normalizar(a);
        String y = normalizar(b);
        int maior = Math.max(x.length(), y.length());
        if (maior == 0) {
            return 1.0;
        }
        return 1.0 - (double) levenshtein(x, y) / maior;
    }

    static int levenshtein(String a, String b) {
        int[] anterior = new int[b.length() + 1];
        int[] atual = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            anterior[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            atual[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int custo = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                atual[j] = Math.min(Math.min(atual[j - 1] + 1, anterior[j] + 1), anterior[j - 1] + custo);
            }
            int[] troca = anterior;
            anterior = atual;
            atual = troca;
        }
        return anterior[b.length()];
    }

    /** Corta o texto no tamanho da coluna do banco. */
    public static String limitar(String texto, int maximo) {
        if (texto == null) {
            return null;
        }
        String limpo = texto.strip();
        return limpo.length() <= maximo ? limpo : limpo.substring(0, maximo).strip();
    }
}
