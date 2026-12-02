package com.gestao.api.controllers.DTOs;

import java.time.LocalDate;

public record CapacidadeEntregaDiaDTO(LocalDate data, long quantidade) {}
