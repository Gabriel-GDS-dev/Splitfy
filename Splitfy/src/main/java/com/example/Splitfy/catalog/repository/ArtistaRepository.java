package com.example.Splitfy.catalog.repository;

import com.example.Splitfy.catalog.entity.Artista;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ArtistaRepository extends JpaRepository<Artista, Long> {

    Page<Artista> findByNomeContainingIgnoreCase(String nome, Pageable pageable);

    Optional<Artista> findByFonteExternaAndIdExterno(String fonteExterna, String idExterno);

    List<Artista> findByIdExternoIsNull();

    List<Artista> findByFonteExternaAndIdExternoIn(String fonteExterna, java.util.Collection<String> idsExternos);
}
