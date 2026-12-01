package com.example.Splitfy.catalog.ia;

public class CatalogoIaException extends RuntimeException {
    private final int status;
    private final String codigo;
    public CatalogoIaException(int status, String codigo, String mensagem) {
        super(mensagem); this.status = status; this.codigo = codigo;
    }
    public int status() { return status; }
    public String codigo() { return codigo; }
}
