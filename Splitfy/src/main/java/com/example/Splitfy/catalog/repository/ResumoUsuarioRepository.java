package com.example.Splitfy.catalog.repository;

import com.example.Splitfy.catalog.entity.ResumoUsuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ResumoUsuarioRepository
        extends JpaRepository<ResumoUsuario, Long> {

    Optional<ResumoUsuario> findByUsuarioIdAndPeriodo(
            Long usuarioId, String periodo
    );
}
