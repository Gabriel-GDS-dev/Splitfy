package com.example.Splitfy.catalog.controller;

import com.example.Splitfy.catalog.doc.CatalogoExternoControllerDoc;
import com.example.Splitfy.catalog.externo.AlbumComFaixasResponse;
import com.example.Splitfy.catalog.externo.AlbumExternoResponse;
import com.example.Splitfy.catalog.externo.ArtistaExternoResponse;
import com.example.Splitfy.catalog.externo.CatalogoExternoService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalogo-externo")
@PreAuthorize("hasRole('ADMIN')")
public class CatalogoExternoController implements CatalogoExternoControllerDoc {

    private final CatalogoExternoService service;

    public CatalogoExternoController(CatalogoExternoService service) {
        this.service = service;
    }

    @GetMapping("/artistas")
    public List<ArtistaExternoResponse> buscarArtistas(@RequestParam String q) {
        return service.buscarArtistas(q);
    }

    @GetMapping("/artistas/{idExterno}/albuns")
    public List<AlbumExternoResponse> listarAlbuns(@PathVariable String idExterno) {
        return service.listarAlbuns(idExterno);
    }

    @GetMapping("/albuns/{idExterno}")
    public AlbumComFaixasResponse obterAlbum(@PathVariable String idExterno) {
        return service.obterAlbum(idExterno);
    }
}
