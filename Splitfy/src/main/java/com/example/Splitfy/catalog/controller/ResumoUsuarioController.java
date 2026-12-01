package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.dto.ResumoUsuarioResponse;
import com.example.Splitfy.catalog.service.ResumoUsuarioService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/usuarios/{usuarioId}/resumo")
public class ResumoUsuarioController {

    private final ResumoUsuarioService resumoUsuarioService;

    public ResumoUsuarioController(ResumoUsuarioService resumoUsuarioService) {
        this.resumoUsuarioService = resumoUsuarioService;
    }

    @GetMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN') or #p0.toString() == authentication.name")
    public ResumoUsuarioResponse buscarResumo(
            @PathVariable Long usuarioId,
            @RequestParam String periodo) {

        return resumoUsuarioService.gerarResumo(usuarioId, periodo);
    }
}
