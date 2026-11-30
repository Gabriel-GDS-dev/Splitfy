package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.doc.ArtistaDuplicataControllerDoc;
import com.example.Splitfy.catalog.duplicata.DuplicataArtistaService;
import com.example.Splitfy.catalog.duplicata.DuplicatasResponse;
import com.example.Splitfy.catalog.duplicata.MesclagemArtistaService;
import com.example.Splitfy.catalog.duplicata.MesclagemRequest;
import com.example.Splitfy.catalog.duplicata.MesclagemResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/artistas")
@PreAuthorize("hasRole('ADMIN')")
public class ArtistaDuplicataController implements ArtistaDuplicataControllerDoc {

    private final DuplicataArtistaService duplicataService;
    private final MesclagemArtistaService mesclagemService;

    public ArtistaDuplicataController(DuplicataArtistaService duplicataService, MesclagemArtistaService mesclagemService) {
        this.duplicataService = duplicataService;
        this.mesclagemService = mesclagemService;
    }

    @GetMapping("/duplicatas")
    public DuplicatasResponse listarDuplicatas(@RequestParam(defaultValue = "0.85") double limiar,
                                               @RequestParam(defaultValue = "false") boolean usarIa,
                                               Authentication authentication) {
        return duplicataService.listar(limiar, usarIa, usuarioId(authentication));
    }

    @PostMapping("/mesclar")
    public MesclagemResponse mesclar(@RequestBody @Valid MesclagemRequest request) {
        return mesclagemService.mesclar(request);
    }

    // O subject do JWT é o id do usuário (mesma convenção do histórico e das recomendações).
    private static Long usuarioId(Authentication authentication) {
        try {
            return Long.valueOf(authentication.getName());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
