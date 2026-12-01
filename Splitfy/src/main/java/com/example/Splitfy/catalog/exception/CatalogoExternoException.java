package com.example.Splitfy.catalog.exception;

import org.springframework.http.HttpStatus;

// Erros da integração com o catálogo externo e da mesclagem. O campo "codigo" segue a tabela 5.3 do plano de IA.
public class CatalogoExternoException extends RuntimeException {

    private final HttpStatus status;
    private final String codigo;

    public CatalogoExternoException(HttpStatus status, String codigo, String mensagem) {
        super(mensagem);
        this.status = status;
        this.codigo = codigo;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCodigo() {
        return codigo;
    }

    public static CatalogoExternoException indisponivel() {
        return new CatalogoExternoException(HttpStatus.SERVICE_UNAVAILABLE, "CATALOGO_EXTERNO_INDISPONIVEL",
                "Catálogo externo temporariamente indisponível. Tente novamente em instantes.");
    }

    public static CatalogoExternoException naoEncontrado(String recurso, String idExterno) {
        return new CatalogoExternoException(HttpStatus.NOT_FOUND, "NAO_ENCONTRADO_NO_CATALOGO_EXTERNO",
                recurso + " " + idExterno + " não encontrado no catálogo externo.");
    }

    public static CatalogoExternoException parametroInvalido(String mensagem) {
        return new CatalogoExternoException(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", mensagem);
    }
}
