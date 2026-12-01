package com.example.Splitfy.ia;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "IA e personalização")
@SecurityRequirement(name = "bearerAuth")
public class IaController {
    private final IaProperties properties;
    private final JdbcTemplate jdbc;

    public IaController(IaProperties properties, JdbcTemplate jdbc) {
        this.properties = properties;
        this.jdbc = jdbc;
    }

    @GetMapping("/ia/status")
    @Operation(summary = "Consultar disponibilidade da IA")
    @ApiResponse(responseCode = "200", description = "Estado da base de IA",
            content = @Content(schema = @Schema(implementation = IaStatus.class),
                    examples = @ExampleObject(value = "{\"habilitado\":false,\"recursos\":[]}")))
    public IaStatus status() {
        return new IaStatus(properties.disponivel(), properties.disponivel() ? List.of("base", "playlist", "moderacao") : List.of());
    }

    @GetMapping("/admin/ia/uso")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Consultar consumo de IA por dia e recurso")
    @ApiResponse(responseCode = "200", description = "Totais por dia e recurso",
            content = @Content(examples = @ExampleObject(value = "[{\"dia\":\"2026-11-26\",\"recurso\":\"genero\",\"chamadas\":2,\"sucessos\":1,\"tokensEntrada\":200,\"tokensSaida\":40}]")))
    public List<IaUsoDia> uso(@RequestParam(required = false) LocalDate de,
                              @RequestParam(required = false) LocalDate ate) {
        LocalDate inicio = de == null ? LocalDate.now().minusDays(29) : de;
        LocalDate fim = ate == null ? LocalDate.now() : ate;
        if (fim.isBefore(inicio) || fim.isAfter(inicio.plusDays(365))) {
            throw new IaException(HttpStatus.BAD_REQUEST, "PERIODO_INVALIDO", "Informe um período de até 366 dias.");
        }
        return jdbc.query("""
                SELECT CAST(criado_em AS DATE) AS dia, recurso,
                       COUNT(*) AS chamadas,
                       SUM(CASE WHEN sucesso THEN 1 ELSE 0 END) AS sucessos,
                       SUM(tokens_entrada) AS tokens_entrada,
                       SUM(tokens_saida) AS tokens_saida
                FROM ia_uso WHERE criado_em >= ? AND criado_em < ?
                GROUP BY CAST(criado_em AS DATE), recurso
                ORDER BY dia DESC, recurso
                """, (rs, row) -> new IaUsoDia(rs.getDate("dia").toLocalDate(), rs.getString("recurso"),
                        rs.getLong("chamadas"), rs.getLong("sucessos"),
                        rs.getLong("tokens_entrada"), rs.getLong("tokens_saida")),
                Timestamp.valueOf(inicio.atStartOfDay()), Timestamp.valueOf(fim.plusDays(1).atStartOfDay()));
    }

    public record IaStatus(boolean habilitado, List<String> recursos) {
    }

    public record IaUsoDia(LocalDate dia, String recurso, long chamadas, long sucessos,
                           long tokensEntrada, long tokensSaida) {
    }
}
