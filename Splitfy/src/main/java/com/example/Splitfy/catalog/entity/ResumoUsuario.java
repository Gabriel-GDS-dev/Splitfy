
package com.example.Splitfy.catalog.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "resumo_usuario",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_resumo_usuario_periodo",
                columnNames = {"usuario_id", "periodo"}
        )
)
public class ResumoUsuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(nullable = false, length = 7)
    private String periodo;

    @Column(columnDefinition = "TEXT")
    private String numeros;

    @Column(columnDefinition = "TEXT")
    private String texto;

    @Column(name = "gerado_em", nullable = false)
    private LocalDateTime geradoEm;

    public ResumoUsuario() {
    }

    public ResumoUsuario(Long usuarioId, String periodo,
                         String numeros, String texto) {
        this.usuarioId = usuarioId;
        this.periodo = periodo;
        this.numeros = numeros;
        this.texto = texto;
        this.geradoEm = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public String getPeriodo() {
        return periodo;
    }

    public String getNumeros() {
        return numeros;
    }

    public String getTexto() {
        return texto;
    }

    public LocalDateTime getGeradoEm() {
        return geradoEm;
    }

    public void setUsuarioId(Long usuarioId) {
        this.usuarioId = usuarioId;
    }

    public void setPeriodo(String periodo) {
        this.periodo = periodo;
    }

    public void setNumeros(String numeros) {
        this.numeros = numeros;
    }

    public void setTexto(String texto) {
        this.texto = texto;
    }

    public void setGeradoEm(LocalDateTime geradoEm) {
        this.geradoEm = geradoEm;
    }
}
