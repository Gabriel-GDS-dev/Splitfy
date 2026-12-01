package com.example.Splitfy.playlist.repository;

import com.example.Splitfy.playlist.dto.CurtidaUsuario;
import com.example.Splitfy.playlist.entity.Avaliacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.List;
import com.example.Splitfy.playlist.dto.AvaliacaoResponse;

public interface AvaliacaoRepository extends JpaRepository<Avaliacao, Long> {

    @Query("select new com.example.Splitfy.playlist.dto.AvaliacaoResponse(a.id, a.usuarioId, a.musica.id, a.curtido, a.nota, a.criadoEm) from Avaliacao a where a.usuarioId = :usuarioId order by a.id")
    List<AvaliacaoResponse> listarPorUsuario(@Param("usuarioId") Long usuarioId);

    @Query("select a from Avaliacao a where a.usuarioId = :usuarioId and a.musica.id = :musicaId")
    Optional<Avaliacao> findByUsuarioIdAndMusicaId(@Param("usuarioId") Long usuarioId, @Param("musicaId") Long musicaId);

    @Query("select case when count(a) > 0 then true else false end from Avaliacao a where a.usuarioId = :usuarioId and a.musica.id = :musicaId")
    boolean existsByUsuarioIdAndMusicaId(@Param("usuarioId") Long usuarioId, @Param("musicaId") Long musicaId);

    @Query("select count(a) from Avaliacao a where a.musica.id = :musicaId and a.curtido = true")
    long contarCurtidas(@Param("musicaId") Long musicaId);

    /** Curtidas do usuário (id da música e data), da mais recente para a mais antiga. Usado por recomendações e playlist por IA. */
    @Query("select new com.example.Splitfy.playlist.dto.CurtidaUsuario(a.musica.id, a.criadoEm) from Avaliacao a "
            + "where a.usuarioId = :usuarioId and a.curtido = true order by a.criadoEm desc, a.id desc")
    List<CurtidaUsuario> listarCurtidas(@Param("usuarioId") Long usuarioId);

    @Query(value = "select exists(select 1 from usuario where id = :usuarioId)", nativeQuery = true)
    boolean usuarioExiste(@Param("usuarioId") Long usuarioId);
}
