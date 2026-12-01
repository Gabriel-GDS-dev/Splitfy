package com.example.Splitfy.catalog.externo;

import com.example.Splitfy.catalog.entity.Album;
import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.exception.DadosInvalidosException;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.AlbumExterno;
import com.example.Splitfy.catalog.repository.AlbumRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cria ou reaproveita álbuns vindos de um catálogo externo, já ligados ao artista local.
 * Ordem: (1) fonte + id externo; (2) título normalizado (sem "Remastered", "Deluxe"...) entre os álbuns
 * cadastrados à mão do mesmo artista; (3) cria. É idempotente: reimportar o mesmo álbum devolve o mesmo registro.
 */
@Service
public class AlbumImportService {

    private final AlbumRepository albumRepository;

    public AlbumImportService(AlbumRepository albumRepository) {
        this.albumRepository = albumRepository;
    }

    @Transactional
    public Album resolverOuCriar(AlbumExterno dto, Artista artista) {
        validar(dto);
        if (artista == null || artista.getId() == null) {
            throw new DadosInvalidosException("Informe um artista já salvo (use ArtistaImportService.resolverOuCriar antes).");
        }
        Album existente = encontrarExistentes(List.of(dto), artista).get(dto.idExterno());
        if (existente != null) {
            if (existente.getIdExterno() == null) {
                existente.setFonteExterna(dto.fonte());
                existente.setIdExterno(dto.idExterno());
                if (existente.getAnoLancamento() == null) {
                    existente.setAnoLancamento(anoValido(dto.ano()));
                }
                if (existente.getCapaUrl() == null) {
                    existente.setCapaUrl(TextoNormalizado.limitar(dto.capaUrl(), 2048));
                }
            }
            return existente;
        }
        Album novo = new Album();
        novo.setTitulo(TextoNormalizado.limitar(dto.titulo(), 200));
        novo.setAnoLancamento(anoValido(dto.ano()));
        novo.setCapaUrl(TextoNormalizado.limitar(dto.capaUrl(), 2048));
        novo.setArtista(artista);
        novo.setFonteExterna(dto.fonte());
        novo.setIdExterno(dto.idExterno());
        return albumRepository.save(novo);
    }

    /**
     * idExterno -> álbum local para os álbuns externos que já existem. {@code artistaLocal} pode ser nulo
     * (artista ainda não importado): nesse caso só a correspondência por id externo é possível.
     */
    @Transactional(readOnly = true)
    public Map<String, Album> encontrarExistentes(Collection<AlbumExterno> externos, Artista artistaLocal) {
        Map<String, Album> resultado = new HashMap<>();
        List<AlbumExterno> validos = externos.stream()
                .filter(e -> e != null && e.idExterno() != null && e.fonte() != null).toList();
        if (validos.isEmpty()) {
            return resultado;
        }
        Map<String, List<String>> idsPorFonte = new HashMap<>();
        validos.forEach(e -> idsPorFonte.computeIfAbsent(e.fonte(), f -> new ArrayList<>()).add(e.idExterno()));
        idsPorFonte.forEach((fonte, ids) -> albumRepository.findByFonteExternaAndIdExternoIn(fonte, ids)
                .forEach(a -> resultado.put(a.getIdExterno(), a)));

        if (artistaLocal == null || artistaLocal.getId() == null) {
            return resultado;
        }
        Map<String, Album> manuaisPorTitulo = new HashMap<>();
        albumRepository.findByArtistaId(artistaLocal.getId()).stream()
                .filter(a -> a.getIdExterno() == null)
                .sorted(Comparator.comparing(Album::getId))
                .forEach(a -> manuaisPorTitulo.putIfAbsent(TextoNormalizado.normalizarTitulo(a.getTitulo()), a));
        for (AlbumExterno e : validos) {
            if (!resultado.containsKey(e.idExterno())) {
                Album porTitulo = manuaisPorTitulo.get(TextoNormalizado.normalizarTitulo(e.titulo()));
                if (porTitulo != null) {
                    resultado.put(e.idExterno(), porTitulo);
                }
            }
        }
        return resultado;
    }

    private static void validar(AlbumExterno dto) {
        if (dto == null || vazio(dto.fonte()) || vazio(dto.idExterno()) || vazio(dto.titulo())) {
            throw new DadosInvalidosException("Álbum externo precisa de fonte, idExterno e título.");
        }
        if (dto.fonte().length() > 20 || dto.idExterno().length() > 64) {
            throw new DadosInvalidosException("fonte (até 20) ou idExterno (até 64) excede o tamanho permitido.");
        }
    }

    private static boolean vazio(String texto) {
        return texto == null || texto.isBlank();
    }

    // Mesma regra do cadastro manual (AlbumService): entre 1900 e o ano atual; fora disso fica sem ano.
    private static Integer anoValido(Integer ano) {
        return ano != null && ano >= 1900 && ano <= Year.now().getValue() ? ano : null;
    }
}
