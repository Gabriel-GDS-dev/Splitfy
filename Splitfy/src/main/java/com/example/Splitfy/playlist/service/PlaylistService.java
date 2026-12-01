package com.example.Splitfy.playlist.service;

import com.example.Splitfy.catalog.entity.Musica;
import com.example.Splitfy.catalog.repository.MusicaRepository;
import com.example.Splitfy.moderacao.ModeracaoService;
import com.example.Splitfy.playlist.dto.AdicionarMusicaRequest;
import com.example.Splitfy.playlist.dto.PlaylistMusicaResponse;
import com.example.Splitfy.playlist.dto.PlaylistRequest;
import com.example.Splitfy.playlist.dto.PlaylistResponse;
import com.example.Splitfy.playlist.entity.Playlist;
import com.example.Splitfy.playlist.entity.PlaylistMusica;
import com.example.Splitfy.playlist.exception.PlaylistNotFoundException;
import com.example.Splitfy.playlist.exception.PlaylistValidationException;
import com.example.Splitfy.playlist.repository.PlaylistMusicaRepository;
import com.example.Splitfy.playlist.repository.PlaylistRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PlaylistService {

    private final PlaylistRepository playlistRepository;
    private final PlaylistMusicaRepository playlistMusicaRepository;
    private final MusicaRepository musicaRepository;
    private final ModeracaoService moderacaoService;

    public PlaylistService(PlaylistRepository playlistRepository,
                           PlaylistMusicaRepository playlistMusicaRepository,
                           MusicaRepository musicaRepository,
                           ModeracaoService moderacaoService) {
        this.playlistRepository = playlistRepository;
        this.playlistMusicaRepository = playlistMusicaRepository;
        this.musicaRepository = musicaRepository;
        this.moderacaoService = moderacaoService;
    }

    @Transactional(readOnly = true)
    public List<PlaylistResponse> listar() {
        List<Playlist> playlists = administradorAutenticado()
                ? playlistRepository.findAll()
                : playlistRepository.findVisiveisPara(usuarioAutenticadoId());
        return playlists.stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PlaylistResponse buscar(Long id) {
        return toResponse(buscarVisivel(id));
    }

    @Transactional(readOnly = true)
    public List<PlaylistResponse> listarPorUsuario(Long usuarioId) {
        if (!playlistRepository.usuarioExiste(usuarioId)) {
            throw new PlaylistNotFoundException("Usuario nao encontrado.");
        }
        List<Playlist> playlists = podeGerenciarPlaylistsDe(usuarioId)
                ? playlistRepository.findByUsuarioIdOrderByNomeAsc(usuarioId)
                : playlistRepository.findByUsuarioIdAndPublicaTrueOrderByNomeAsc(usuarioId);
        return playlists.stream()
                .map(this::toResponse)
                .toList();
    }

    // Sem @Transactional: a moderação pode chamar a IA e não deve segurar uma conexão do banco.
    // Cada chamada ao repositório já roda na própria transação.
    public PlaylistResponse criar(PlaylistRequest request) {
        Map<String, String> campos = new LinkedHashMap<>();
        String nome = limparTexto(request.nome());
        if (nome == null) {
            campos.put("nome", "Nome da playlist e obrigatorio.");
        }
        if (request.usuarioId() == null || request.usuarioId() <= 0) {
            campos.put("usuarioId", "Usuario e obrigatorio.");
        } else if (!playlistRepository.usuarioExiste(request.usuarioId())) {
            campos.put("usuarioId", "Usuario nao encontrado.");
        }
        if (!campos.isEmpty()) {
            throw new PlaylistValidationException("Dados de playlist invalidos.", campos);
        }
        if (!podeGerenciarPlaylistsDe(request.usuarioId())) {
            throw new AccessDeniedException("Voce so pode criar playlists para o seu proprio usuario.");
        }
        String descricao = limparTexto(request.descricao());
        boolean emRevisao = moderar(nome, descricao, request.usuarioId());
        boolean publica = !emRevisao && request.publica() != null && request.publica();
        Playlist playlist = new Playlist(nome, descricao, publica, request.usuarioId());
        playlist.setGeradaPorIa(Boolean.TRUE.equals(request.geradaPorIa()));
        playlist.setModeracaoStatus(emRevisao ? "EM_REVISAO" : "APROVADA");
        return toResponse(playlistRepository.save(playlist));
    }

    // Sem @Transactional pelo mesmo motivo de criar().
    public PlaylistResponse atualizar(Long id, PlaylistRequest request) {
        Playlist playlist = buscarVisivel(id);
        exigirDono(playlist, "Apenas o dono da playlist pode edita-la.");
        Map<String, String> campos = new LinkedHashMap<>();
        String nome = limparTexto(request.nome());
        if (nome == null) {
            campos.put("nome", "Nome da playlist e obrigatorio.");
        }
        if (request.usuarioId() == null || !request.usuarioId().equals(playlist.getUsuarioId())) {
            campos.put("usuarioId", "Apenas o dono da playlist pode edita-la.");
        }
        if (!campos.isEmpty()) {
            throw new PlaylistValidationException("Dados de playlist invalidos.", campos);
        }
        String descricao = limparTexto(request.descricao());
        boolean emRevisao = moderar(nome, descricao, request.usuarioId());
        playlist.setNome(nome);
        playlist.setDescricao(descricao);
        playlist.setPublica(!emRevisao && request.publica() != null && request.publica());
        playlist.setModeracaoStatus(emRevisao ? "EM_REVISAO" : "APROVADA");
        if (request.geradaPorIa() != null) {
            playlist.setGeradaPorIa(request.geradaPorIa());
        }
        return toResponse(playlistRepository.save(playlist));
    }

    @Transactional
    public void excluir(Long id, Long usuarioId) {
        Playlist playlist = buscarVisivel(id);
        exigirDono(playlist, "Apenas o dono da playlist pode exclui-la.");
        if (usuarioId == null || !usuarioId.equals(playlist.getUsuarioId())) {
            throw new PlaylistValidationException(
                    "Apenas o dono da playlist pode exclui-la.",
                    Map.of("usuarioId", "Usuario nao autorizado.")
            );
        }
        playlistRepository.delete(playlist);
    }

    @Transactional(readOnly = true)
    public List<PlaylistMusicaResponse> listarMusicas(Long playlistId) {
        buscarVisivel(playlistId);
        return playlistMusicaRepository.findByPlaylistId(playlistId).stream()
                .map(this::toMusicaResponse)
                .toList();
    }

    @Transactional
    public PlaylistMusicaResponse adicionarMusica(Long playlistId, AdicionarMusicaRequest request) {
        Playlist playlist = buscarVisivel(playlistId);
        exigirDono(playlist, "Apenas o dono da playlist pode adicionar musicas.");
        Map<String, String> campos = new LinkedHashMap<>();
        if (request.usuarioId() == null || !request.usuarioId().equals(playlist.getUsuarioId())) {
            campos.put("usuarioId", "Apenas o dono da playlist pode adicionar musicas.");
        }
        if (request.musicaId() == null || request.musicaId() <= 0) {
            campos.put("musicaId", "Musica e obrigatoria.");
        }
        if (!campos.isEmpty()) {
            throw new PlaylistValidationException("Dados invalidos.", campos);
        }
        Musica musica = musicaRepository.findById(request.musicaId())
                .orElseThrow(() -> new PlaylistNotFoundException("Musica nao encontrada."));
        if (playlistMusicaRepository.existsByPlaylistIdAndMusicaId(playlistId, request.musicaId())) {
            throw new PlaylistValidationException(
                    "Musica ja esta na playlist.",
                    Map.of("musicaId", "Musica duplicada na playlist.")
            );
        }
        PlaylistMusica pm = new PlaylistMusica(playlist, musica);
        return toMusicaResponse(playlistMusicaRepository.save(pm));
    }

    @Transactional
    public void removerMusica(Long playlistId, Long musicaId, Long usuarioId) {
        Playlist playlist = buscarVisivel(playlistId);
        exigirDono(playlist, "Apenas o dono da playlist pode remover musicas.");
        if (usuarioId == null || !usuarioId.equals(playlist.getUsuarioId())) {
            throw new PlaylistValidationException(
                    "Apenas o dono da playlist pode remover musicas.",
                    Map.of("usuarioId", "Usuario nao autorizado.")
            );
        }
        PlaylistMusica pm = playlistMusicaRepository.findByPlaylistIdAndMusicaId(playlistId, musicaId)
                .orElseThrow(() -> new PlaylistNotFoundException("Musica nao encontrada na playlist."));
        playlistMusicaRepository.delete(pm);
    }

    /**
     * Modera nome e descrição. Reprovado: 422 CONTEUDO_REJEITADO.
     * Em revisão: a playlist é salva, mas fica privada até o texto ser corrigido.
     */
    private boolean moderar(String nome, String descricao, Long usuarioId) {
        String texto = descricao == null ? nome : nome + "\n" + descricao;
        ModeracaoService.Resultado resultado = moderacaoService.exigirPublicavel(texto, usuarioId, false);
        return resultado.decisao() == ModeracaoService.Decisao.EM_REVISAO;
    }

    private Playlist buscarEntidade(Long id) {
        return playlistRepository.findById(id)
                .orElseThrow(() -> new PlaylistNotFoundException("Playlist nao encontrada."));
    }

    /**
     * Playlists privadas so existem para o dono e para administradores.
     * Para os demais usuarios respondemos 404, sem revelar que a playlist existe.
     */
    private Playlist buscarVisivel(Long id) {
        Playlist playlist = buscarEntidade(id);
        if (!playlist.isPublica() && !podeGerenciarPlaylistsDe(playlist.getUsuarioId())) {
            throw new PlaylistNotFoundException("Playlist nao encontrada.");
        }
        return playlist;
    }

    private void exigirDono(Playlist playlist, String mensagem) {
        if (!podeGerenciarPlaylistsDe(playlist.getUsuarioId())) {
            throw new AccessDeniedException(mensagem);
        }
    }

    private boolean podeGerenciarPlaylistsDe(Long usuarioId) {
        if (administradorAutenticado()) {
            return true;
        }
        Long logado = usuarioAutenticadoId();
        return logado != null && logado.equals(usuarioId);
    }

    private Long usuarioAutenticadoId() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao == null || autenticacao.getName() == null) {
            return null;
        }
        try {
            return Long.valueOf(autenticacao.getName());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean administradorAutenticado() {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        return autenticacao != null && autenticacao.getAuthorities().stream()
                .anyMatch(permissao -> "ROLE_ADMIN".equals(permissao.getAuthority()));
    }

    private String limparTexto(String valor) {
        if (valor == null || valor.trim().isEmpty()) {
            return null;
        }
        return valor.trim();
    }

    private PlaylistResponse toResponse(Playlist playlist) {
        return new PlaylistResponse(
                playlist.getId(),
                playlist.getNome(),
                playlist.getDescricao(),
                playlist.isPublica(),
                playlist.getUsuarioId(),
                playlist.getCriadoEm(),
                playlist.isGeradaPorIa(),
                playlist.getModeracaoStatus()
        );
    }

    private PlaylistMusicaResponse toMusicaResponse(PlaylistMusica pm) {
        return new PlaylistMusicaResponse(
                pm.getId(),
                pm.getPlaylist().getId(),
                pm.getMusica().getId(),
                pm.getMusica().getTitulo(),
                pm.getAdicionadoEm()
        );
    }
}
