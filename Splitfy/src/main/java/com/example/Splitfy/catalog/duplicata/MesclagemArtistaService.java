package com.example.Splitfy.catalog.duplicata;

import com.example.Splitfy.catalog.dto.ArtistaMapper;
import com.example.Splitfy.catalog.entity.Album;
import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.exception.DadosInvalidosException;
import com.example.Splitfy.catalog.exception.RecursoNaoEncontradoException;
import com.example.Splitfy.catalog.exception.RegraDeNegocioException;
import com.example.Splitfy.catalog.externo.TextoNormalizado;
import com.example.Splitfy.catalog.repository.AlbumRepository;
import com.example.Splitfy.catalog.repository.ArtistaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Mescla dois artistas numa transação: os álbuns da origem passam para o destino e a origem é excluída.
 * A regra de não excluir artista com álbuns continua valendo (a origem só é excluída depois de ficar vazia).
 * Álbuns com o mesmo título não são fundidos automaticamente (isso mexeria nas músicas); viram aviso.
 */
@Service
public class MesclagemArtistaService {

    private final ArtistaRepository artistaRepository;
    private final AlbumRepository albumRepository;

    public MesclagemArtistaService(ArtistaRepository artistaRepository, AlbumRepository albumRepository) {
        this.artistaRepository = artistaRepository;
        this.albumRepository = albumRepository;
    }

    @Transactional
    public MesclagemResponse mesclar(MesclagemRequest request) {
        Long origemId = request.origemId();
        Long destinoId = request.destinoId();
        if (origemId.equals(destinoId)) {
            throw new DadosInvalidosException("origemId e destinoId devem ser artistas diferentes.");
        }
        Artista origem = buscar(origemId);
        Artista destino = buscar(destinoId);

        List<String> avisos = new ArrayList<>();
        Set<String> titulosDestino = albumRepository.findByArtistaId(destinoId).stream()
                .map(a -> TextoNormalizado.normalizarTitulo(a.getTitulo())).collect(Collectors.toSet());
        for (Album album : albumRepository.findByArtistaId(origemId)) {
            if (titulosDestino.contains(TextoNormalizado.normalizarTitulo(album.getTitulo()))) {
                avisos.add("O destino já tinha um álbum com o título \"" + album.getTitulo()
                        + "\" (álbum " + album.getId() + " movido). Confira se é duplicata.");
            }
        }

        // O id externo da origem passa para o destino quando o destino não tem um,
        // para que uma nova importação reconheça o artista mesclado. Solta da origem antes por causa do índice único.
        if (destino.getIdExterno() == null && origem.getIdExterno() != null) {
            String fonte = origem.getFonteExterna();
            String idExterno = origem.getIdExterno();
            origem.setFonteExterna(null);
            origem.setIdExterno(null);
            artistaRepository.saveAndFlush(origem);
            destino.setFonteExterna(fonte);
            destino.setIdExterno(idExterno);
            artistaRepository.saveAndFlush(destino);
        } else if (origem.getIdExterno() != null && !origem.getIdExterno().equals(destino.getIdExterno())) {
            avisos.add("A origem tinha o id externo " + origem.getFonteExterna() + "/" + origem.getIdExterno()
                    + ", diferente do destino; ele foi descartado.");
        }

        int movidos = albumRepository.moverAlbuns(origemId, destinoId);
        if (albumRepository.existsByArtistaId(origemId)) {
            throw new RegraDeNegocioException("Não foi possível mover todos os álbuns do artista " + origemId + ".");
        }
        artistaRepository.deleteById(origemId);
        artistaRepository.flush();

        Artista atualizado = buscar(destinoId);
        return new MesclagemResponse(ArtistaMapper.toResponse(atualizado), origemId, movidos, List.copyOf(avisos));
    }

    private Artista buscar(Long id) {
        return artistaRepository.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Artista", id));
    }
}
