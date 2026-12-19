package com.gestao.api.controllers.DTOs;

import com.gestao.api.enuns.StatusAgendamento;

import jakarta.validation.constraints.NotNull;

public record AgendamentoStatusRequestDTO(@NotNull StatusAgendamento status) {
}
