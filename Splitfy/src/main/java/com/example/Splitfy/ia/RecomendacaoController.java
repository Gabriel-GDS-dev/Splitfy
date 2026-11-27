package com.example.Splitfy.ia;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/usuarios/{usuarioId}/recomendacoes")
@Tag(name = "IA e personalização")
@SecurityRequirement(name = "bearerAuth")
public class RecomendacaoController {
    private final RecomendacaoService service;

    public RecomendacaoController(RecomendacaoService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN') or #p0.toString() == authentication.name")
    @Operation(summary = "Recomendar músicas do catálogo",
            description = "Sem personalizar=true, retorna músicas populares sem consultar o histórico. Quando solicitado, usa histórico e curtidas para encontrar ouvintes parecidos; sem correspondências, usa o gênero favorito ou a popularidade do catálogo. Não chama o provedor de IA.")
    @ApiResponse(responseCode = "200", description = "Recomendações do catálogo",
            content = @Content(examples = @ExampleObject(value = "{\"origem\":\"HISTORICO_E_CURTIDAS\",\"itens\":[{\"musicaId\":91,\"titulo\":\"Faixa\",\"artista\":\"Artista\",\"motivo\":\"Pessoas com gostos parecidos ouviram esta música.\"}]}")))
    public RecomendacaoService.Recomendacoes recomendar(@PathVariable Long usuarioId,
                                                         @RequestParam(defaultValue = "20") int limite,
                                                         @RequestParam(defaultValue = "false") boolean personalizar) {
        return service.recomendar(usuarioId, limite, personalizar);
    }
}
