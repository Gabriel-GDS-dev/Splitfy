package com.example.Splitfy.catalog.ia;

import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Savepoint;
import java.util.*;

@Service
public class ImportacaoService {
    public record Pedido(String tipo, String fonte, String idExterno, List<String> albunsSelecionados,
                         Boolean resolverFontes, Boolean classificarGenero) {}
    public record Erro(String item, String mensagem) {}
    public record Progresso(long id, String status, int totalAlbuns, int albunsProcessados,
                            int faixasCriadas, int faixasIgnoradas, List<Erro> erros) {}
    public record FaixaPrevia(String idExterno, String titulo, Integer numero, Integer duracaoMs, boolean jaCadastrada) {}
    public record AlbumPrevia(String idExterno, String titulo, Integer ano, String artista, String capaUrl,
                              boolean jaCadastrado, Long idLocal, List<FaixaPrevia> faixas) {}
    public record Previa(List<AlbumPrevia> albuns, Map<String, Integer> totais) {}
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final CatalogoExternoClient externo;
    private final CatalogoImportResolver resolver;
    private final GeneroInteligenteService genero;
    private final FonteReproducaoService fontes;
    public ImportacaoService(JdbcTemplate jdbc, PlatformTransactionManager manager, CatalogoExternoClient externo,
                             CatalogoImportResolver resolver, GeneroInteligenteService genero, FonteReproducaoService fontes) {
        this.jdbc = jdbc; this.tx = new TransactionTemplate(manager); this.externo = externo;
        this.resolver = resolver; this.genero = genero; this.fontes = fontes;
    }
    public Previa previa(Pedido pedido) {
        validar(pedido);
        List<String> ids = pedido.tipo().equals("ALBUM") ? List.of(TextoCatalogo.mbid(pedido.idExterno())) : externo.listarAlbuns(pedido.idExterno());
        // Previa de discografia mostra ate 20 albuns por chamada para limitar latencia.
        if (ids.size() > 20) throw new CatalogoIaException(400, "PREVIA_MUITO_GRANDE", "Consulte a previa de cada album separadamente (maximo 20 albuns por previa).");
        List<AlbumPrevia> albuns = new ArrayList<>(); int total = 0, novas = 0;
        for (String id : ids) {
            var a = externo.obterAlbumComFaixas(id);
            List<FaixaPrevia> faixas = new ArrayList<>();
            for (var f : a.faixas()) {
                boolean existe = existeFaixa(f.idExterno());
                faixas.add(new FaixaPrevia(f.idExterno(), f.titulo(), f.numero(), f.duracaoMs(), existe));
                total++; if (!existe) novas++;
            }
            Long local = resolver.albumLocal(a);
            albuns.add(new AlbumPrevia(a.idExterno(), a.titulo(), a.ano(), a.artista(), a.capaUrl(), local != null, local, List.copyOf(faixas)));
        }
        return new Previa(List.copyOf(albuns), Map.of("albuns", albuns.size(), "faixas", total, "faixasNovas", novas));
    }
    public Progresso iniciar(Pedido pedido, long usuarioId) {
        validar(pedido);
        List<String> selecionados = pedido.albunsSelecionados();
        if (pedido.tipo().equals("ALBUM") && (selecionados == null || selecionados.isEmpty())) selecionados = List.of(pedido.idExterno());
        if (selecionados == null || selecionados.isEmpty() || selecionados.size() > 100)
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Selecione de 1 a 100 albuns.");
        List<String> ids = selecionados.stream().map(TextoCatalogo::mbid).distinct().toList();
        if (pedido.tipo().equals("ALBUM") && (ids.size() != 1 || !ids.getFirst().equals(TextoCatalogo.mbid(pedido.idExterno()))))
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Selecione somente o album informado.");
        if (pedido.tipo().equals("ARTISTA") && !new HashSet<>(externo.listarAlbuns(pedido.idExterno())).containsAll(ids))
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Album selecionado nao pertence ao artista informado.");
        return tx.execute(s -> {
            long id = JdbcIds.inserir(jdbc, "INSERT INTO importacao(tipo,fonte,id_externo,total_albuns,resolver_fontes,classificar_genero,criado_por) VALUES (?,?,?,?,?,?,?)",
                    pedido.tipo(), pedido.fonte(), TextoCatalogo.mbid(pedido.idExterno()), ids.size(), !Boolean.FALSE.equals(pedido.resolverFontes()), Boolean.TRUE.equals(pedido.classificarGenero()), usuarioId);
            ids.forEach(a -> jdbc.update("INSERT INTO importacao_item(importacao_id,id_externo_album) VALUES (?,?)", id, a));
            return buscar(id);
        });
    }
    public Progresso continuar(long id) {
        Progresso atual = buscar(id);
        if (terminal(atual.status())) return atual;
        var itens = jdbc.queryForList("SELECT id_externo_album FROM importacao_item WHERE importacao_id=? AND status='PENDENTE' ORDER BY id LIMIT 1", String.class, id);
        if (itens.isEmpty()) return atual;
        String albumId = itens.getFirst();
        CatalogoExternoClient.AlbumExterno album;
        try { album = externo.obterAlbumComFaixas(albumId); }
        catch (CatalogoIaException e) { return falharItem(id, albumId, e.getMessage()); }
        if (!albumId.equals(album.idExterno()) || album.titulo() == null || album.titulo().isBlank()
                || album.titulo().length() > 200 || album.artista() == null || album.artista().isBlank() || album.artista().length() > 150
                || album.faixas() == null) return falharItem(id, albumId, "Metadados do album invalidos.");
        var configuracao = jdbc.queryForMap("SELECT resolver_fontes FROM importacao WHERE id=?", id);
        Map<String, FonteReproducaoService.Links> links = new HashMap<>();
        if (Boolean.TRUE.equals(configuracao.get("resolver_fontes"))) {
            for (var faixa : album.faixas()) {
                if (validarFaixa(faixa) != null) continue;
                boolean jaTemFonte = jdbc.queryForObject("SELECT COUNT(*) FROM musica WHERE fonte_externa='MUSICBRAINZ' AND id_externo=? AND (NULLIF(youtube_url,'') IS NOT NULL OR NULLIF(spotify_url,'') IS NOT NULL)", Integer.class, faixa.idExterno()) > 0;
                if (!jaTemFonte) links.put(faixa.idExterno(), fontes.buscar(faixa.titulo(), album.artista(), Math.max(1, (faixa.duracaoMs() + 500) / 1000)));
            }
        }
        try {
            return tx.execute(s -> {
                lock();
                if (terminal(buscar(id).status()) || !pendente(id, albumId)) return buscar(id);
                var config = jdbc.queryForMap("SELECT resolver_fontes,classificar_genero FROM importacao WHERE id=?", id);
                if (!albumId.equals(album.idExterno()) || album.titulo() == null || album.titulo().isBlank()
                        || album.titulo().length() > 200 || album.artista() == null || album.artista().isBlank() || album.artista().length() > 150)
                    throw new CatalogoIaException(400, "CATALOGO_INVALIDO", "Metadados do album invalidos.");
                TextoCatalogo.mbid(album.artistaId());
                long local = resolver.resolverOuCriar(album);
                long padrao = genero.padrao().getId();
                int criadas = 0, ignoradas = 0;
                for (var faixa : album.faixas()) {
                    if (existeFaixa(faixa.idExterno())) {
                        var link = links.get(faixa.idExterno());
                        if (link != null) {
                            long existente = jdbc.queryForObject("SELECT id FROM musica WHERE fonte_externa='MUSICBRAINZ' AND id_externo=?", Long.class, faixa.idExterno());
                            fontes.salvar(existente, link);
                            link.avisos().forEach(aviso -> erro(id, faixa.titulo(), aviso));
                        }
                        ignoradas++; continue;
                    }
                    String problema = validarFaixa(faixa);
                    if (problema != null) { erro(id, faixa.titulo(), problema); continue; }
                    // Savepoint por faixa evita que uma falha de SQL aborte a transacao do album no PostgreSQL.
                    boolean criada = Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> {
                        Savepoint savepoint = connection.setSavepoint();
                        try {
                            long musicaId = JdbcIds.inserir(jdbc, "INSERT INTO musica(titulo,duracao_segundos,numero_faixa,album_id,genero_id,fonte_externa,id_externo) VALUES (?,?,?,?,?,'MUSICBRAINZ',?)",
                                    faixa.titulo().trim(), Math.max(1, (faixa.duracaoMs() + 500L) / 1000L), faixa.numero(), local, padrao, faixa.idExterno());
                            List<String> tags = new ArrayList<>(album.tags()); tags.addAll(faixa.tags());
                            tags.stream().filter(t -> t != null && !t.isBlank() && t.length() <= 150).distinct().forEach(t ->
                                    jdbc.update("INSERT INTO musica_tag_externa(musica_id,tag) VALUES (?,?)", musicaId, t));
                            if (Boolean.TRUE.equals(config.get("classificar_genero"))) {
                                try {
                                    var sugestao = genero.sugerir(musicaId, faixa.titulo(), tags);
                                    jdbc.update("UPDATE musica SET genero_id=? WHERE id=?", sugestao.sugestao().id(), musicaId);
                                } catch (CatalogoIaException e) { erro(id, faixa.titulo(), "Genero mantido sem classificacao: " + e.getMessage()); }
                            }
                            var link = links.get(faixa.idExterno());
                            if (link != null) {
                                fontes.salvar(musicaId, link);
                                link.avisos().forEach(aviso -> erro(id, faixa.titulo(), aviso));
                            }
                            connection.releaseSavepoint(savepoint);
                            return true;
                        } catch (Exception e) {
                            connection.rollback(savepoint); connection.releaseSavepoint(savepoint);
                            erro(id, faixa.titulo(), "Nao foi possivel cadastrar a faixa. Confira seus metadados.");
                            return false;
                        }
                    }));
                    if (criada) criadas++;
                }
                jdbc.update("UPDATE importacao SET faixas_criadas=faixas_criadas+?,faixas_ignoradas=faixas_ignoradas+? WHERE id=?", criadas, ignoradas, id);
                jdbc.update("UPDATE importacao_item SET status='CONCLUIDA' WHERE importacao_id=? AND id_externo_album=?", id, albumId);
                concluirPasso(id);
                return buscar(id);
            });
        } catch (Exception e) { return falharItem(id, albumId, "Nao foi possivel importar o album. Confira os metadados e tente uma nova importacao."); }
    }
    public Progresso buscar(long id) {
        var resultados = jdbc.query("SELECT * FROM importacao WHERE id=?", (rs, n) -> new Progresso(rs.getLong("id"), rs.getString("status"),
                rs.getInt("total_albuns"), rs.getInt("albuns_processados"), rs.getInt("faixas_criadas"), rs.getInt("faixas_ignoradas"), List.of()), id);
        if (resultados.isEmpty()) throw new CatalogoIaException(404, "IMPORTACAO_NAO_ENCONTRADA", "Importacao nao encontrada.");
        var p = resultados.getFirst();
        var erros = jdbc.query("SELECT item,mensagem FROM importacao_erro WHERE importacao_id=? ORDER BY id", (rs, n) -> new Erro(rs.getString(1), rs.getString(2)), id);
        return new Progresso(p.id(), p.status(), p.totalAlbuns(), p.albunsProcessados(), p.faixasCriadas(), p.faixasIgnoradas(), erros);
    }
    public Progresso cancelar(long id) {
        return tx.execute(s -> {
            lock(); var p = buscar(id);
            if (!terminal(p.status())) {
                jdbc.update("UPDATE importacao SET status='CANCELADA',atualizado_em=CURRENT_TIMESTAMP WHERE id=?", id);
                jdbc.update("UPDATE importacao_item SET status='CANCELADA' WHERE importacao_id=? AND status='PENDENTE'", id);
            }
            return buscar(id);
        });
    }
    private Progresso falharItem(long id, String album, String mensagem) {
        return tx.execute(s -> {
            lock();
            if (terminal(buscar(id).status()) || !pendente(id, album)) return buscar(id);
            erro(id, album, mensagem);
            jdbc.update("UPDATE importacao_item SET status='FALHOU',mensagem=? WHERE importacao_id=? AND id_externo_album=?", mensagem, id, album);
            concluirPasso(id); return buscar(id);
        });
    }
    private void concluirPasso(long id) {
        int pendentes = jdbc.queryForObject("SELECT COUNT(*) FROM importacao_item WHERE importacao_id=? AND status='PENDENTE'", Integer.class, id);
        int erros = jdbc.queryForObject("SELECT COUNT(*) FROM importacao_erro WHERE importacao_id=?", Integer.class, id);
        int sucesso = jdbc.queryForObject("SELECT COUNT(*) FROM importacao_item WHERE importacao_id=? AND status='CONCLUIDA'", Integer.class, id);
        String status = pendentes > 0 ? "EM_ANDAMENTO" : sucesso == 0 ? "FALHOU" : erros > 0 ? "CONCLUIDA_COM_ERROS" : "CONCLUIDA";
        jdbc.update("UPDATE importacao SET albuns_processados=albuns_processados+1,status=?,atualizado_em=CURRENT_TIMESTAMP WHERE id=?", status, id);
    }
    private boolean existeFaixa(String id) { return id != null && jdbc.queryForObject("SELECT COUNT(*) FROM musica WHERE fonte_externa='MUSICBRAINZ' AND id_externo=?", Integer.class, id) > 0; }
    private boolean pendente(long id, String album) { return jdbc.queryForObject("SELECT COUNT(*) FROM importacao_item WHERE importacao_id=? AND id_externo_album=? AND status='PENDENTE'", Integer.class, id, album) > 0; }
    private void lock() { jdbc.queryForObject("SELECT id FROM catalogo_importacao_lock WHERE id=1 FOR UPDATE", Integer.class); }
    private boolean terminal(String status) { return Set.of("CONCLUIDA", "CONCLUIDA_COM_ERROS", "CANCELADA", "FALHOU").contains(status); }
    private void erro(long id, String item, String mensagem) { jdbc.update("INSERT INTO importacao_erro(importacao_id,item,mensagem) VALUES (?,?,?)", id, cortar(item, 200), cortar(mensagem, 1000)); }
    private static String cortar(String s, int max) { if (s == null || s.isBlank()) return "Faixa sem titulo"; return s.substring(0, Math.min(max, s.length())); }
    private static String validarFaixa(CatalogoExternoClient.Faixa f) {
        try { TextoCatalogo.mbid(f.idExterno()); } catch (CatalogoIaException e) { return "Identificador externo da faixa invalido."; }
        if (f.titulo() == null || f.titulo().isBlank() || f.titulo().length() > 150) return "Titulo ausente ou maior que 150 caracteres.";
        if (f.duracaoMs() == null || f.duracaoMs() <= 0) return "Duracao ausente ou invalida na fonte.";
        if (f.numero() == null || f.numero() <= 0) return "Numero da faixa invalido.";
        return null;
    }
    private void validar(Pedido p) {
        if (p == null || !Set.of("ALBUM", "ARTISTA").contains(p.tipo() == null ? "" : p.tipo()) || !"MUSICBRAINZ".equals(p.fonte()))
            throw new CatalogoIaException(400, "DADOS_INVALIDOS", "Tipo deve ser ALBUM ou ARTISTA e fonte deve ser MUSICBRAINZ.");
        TextoCatalogo.mbid(p.idExterno());
    }
}
