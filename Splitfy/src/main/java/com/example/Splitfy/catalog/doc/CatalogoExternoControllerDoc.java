package com.example.Splitfy.catalog.doc;

import com.example.Splitfy.catalog.exception.ErroResponse;
import com.example.Splitfy.catalog.externo.AlbumComFaixasResponse;
import com.example.Splitfy.catalog.externo.AlbumExternoResponse;
import com.example.Splitfy.catalog.externo.ArtistaExternoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

@Tag(name = "Catálogo externo", description = "Busca de artistas, álbuns e faixas no MusicBrainz para a importação automática. Somente leitura; exige ADMIN.")
@SecurityRequirement(name = "bearerAuth")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Token JWT ausente, inválido ou expirado", content = @Content()),
        @ApiResponse(responseCode = "403", description = "Exige ADMIN", content = @Content()),
        @ApiResponse(responseCode = "503", description = "MusicBrainz fora do ar ou lento (codigo CATALOGO_EXTERNO_INDISPONIVEL)",
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
})
public interface CatalogoExternoControllerDoc {

    @Operation(summary = "Buscar artistas no catálogo externo",
            description = "Até 10 resultados por relevância. Cada um vem com jaCadastrado e idLocal (id externo já salvo ou, em cadastros manuais, mesmo nome normalizado).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Artistas encontrados (lista pode vir vazia)",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = ArtistaExternoResponse.class)),
                            examples = @ExampleObject(value = "[{\"fonte\":\"MUSICBRAINZ\",\"idExterno\":\"a74b1b7f-71a5-4011-9441-d0b5e4122711\",\"nome\":\"Radiohead\",\"pais\":\"GB\",\"desambiguacao\":null,\"inicio\":\"1991\",\"jaCadastrado\":true,\"idLocal\":12}]"))),
            @ApiResponse(responseCode = "400", description = "q com menos de 2 ou mais de 100 caracteres (codigo PARAMETRO_INVALIDO)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
    })
    List<ArtistaExternoResponse> buscarArtistas(@Parameter(description = "Nome do artista", example = "Radiohead", required = true) String q);

    @Operation(summary = "Listar álbuns de estúdio de um artista externo",
            description = "Ordenados por ano. Ao vivo, coletâneas e remixes ficam de fora. Cada álbum vem com jaCadastrado e idLocal.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Álbuns do artista",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = AlbumExternoResponse.class)),
                            examples = @ExampleObject(value = "[{\"fonte\":\"MUSICBRAINZ\",\"idExterno\":\"b1392450-e666-3926-a536-22c65f834433\",\"titulo\":\"OK Computer\",\"ano\":1997,\"capaUrl\":\"https://coverartarchive.org/release-group/b1392450-e666-3926-a536-22c65f834433/front\",\"artistaIdExterno\":\"a74b1b7f-71a5-4011-9441-d0b5e4122711\",\"artistaNome\":\"Radiohead\",\"jaCadastrado\":false,\"idLocal\":null}]"))),
            @ApiResponse(responseCode = "400", description = "Id externo não é um MBID válido (codigo PARAMETRO_INVALIDO)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class))),
            @ApiResponse(responseCode = "404", description = "Artista não existe no catálogo externo (codigo NAO_ENCONTRADO_NO_CATALOGO_EXTERNO)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
    })
    List<AlbumExternoResponse> listarAlbuns(@Parameter(description = "Id do artista no MusicBrainz (MBID)",
            example = "a74b1b7f-71a5-4011-9441-d0b5e4122711", required = true) String idExterno);

    @Operation(summary = "Obter álbum externo com faixas",
            description = "Escolhe a edição oficial mais antiga e devolve as faixas (disco, número, título, duração em ms e id da gravação). Não grava nada.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Álbum e faixas",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AlbumComFaixasResponse.class))),
            @ApiResponse(responseCode = "400", description = "Id externo não é um MBID válido (codigo PARAMETRO_INVALIDO)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class))),
            @ApiResponse(responseCode = "404", description = "Álbum não existe no catálogo externo (codigo NAO_ENCONTRADO_NO_CATALOGO_EXTERNO)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErroResponse.class)))
    })
    AlbumComFaixasResponse obterAlbum(@Parameter(description = "Id do álbum (release group) no MusicBrainz",
            example = "b1392450-e666-3926-a536-22c65f834433", required = true) String idExterno);
}
