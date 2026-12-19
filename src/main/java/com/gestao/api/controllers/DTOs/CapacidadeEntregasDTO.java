package com.gestao.api.controllers.DTOs;

import java.util.List;

public record CapacidadeEntregasDTO(int limite, List<CapacidadeEntregaDiaDTO> dias) {}
