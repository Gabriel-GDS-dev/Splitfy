package com.example.Splitfy.catalog.doc;

import com.example.Splitfy.catalog.duplicata.DuplicatasResponse;
import com.example.Splitfy.catalog.duplicata.MesclagemRequest;
import com.example.Splitfy.catalog.duplicata.MesclagemResponse;
import com.example.Splitfy.catalog.exception.ErroResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;

@Tag(name = "Artistas duplicados", description = "Detecção de artistas repetidos e mesclagem. Exige ADMIN.")
@SecurityRequirement(name = "bearerAuth")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Token JWT ausente, inválido ou expirado", content = @Content()),
        @ApiResponse(responseCode = "403", description = "Exige ADMIN", content = @Content())
})
public interface ArtistaDuplicataControllerDoc {

    @Operation(summary = "Listar possíveis artistas duplicados",
            description = "Compara os nomes normalizados (minúsculas, sem acento e sem pontuação) com Levenshtein. "
                    + "Artistas com ids diferentes na mesma fonte externa são homônimos e não aparecem. "
                    + "Com usarIa=true, até 20 pares REVISAR (0,75 a 0,90) vão para a IA, que só sugere. "
                    + "Se a IA estiver desligada ou falhar, a lista vem igual e avisoIa traz o código.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pares encontrados (no máximo 100)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DuplicatasResponse.class),
                            examples = @ExampleObject(value = "{\"limiar\":0.85,\"total\":1,\"iaConsultada\":false,\"avisoIa\":null,\"pares\":[{\"artistaA\":{\"id\":1,\"nome\":\"Titãs\",\"pais\":\"Brasil\",\"fonteExterna\":null,\"idExterno\":null,\"totalAlbuns\":3},\"artistaB\":{\"id\":7,\"nome\":\"Titas\",\"pais\":null,\"fonteExterna\":null,\"idExterno\":null,\"totalAlbuns\":0},\"similaridade\":1.0,\"classificacao\":\"PROVAVEL\",\"destinoSugeridoId\":1,\"sugestaoIa\":null}]}"))),
            @ApiResponse(responseCode = "400", description = "limiar fora de 0.5 a 1.0",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
    })
    DuplicatasResponse listarDuplicatas(
            @Parameter(description = "Similaridade mínima (0.5 a 1.0)", example = "0.85") double limiar,
            @Parameter(description = "Pedir opinião da IA nos pares duvidosos (consome a cota de IA do ADMIN)", example = "false") boolean usarIa,
            @Parameter(hidden = true) Authentication authentication);

    @Operation(summary = "Mesclar dois artistas",
            description = "Em uma transação, move os álbuns da origem para o destino e exclui a origem. "
                    + "Se só a origem tiver id externo, ele passa para o destino. Álbuns de mesmo título não são fundidos; viram aviso.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Mesclagem concluída",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = MesclagemResponse.class))),
            @ApiResponse(responseCode = "400", description = "Ids ausentes, não positivos ou iguais",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class))),
            @ApiResponse(responseCode = "404", description = "Origem ou destino não existe (inclusive se a origem já foi mesclada)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
    })
    MesclagemResponse mesclar(@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = MesclagemRequest.class),
                    examples = @ExampleObject(value = "{\"origemId\":7,\"destinoId\":1}")))
                              MesclagemRequest request);
}
