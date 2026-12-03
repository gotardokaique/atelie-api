package com.gestao.api.controllers;

import java.time.LocalDate;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.gen.core.api.ApiResponse;
import com.gestao.api.controllers.DTOs.AgendaDisponibilidadeDTO;
import com.gestao.api.controllers.DTOs.AgendaExpedienteDTO;
import com.gestao.api.controllers.DTOs.AgendaPeriodoDTO;
import com.gestao.api.controllers.DTOs.AgendamentoDTO;
import com.gestao.api.controllers.DTOs.AgendamentoRequestDTO;
import com.gestao.api.controllers.DTOs.AgendamentoStatusRequestDTO;
import com.gestao.api.services.AgendaService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/agendamentos")
@Validated
public class AgendaController {

    private final AgendaService agendaService;

    public AgendaController(AgendaService agendaService) {
        this.agendaService = agendaService;
    }

    @GetMapping
    public ResponseEntity<AgendaPeriodoDTO> listar(@RequestParam LocalDate inicio, @RequestParam LocalDate fim) {
        return ResponseEntity.ok(agendaService.listar(inicio, fim));
    }

    @GetMapping("/expediente")
    public ResponseEntity<AgendaExpedienteDTO> expediente() {
        return ResponseEntity.ok(agendaService.expediente());
    }

    @PutMapping("/expediente")
    public ResponseEntity<ApiResponse<AgendaExpedienteDTO>> salvarExpediente(
            @Valid @RequestBody AgendaExpedienteDTO pedido) {
        AgendaExpedienteDTO expediente = agendaService.salvarExpediente(pedido);
        return ResponseEntity.ok(ApiResponse.ok(expediente, "Expediente salvo."));
    }

    @GetMapping("/disponibilidade")
    public ResponseEntity<AgendaDisponibilidadeDTO> disponibilidade(@RequestParam LocalDate data,
            @RequestParam int duracaoMinutos, @RequestParam(required = false) Long ignorarId) {
        return ResponseEntity.ok(agendaService.disponibilidade(data, duracaoMinutos, ignorarId));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<AgendamentoDTO>> criar(@Valid @RequestBody AgendamentoRequestDTO pedido) throws Exception {
        AgendamentoDTO agendamento = agendaService.criar(pedido);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(agendamento, "Agendamento criado."));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<AgendamentoDTO>> remarcar(@PathVariable Long id,
            @Valid @RequestBody AgendamentoRequestDTO pedido) {
        AgendamentoDTO agendamento = agendaService.remarcar(id, pedido);
        return ResponseEntity.ok(ApiResponse.ok(agendamento, "Agendamento remarcado."));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<AgendamentoDTO>> status(@PathVariable Long id,
            @Valid @RequestBody AgendamentoStatusRequestDTO pedido) {
        AgendamentoDTO agendamento = agendaService.status(id, pedido.status());
        return ResponseEntity.ok(ApiResponse.ok(agendamento, "Agendamento atualizado."));
    }
}
