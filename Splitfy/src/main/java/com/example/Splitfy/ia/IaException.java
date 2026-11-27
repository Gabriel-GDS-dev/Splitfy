package com.example.Splitfy.ia;

import org.springframework.http.HttpStatus;

public class IaException extends RuntimeException {
    private final HttpStatus status;
    private final String codigo;

    public IaException(HttpStatus status, String codigo, String mensagem) {
        super(mensagem);
        this.status = status;
        this.codigo = codigo;
    }

    public HttpStatus getStatus() { return status; }
    public String getCodigo() { return codigo; }

    public static IaException desabilitada() {
        return new IaException(HttpStatus.SERVICE_UNAVAILABLE, "IA_DESABILITADA", "Recurso de IA desabilitado.");
    }

    public static IaException indisponivel() {
        return new IaException(HttpStatus.SERVICE_UNAVAILABLE, "IA_INDISPONIVEL", "Recurso temporariamente indisponível.");
    }

    public static IaException limite() {
        return new IaException(HttpStatus.TOO_MANY_REQUESTS, "LIMITE_IA", "Limite diário de IA atingido.");
    }
}
