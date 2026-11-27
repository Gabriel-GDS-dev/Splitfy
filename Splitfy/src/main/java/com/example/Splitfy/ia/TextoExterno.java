package com.example.Splitfy.ia;

import tools.jackson.databind.ObjectMapper;

public final class TextoExterno {
    private TextoExterno() {
    }

    public static String delimitar(String texto, ObjectMapper mapper) {
        return "<texto_externo>\n" + mapper.writeValueAsString(texto) + "\n</texto_externo>";
    }
}
