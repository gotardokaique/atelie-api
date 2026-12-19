package com.gestao.api.controllers.DTOs;

import java.math.BigDecimal;
import java.util.List;

public record AgendaPeriodoDTO(List<AgendamentoDTO> agendamentos, int quantidade,
        long aConfirmar, BigDecimal valorPrevisto, String fusoHorario) {}
