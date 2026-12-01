package com.example.Splitfy.catalog.ia;

import java.text.Normalizer;
import java.util.Locale;

public final class TextoCatalogo {
    private TextoCatalogo() {}
    public static String normalizar(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }
    public static String mbid(String id) {
        if (id == null || !id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Informe um identificador MusicBrainz valido.");
        return id.toLowerCase(Locale.ROOT);
    }
}
