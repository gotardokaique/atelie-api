package com.gestao.api.controllers.DTOs;

import java.math.BigDecimal;
import java.time.Instant;

import com.gestao.api.entities.Agendamento;
import com.gestao.api.entities.Pessoa;
import com.gestao.api.entities.Servico;
import com.gestao.api.enuns.StatusAgendamento;
import com.gestao.api.enuns.StatusPagamento;

public record AgendamentoDTO(Long id, Long servicoId, Long pessoaId, String pessoaNome,
        String telefone, String descricao, String servicoDescricao, Instant inicio, Instant fim,
        StatusAgendamento status, BigDecimal valor, StatusPagamento statusPagamento, String observacao) {
    public static AgendamentoDTO refactor(Agendamento a) {
        return refactor(a, a.getServico());
    }

    public static AgendamentoDTO refactor(Agendamento agendamento, Servico servico) {
        Pessoa pessoa = servico.getPessoa();

        return new AgendamentoDTO(agendamento.getId(), servico.getId(), pessoa == null ? null : pessoa.getId(),
                pessoa == null ? "Sem cliente" : pessoa.getNome(), pessoa == null ? null : pessoa.getTelefone(),
                agendamento.getDescricao(), servico.getDescricao(), agendamento.getInicio(), agendamento.getFim(),
                agendamento.getStatus(), servico.getValor(), servico.getStatusPagamento(), agendamento.getObservacao());
    }
}
