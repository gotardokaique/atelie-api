package com.gestao.api.entities;

import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "agenda_expediente_faixa")
public class AgendaExpedienteFaixa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "exf_id")
    private Long id;

    @Column(name = "exf_uuid", nullable = false, unique = true, updatable = false)
    private UUID uuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exf_expediente_id", nullable = false)
    private AgendaExpediente expediente;

    @Column(name = "exf_dia_semana", nullable = false)
    private Short diaSemana;

    @Column(name = "exf_inicio", nullable = false)
    private LocalTime inicio;

    @Column(name = "exf_fim", nullable = false)
    private LocalTime fim;

    @PrePersist
    private void prePersist() {
        if (uuid == null) {
            uuid = UUID.randomUUID();
        }
    }

    public Long getId() { return id; }
    public UUID getUuid() { return uuid; }
    public AgendaExpediente getExpediente() { return expediente; }
    public void setExpediente(AgendaExpediente expediente) { this.expediente = expediente; }
    public Short getDiaSemana() { return diaSemana; }
    public void setDiaSemana(Short diaSemana) { this.diaSemana = diaSemana; }
    public LocalTime getInicio() { return inicio; }
    public void setInicio(LocalTime inicio) { this.inicio = inicio; }
    public LocalTime getFim() { return fim; }
    public void setFim(LocalTime fim) { this.fim = fim; }
}
