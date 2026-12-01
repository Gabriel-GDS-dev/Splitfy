package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.ia.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.net.URI;

@RestController
@RequestMapping("/api")
@Tag(name = "IA de generos e musicas")
@SecurityRequirement(name = "bearerAuth")
@ApiResponses({@ApiResponse(responseCode = "200", description = "Operacao concluida"),
        @ApiResponse(responseCode = "400", description = "Dados invalidos"),
        @ApiResponse(responseCode = "401", description = "Token ausente ou invalido"),
        @ApiResponse(responseCode = "403", description = "Permissao insuficiente"),
        @ApiResponse(responseCode = "404", description = "Recurso nao encontrado"),
        @ApiResponse(responseCode = "429", description = "Limite diario de IA atingido"),
        @ApiResponse(responseCode = "503", description = "Catalogo externo indisponivel")})
public class CatalogoInteligenteController {
    public record ClassificarRequest(@Schema(example = "false") Boolean aplicar) {}
    public record BuscaRequest(@Schema(example = "rock do Radiohead") String consulta, @Schema(example = "20") Integer limite) {}
    private final GeneroInteligenteService genero;
    private final BuscaInteligenteService busca;
    private final ImportacaoService importacao;
    public CatalogoInteligenteController(GeneroInteligenteService genero, BuscaInteligenteService busca, ImportacaoService importacao) {
        this.genero = genero; this.busca = busca; this.importacao = importacao;
    }
    @PostMapping("/musicas/{id}/classificar-genero")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Sugerir genero por tags e IA opcional", description = "Aplicar=false preserva o genero da musica. A sugestao sempre referencia um genero existente. Sem evidencia, usa Sem classificação.")
    public GeneroInteligenteService.Sugestao classificar(@PathVariable Long id, @RequestBody ClassificarRequest pedido) {
        return genero.classificar(id, Boolean.TRUE.equals(pedido.aplicar()));
    }
    @PostMapping("/musicas/busca-inteligente")
    @Operation(summary = "Buscar musicas com filtros extraidos de linguagem natural", description = "USER ou ADMIN. Sem IA disponivel, busca pelo titulo com o texto informado. Limite de 1 a 100, padrao 20.")
    public BuscaInteligenteService.Resposta buscar(@RequestBody BuscaRequest pedido) {
        return busca.buscar(pedido.consulta(), pedido.limite() == null ? 20 : pedido.limite());
    }
    @PostMapping("/importacoes/previa")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Consultar previa sem gravar", description = "tipo ALBUM ou ARTISTA, fonte MUSICBRAINZ e idExterno MBID. Previa limitada a 20 albuns; para discografias maiores consulte cada album.")
    public ImportacaoService.Previa previa(@RequestBody ImportacaoService.Pedido pedido) { return importacao.previa(pedido); }
    @PostMapping("/importacoes")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Agendar importacao de albuns selecionados", description = "Nao executa trabalho em segundo plano. Chame continuar para processar um album por chamada. albunsSelecionados aceita ate 100 MBIDs.")
    @ApiResponse(responseCode = "202", description = "Importacao criada; aguardando continuar")
    public ResponseEntity<ImportacaoService.Progresso> iniciar(@RequestBody ImportacaoService.Pedido pedido, Authentication auth) {
        long usuario;
        try { usuario = Long.parseLong(auth.getName()); }
        catch (NumberFormatException e) { throw new CatalogoIaException(400, "USUARIO_INVALIDO", "Token deve identificar um usuario local."); }
        var resposta = importacao.iniciar(pedido, usuario);
        return ResponseEntity.accepted().location(URI.create("/api/importacoes/" + resposta.id())).body(resposta);
    }
    @PostMapping("/importacoes/{id}/continuar")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Processar proximo album pendente", description = "Transacao por album, savepoint por faixa, deduplicacao pelo ID externo da faixa da edicao. Repetir apos conclusao nao altera contadores.")
    public ImportacaoService.Progresso continuar(@PathVariable long id) { return importacao.continuar(id); }
    @GetMapping("/importacoes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Consultar progresso e erros da importacao")
    public ImportacaoService.Progresso progresso(@PathVariable long id) { return importacao.buscar(id); }
    @DeleteMapping("/importacoes/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cancelar albuns pendentes", description = "Preserva as musicas dos albuns ja importados.")
    public ImportacaoService.Progresso cancelar(@PathVariable long id) { return importacao.cancelar(id); }
}
