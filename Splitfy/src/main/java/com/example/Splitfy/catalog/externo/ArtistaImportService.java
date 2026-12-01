package com.example.Splitfy.catalog.externo;

import com.example.Splitfy.catalog.entity.Artista;
import com.example.Splitfy.catalog.exception.DadosInvalidosException;
import com.example.Splitfy.catalog.externo.CatalogoExternoClient.ArtistaExterno;
import com.example.Splitfy.catalog.repository.ArtistaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cria ou reaproveita artistas vindos de um catálogo externo. Usado pela importação (módulo do Gabriel).
 * Ordem de busca: (1) fonte + id externo; (2) nome normalizado entre artistas cadastrados à mão (sem id externo),
 * que passam a ficar vinculados; (3) só então cria. Chamar duas vezes com o mesmo dado devolve o mesmo registro.
 */
@Service
public class ArtistaImportService {

    private final ArtistaRepository artistaRepository;

    public ArtistaImportService(ArtistaRepository artistaRepository) {
        this.artistaRepository = artistaRepository;
    }

    @Transactional
    public Artista resolverOuCriar(ArtistaExterno dto) {
        validar(dto);
        Artista existente = encontrarExistentes(List.of(dto)).get(dto.idExterno());
        if (existente != null) {
            if (existente.getIdExterno() == null) {
                existente.setFonteExterna(dto.fonte());
                existente.setIdExterno(dto.idExterno());
            }
            return existente;
        }
        Artista novo = new Artista();
        novo.setNome(TextoNormalizado.limitar(dto.nome(), 150));
        novo.setPais(TextoNormalizado.limitar(dto.pais(), 100));
        novo.setInicioCarreira(dataCompleta(dto.inicio()));
        novo.setFonteExterna(dto.fonte());
        novo.setIdExterno(dto.idExterno());
        return artistaRepository.save(novo);
    }

    /**
     * Para cada artista externo que já tem correspondente local, devolve idExterno -> artista local.
     * Não grava nada; serve para marcar "jaCadastrado" nas buscas e na prévia.
     */
    @Transactional(readOnly = true)
    public Map<String, Artista> encontrarExistentes(Collection<ArtistaExterno> externos) {
        Map<String, Artista> resultado = new HashMap<>();
        List<ArtistaExterno> validos = externos.stream()
                .filter(e -> e != null && e.idExterno() != null && e.fonte() != null).toList();
        if (validos.isEmpty()) {
            return resultado;
        }
        Map<String, List<String>> idsPorFonte = new HashMap<>();
        validos.forEach(e -> idsPorFonte.computeIfAbsent(e.fonte(), f -> new java.util.ArrayList<>()).add(e.idExterno()));
        idsPorFonte.forEach((fonte, ids) -> artistaRepository.findByFonteExternaAndIdExternoIn(fonte, ids)
                .forEach(a -> resultado.put(a.getIdExterno(), a)));

        List<ArtistaExterno> semVinculo = validos.stream().filter(e -> !resultado.containsKey(e.idExterno())).toList();
        if (semVinculo.isEmpty()) {
            return resultado;
        }
        // Cadastros manuais: compara pelo nome normalizado; havendo mais de um, fica o mais antigo.
        Map<String, Artista> manuaisPorNome = new HashMap<>();
        artistaRepository.findByIdExternoIsNull().stream()
                .sorted(Comparator.comparing(Artista::getId))
                .forEach(a -> manuaisPorNome.putIfAbsent(TextoNormalizado.normalizar(a.getNome()), a));
        for (ArtistaExterno e : semVinculo) {
            Artista porNome = manuaisPorNome.get(TextoNormalizado.normalizar(e.nome()));
            if (porNome != null) {
                resultado.put(e.idExterno(), porNome);
            }
        }
        return resultado;
    }

    private static void validar(ArtistaExterno dto) {
        if (dto == null || vazio(dto.fonte()) || vazio(dto.idExterno()) || vazio(dto.nome())) {
            throw new DadosInvalidosException("Artista externo precisa de fonte, idExterno e nome.");
        }
        if (dto.fonte().length() > 20 || dto.idExterno().length() > 64) {
            throw new DadosInvalidosException("fonte (até 20) ou idExterno (até 64) excede o tamanho permitido.");
        }
    }

    private static boolean vazio(String texto) {
        return texto == null || texto.isBlank();
    }

    // O MusicBrainz às vezes informa só o ano ("1991"); nesse caso não inventamos dia e mês.
    private static LocalDate dataCompleta(String data) {
        if (data == null || data.length() != 10) {
            return null;
        }
        try {
            LocalDate valor = LocalDate.parse(data);
            return valor.isAfter(LocalDate.now()) ? null : valor;
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
