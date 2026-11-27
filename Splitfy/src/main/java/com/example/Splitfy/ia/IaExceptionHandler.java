package com.example.Splitfy.ia;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class IaExceptionHandler {
    @ExceptionHandler(IaException.class)
    public ResponseEntity<Map<String, String>> tratar(IaException erro) {
        return ResponseEntity.status(erro.getStatus())
                .body(Map.of("codigo", erro.getCodigo(), "mensagem", erro.getMessage()));
    }
}
