package com.gestao.api.controllers.DTOs;

import java.time.LocalTime;
import java.util.UUID;

import com.gestao.api.entities.AgendaExpedienteFaixa;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record AgendaExpedienteFaixaDTO(
        UUID uuid,
        @NotNull @Min(1) @Max(7) Short diaSemana,
        @NotNull LocalTime inicio,
        @NotNull LocalTime fim) {

    public static AgendaExpedienteFaixaDTO refactor(AgendaExpedienteFaixa faixa) {
        return new AgendaExpedienteFaixaDTO(faixa.getUuid(), faixa.getDiaSemana(), faixa.getInicio(), faixa.getFim());
    }
}
