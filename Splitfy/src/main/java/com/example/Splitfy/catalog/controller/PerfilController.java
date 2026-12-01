package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.dto.PerfilRequest;
import com.example.Splitfy.catalog.dto.PerfilResponse;
import com.example.Splitfy.catalog.service.PerfilService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@RestController
@RequestMapping("/api/usuarios/{usuarioId}/perfil")
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN') or #p0.toString() == authentication.name")
public class PerfilController {

    private final PerfilService perfilService;

    public PerfilController(PerfilService perfilService) {
        this.perfilService = perfilService;
    }

    @GetMapping("/preferencia-ia")
    public com.example.Splitfy.catalog.dto.PreferenciaIaResponse preferencia(@PathVariable Long usuarioId) {
        return new com.example.Splitfy.catalog.dto.PreferenciaIaResponse(perfilService.buscarPreferenciaIa(usuarioId));
    }
    @PutMapping("/preferencia-ia")
    public com.example.Splitfy.catalog.dto.PreferenciaIaResponse preferencia(@PathVariable Long usuarioId,
            @RequestBody com.example.Splitfy.catalog.dto.PreferenciaIaRequest request) {
        return new com.example.Splitfy.catalog.dto.PreferenciaIaResponse(perfilService.atualizarPreferenciaIa(usuarioId, request.permitirPersonalizacao()));
    }
    @GetMapping
    public PerfilResponse buscarPerfil(@PathVariable Long usuarioId) {
        return perfilService.buscarPorUsuario(usuarioId);
    }

    @PostMapping
    public ResponseEntity<PerfilResponse> criarPerfil(
            @PathVariable Long usuarioId,
            @RequestBody PerfilRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(perfilService.criar(usuarioId, request));
    }

    @PutMapping
    public PerfilResponse atualizarPerfil(
            @PathVariable Long usuarioId,
            @RequestBody PerfilRequest request) {

        return perfilService.atualizar(usuarioId, request);
    }

    @DeleteMapping
    public ResponseEntity<Void> excluirPerfil(
            @PathVariable Long usuarioId) {

        perfilService.excluir(usuarioId);

        return ResponseEntity.noContent().build();
    }
}