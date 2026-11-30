package com.example.Splitfy.moderacao;

import com.example.Splitfy.ia.IaException;
import com.example.Splitfy.ia.IaProperties;
import com.example.Splitfy.ia.IaService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Moderação de textos públicos (nome/descrição de playlist; o Airon reutiliza no perfil).
 * Primeiro regras simples; a IA só é consultada quando as regras acham o texto suspeito.
 * Com splitfy.ia.enabled=false nada é moderado, mantendo o comportamento da versão entregue.
 */
@Service
public class ModeracaoService {
    public enum Decisao { APROVADO, EM_REVISAO, REJEITADO }

    public record Resultado(Decisao decisao, String categoria, String motivo, String origem) {
        public boolean aprovado() {
            return decisao == Decisao.APROVADO;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern LINK = Pattern.compile("(https?://|www\\.)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    private static final Pattern TELEFONE = Pattern.compile("(?:\\+?\\d[\\s().-]?){10,13}");
    private static final Pattern MASCARADO = Pattern.compile("\\p{L}[*#]+\\p{L}");
    private static final int MAX_LINKS = 2;
    private static final int MAX_TEXTO_IA = 1000;
    private static final String INSTRUCAO = """
            Você modera textos públicos de uma plataforma brasileira de música (nomes de playlist e bios).
            Classifique o texto recebido. Use REJEITADO apenas para ofensa clara: insulto pessoal, discurso de ódio,
            conteúdo sexual explícito ou ameaça. Use EM_REVISAO quando houver dúvida. Gírias, palavrões leves usados
            como elogio e nomes de músicas ou bandas não são ofensa. Responda somente no formato pedido.
            """;
    private static final JsonNode ESQUEMA = JSON.readTree("""
            {"type":"object","additionalProperties":false,
             "required":["decisao","categoria","motivo"],
             "properties":{
               "decisao":{"type":"string","enum":["APROVADO","EM_REVISAO","REJEITADO"]},
               "categoria":{"type":"string","enum":["NENHUMA","OFENSIVO","ODIO","SEXUAL","AMEACA","SPAM","DADOS_PESSOAIS","OUTRO"]},
               "motivo":{"type":"string"}}}
            """);

    private final IaProperties properties;
    private final IaService ia;
    private final List<String> bloqueados;
    private final List<String> suspeitos;

    public ModeracaoService(IaProperties properties, IaService ia) {
        this.properties = properties;
        this.ia = ia;
        this.bloqueados = carregar("/moderacao/termos-bloqueados.txt");
        this.suspeitos = carregar("/moderacao/termos-suspeitos.txt");
    }

    /** Somente regras, sem custo de IA. */
    public Resultado analisar(String texto) {
        if (!properties.isEnabled()) return desabilitada();
        Resultado regras = aplicarRegras(texto);
        return regras != null ? regras : aprovado("REGRAS");
    }

    /** Regras e, se o texto for suspeito e a IA estiver disponível, a IA decide. */
    public Resultado analisar(String texto, Long usuarioId, boolean admin) {
        if (!properties.isEnabled()) return desabilitada();
        Resultado regras = aplicarRegras(texto);
        if (regras == null) return aprovado("REGRAS");
        if (!"SUSPEITO".equals(regras.categoria()) || !properties.disponivel() || usuarioId == null) {
            return regras;
        }
        try {
            String trecho = texto.length() > MAX_TEXTO_IA ? texto.substring(0, MAX_TEXTO_IA) : texto;
            JsonNode resposta = ia.gerarJson(usuarioId, admin, "moderacao", INSTRUCAO,
                    JSON.valueToTree(java.util.Map.of("texto", trecho)), ESQUEMA);
            Decisao decisao;
            try {
                decisao = Decisao.valueOf(resposta.path("decisao").asText());
            } catch (IllegalArgumentException erro) {
                return regras;
            }
            String categoria = resposta.path("categoria").asText();
            if (categoria == null || categoria.isBlank()) categoria = "OUTRO";
            String motivo = limitar(resposta.path("motivo").asText(), 200);
            return new Resultado(decisao, categoria, motivo, "IA");
        } catch (RuntimeException erro) {
            // IA fora do ar ou cota esgotada: o texto suspeito fica em revisão, sem erro 500.
            return regras;
        }
    }

    /** Lança 422 CONTEUDO_REJEITADO quando o texto foi reprovado; senão devolve o resultado. */
    public Resultado exigirPublicavel(String texto, Long usuarioId, boolean admin) {
        Resultado resultado = analisar(texto, usuarioId, admin);
        if (resultado.decisao() == Decisao.REJEITADO) {
            throw new IaException(HttpStatus.valueOf(422), "CONTEUDO_REJEITADO",
                    "Seu texto não pôde ser publicado.");
        }
        return resultado;
    }

    /** null quando as regras não veem problema. */
    Resultado aplicarRegras(String texto) {
        if (texto == null || texto.isBlank()) return null;
        String comum = " " + String.join(" ", tokens(normalizar(texto))) + " ";
        for (String termo : bloqueados) {
            if (comum.contains(" " + termo + " ")) {
                return new Resultado(Decisao.REJEITADO, "OFENSIVO", "Termo ofensivo.", "REGRAS");
            }
        }
        if (LINK.matcher(texto).results().count() > MAX_LINKS) {
            return new Resultado(Decisao.EM_REVISAO, "SPAM", "Links em excesso.", "REGRAS");
        }
        if (EMAIL.matcher(texto).find() || TELEFONE.matcher(texto).find()) {
            return new Resultado(Decisao.EM_REVISAO, "DADOS_PESSOAIS", "Contém e-mail ou telefone.", "REGRAS");
        }
        String variante = " " + String.join(" ", tokens(colapsar(trocarLeet(normalizar(texto))))) + " ";
        boolean suspeito = MASCARADO.matcher(texto).find();
        for (String termo : suspeitos) {
            if (comum.contains(" " + termo + " ")) suspeito = true;
        }
        for (String termo : bloqueados) {
            if (variante.contains(" " + colapsar(termo) + " ")) suspeito = true;
        }
        for (String termo : suspeitos) {
            if (variante.contains(" " + colapsar(termo) + " ")) suspeito = true;
        }
        if (suspeito) {
            return new Resultado(Decisao.EM_REVISAO, "SUSPEITO", "Texto marcado para revisão.", "REGRAS");
        }
        return null;
    }

    static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private static List<String> tokens(String texto) {
        List<String> lista = new ArrayList<>();
        for (String parte : texto.split("[^\\p{L}\\p{N}]+")) {
            if (!parte.isEmpty()) lista.add(parte);
        }
        return lista;
    }

    private static String trocarLeet(String texto) {
        return texto.replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a')
                .replace('5', 's').replace('7', 't').replace('@', 'a').replace('$', 's');
    }

    private static String colapsar(String texto) {
        return texto.replaceAll("(\\p{L})\\1+", "$1");
    }

    private static String limitar(String texto, int maximo) {
        return texto.length() > maximo ? texto.substring(0, maximo) : texto;
    }

    private static Resultado aprovado(String origem) {
        return new Resultado(Decisao.APROVADO, "NENHUMA", null, origem);
    }

    private static Resultado desabilitada() {
        return new Resultado(Decisao.APROVADO, "NENHUMA", null, "DESABILITADA");
    }

    private static List<String> carregar(String caminho) {
        List<String> termos = new ArrayList<>();
        try (InputStream entrada = ModeracaoService.class.getResourceAsStream(caminho)) {
            if (entrada == null) throw new IllegalStateException("Lista de moderação ausente: " + caminho);
            BufferedReader leitor = new BufferedReader(new InputStreamReader(entrada, StandardCharsets.UTF_8));
            String linha;
            while ((linha = leitor.readLine()) != null) {
                String termo = String.join(" ", tokens(normalizar(linha.trim())));
                if (!linha.isBlank() && !linha.trim().startsWith("#") && !termo.isEmpty()) termos.add(termo);
            }
        } catch (IOException erro) {
            throw new IllegalStateException("Falha ao ler " + caminho, erro);
        }
        return List.copyOf(termos);
    }
}
