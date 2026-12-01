package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.ia.FonteReproducaoService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/musicas")
public class FonteReproducaoController {
    private final FonteReproducaoService service;
    public FonteReproducaoController(FonteReproducaoService service) { this.service = service; }
    @io.swagger.v3.oas.annotations.Operation(summary = "Buscar e salvar links de reproducao da musica", description = "ADMIN. Reaproveita fontes existentes e consulta YouTube/Spotify para faixas sem link. Compara titulo, artista e duracao.")
    @io.swagger.v3.oas.annotations.responses.ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Musica atualizada e avisos da busca"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Permissao insuficiente"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Musica nao encontrada")})
    @PostMapping("/{id}/resolver-fontes")
    @PreAuthorize("hasRole('ADMIN')")
    public FonteReproducaoService.Resposta resolver(@PathVariable long id) { return service.resolver(id); }
}
