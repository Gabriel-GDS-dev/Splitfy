package com.example.Splitfy.ia;

import java.sql.PreparedStatement;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IaQuotaService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transacao;
    private final IaProperties properties;

    public IaQuotaService(JdbcTemplate jdbc, PlatformTransactionManager manager, IaProperties properties) {
        this.jdbc = jdbc;
        this.transacao = new TransactionTemplate(manager);
        this.properties = properties;
    }

    public long reservar(Long usuarioId, boolean admin, String recurso) {
        if (usuarioId == null || usuarioId <= 0) {
            throw new IllegalArgumentException("usuarioId deve ser positivo.");
        }
        int limite = admin ? properties.getLimiteAdmin() : properties.getLimiteUser();
        if (limite <= 0) throw IaException.limite();
        return transacao.execute(status -> {
            try {
                // The user row serializes quota reservations across application instances.
                jdbc.queryForObject("SELECT id FROM usuario WHERE id = ? FOR UPDATE", Long.class, usuarioId);
            } catch (EmptyResultDataAccessException erro) {
                throw new IaException(HttpStatus.NOT_FOUND, "USUARIO_NAO_ENCONTRADO", "Usuário não encontrado.");
            }
            Long usadas = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM ia_uso
                    WHERE usuario_id = ? AND criado_em >= CURRENT_DATE
                    """, Long.class, usuarioId);
            if (usadas != null && usadas >= limite) throw IaException.limite();

            GeneratedKeyHolder chave = new GeneratedKeyHolder();
            jdbc.update(conexao -> {
                PreparedStatement ps = conexao.prepareStatement("""
                        INSERT INTO ia_uso (usuario_id, recurso, modelo) VALUES (?, ?, ?)
                """, new String[]{"id"});
                ps.setLong(1, usuarioId);
                ps.setString(2, recurso);
                ps.setString(3, properties.getModelo());
                return ps;
            }, chave);
            return chave.getKey().longValue();
        });
    }

    public void concluir(long usoId, IaClient.Resultado resultado) {
        jdbc.update("""
                UPDATE ia_uso SET sucesso = TRUE, tokens_entrada = ?, tokens_saida = ? WHERE id = ?
                """, resultado.tokensEntrada(), resultado.tokensSaida(), usoId);
    }
}
