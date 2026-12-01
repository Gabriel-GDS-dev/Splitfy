package com.example.Splitfy.playlist.controller;

import com.example.Splitfy.playlist.dto.GerarPlaylistRequest;
import com.example.Splitfy.playlist.dto.RascunhoPlaylistResponse;
import com.example.Splitfy.playlist.service.PlaylistGeracaoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/playlists")
@Tag(name = "IA e personalização")
@SecurityRequirement(name = "bearerAuth")
public class PlaylistGeracaoController {
    private final PlaylistGeracaoService service;

    public PlaylistGeracaoController(PlaylistGeracaoService service) {
        this.service = service;
    }

    @PostMapping("/gerar")
    @Operation(summary = "Gerar rascunho de playlist a partir de um pedido",
            description = "Usa o usuário do token. Pré-seleciona até 150 músicas do catálogo e a IA escolhe entre elas; "
                    + "o backend descarta IDs fora dos candidatos, remove repetidos e completa até a quantidade (5 a 30, padrão 15). "
                    + "Não grava nada: salve com POST /api/playlists (geradaPorIa=true) e POST /api/playlists/{id}/musicas. "
                    + "Com a IA desligada ou fora do ar, o rascunho é montado por regras (usouIa=false).")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(
            value = "{\"prompt\":\"treino pesado de 45 min\",\"quantidade\":15}")))
    @ApiResponse(responseCode = "200", description = "Rascunho da playlist",
            content = @Content(examples = @ExampleObject(value = "{\"nomeSugerido\":\"Treino pesado\",\"descricao\":\"Rock e metal para puxar ferro.\",\"aviso\":null,\"usouIa\":true,\"musicas\":[{\"id\":31,\"titulo\":\"Faixa\",\"artista\":\"Artista\",\"genero\":\"Rock\"}]}")))
    @ApiResponse(responseCode = "400", description = "Pedido vazio ou quantidade fora de 5 a 30")
    @ApiResponse(responseCode = "422", description = "Pedido com conteúdo ofensivo (codigo CONTEUDO_REJEITADO)")
    @ApiResponse(responseCode = "429", description = "Cota diária de IA esgotada (codigo LIMITE_IA)")
    public RascunhoPlaylistResponse gerar(@RequestBody GerarPlaylistRequest request, Authentication autenticacao) {
        Long usuarioId;
        try {
            usuarioId = Long.valueOf(autenticacao.getName());
        } catch (NumberFormatException erro) {
            usuarioId = null;
        }
        boolean admin = autenticacao.getAuthorities().stream()
                .anyMatch(papel -> "ROLE_ADMIN".equals(papel.getAuthority()));
        return service.gerar(request, usuarioId, admin);
    }
}
