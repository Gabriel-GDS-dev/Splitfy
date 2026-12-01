package com.example.Splitfy.playlist.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "playlist")
public class Playlist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String nome;

    @Column(columnDefinition = "TEXT")
    private String descricao;

    @Column(nullable = false)
    private boolean publica = false;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "criado_em", insertable = false, updatable = false)
    private LocalDateTime criadoEm;

    @Column(name = "gerada_por_ia", nullable = false)
    private boolean geradaPorIa = false;

    @Column(name = "moderacao_status", nullable = false, length = 12)
    private String moderacaoStatus = "APROVADA";

    protected Playlist() {
    }

    public Playlist(String nome, String descricao, boolean publica, Long usuarioId) {
        this.nome = nome;
        this.descricao = descricao;
        this.publica = publica;
        this.usuarioId = usuarioId;
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getDescricao() {
        return descricao;
    }

    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    public boolean isPublica() {
        return publica;
    }

    public void setPublica(boolean publica) {
        this.publica = publica;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    public boolean isGeradaPorIa() {
        return geradaPorIa;
    }

    public void setGeradaPorIa(boolean geradaPorIa) {
        this.geradaPorIa = geradaPorIa;
    }

    public String getModeracaoStatus() {
        return moderacaoStatus;
    }

    public void setModeracaoStatus(String moderacaoStatus) {
        this.moderacaoStatus = moderacaoStatus;
    }
}
