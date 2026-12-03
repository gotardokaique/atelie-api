package com.gestao.api.controllers.DTOs;

import java.time.LocalTime;
import java.util.List;

public record AgendaDisponibilidadeDTO(boolean configurado, String fusoHorario,
        List<Horario> horarios) {
    public record Horario(LocalTime inicio, boolean disponivel) {}
}
