package com.gestao.api.controllers.DTOs;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AgendaExpedienteDTO(
        UUID uuid,
        @NotNull Integer intervaloMinutos,
        @NotBlank String fusoHorario,
        @NotNull List<@Valid AgendaExpedienteFaixaDTO> faixas) {
}
