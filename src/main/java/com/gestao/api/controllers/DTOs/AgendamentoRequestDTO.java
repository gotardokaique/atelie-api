package com.gestao.api.controllers.DTOs;

import java.time.LocalDate;
import java.time.LocalTime;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AgendamentoRequestDTO(
        Long servicoId,
        @Valid ServicoRequestDTO novoServico,
        @Valid PessoaDTO novoCliente,
        @NotBlank @Size(max = 255) String descricao,
        @NotNull LocalDate data,
        @NotNull LocalTime horario,
        @NotNull @Min(5) @Max(1440) Integer duracaoMinutos,
        @Size(max = 1000) String observacao) {

    public AgendamentoRequestDTO(Long servicoId, ServicoRequestDTO novoServico, PessoaDTO novoCliente,
            String descricao, LocalDate data, LocalTime horario, Integer duracaoMinutos) {
        this(servicoId, novoServico, novoCliente, descricao, data, horario, duracaoMinutos, null);
    }
}
