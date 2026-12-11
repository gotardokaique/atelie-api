package com.gestao.api.controllers;

import java.util.List;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.gen.core.api.AbstractController;
import com.gen.core.db.PageResult;
import com.gen.core.db.filter.FilterQuery;
import com.gen.core.api.ApiResponse;
import com.gen.core.security.exception.BusinessException;
import com.gestao.api.controllers.DTOs.CapacidadeEntregasDTO;
import com.gestao.api.controllers.DTOs.ServicoComClienteRequestDTO;
import com.gestao.api.controllers.DTOs.ServicoComClienteResponseDTO;
import com.gestao.api.controllers.DTOs.ServicoRequestDTO;
import com.gestao.api.controllers.DTOs.ServicoResponseDTO;
import com.gestao.api.entities.Servico;
import com.gestao.api.enuns.StatusPagamento;
import com.gestao.api.enuns.StatusServico;
import com.gestao.api.services.ServicoService;
import com.gestao.api.services.WorkService;

@RestController
@RequestMapping("/api/v1/servicos")
public class ServicoController extends AbstractController {

    private final ServicoService servicoService;

    public ServicoController(ServicoService servicoService) {
        this.servicoService = servicoService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> criarServico(@RequestBody ServicoRequestDTO requestDTO) {
        servicoService.criarServico(requestDTO);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.okMessage("Serviço criado com sucesso."));
    }

    @PostMapping("/com-cliente")
    public ResponseEntity<ApiResponse<ServicoComClienteResponseDTO>> criarServicoComCliente(@RequestBody ServicoComClienteRequestDTO requestDTO) throws Exception {
        ServicoComClienteResponseDTO criado = servicoService.criarServicoComCliente(requestDTO);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(criado, "Cliente e serviço cadastrados com sucesso."));
    }

    @GetMapping("/capacidade-entregas")
    public ResponseEntity<CapacidadeEntregasDTO> capacidadeEntregas(
            @RequestParam LocalDate inicio, @RequestParam LocalDate fim) {
        return ResponseEntity.ok(servicoService.capacidadeEntregas(inicio, fim));
    }

    @GetMapping("/alertas-prazo")
    public ResponseEntity<List<ServicoResponseDTO>> getServicosProximosPrazo() {
        return ResponseEntity.ok(servicoService.getServicosProximosPrazo());
    }

    @GetMapping("/em-aberto")
    public ResponseEntity<PageResult<ServicoResponseDTO>> listarServicosEmAberto(
            FilterQuery filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(servicoService.listarServicosEmAberto(filter, page, size));
    }

    @GetMapping("/finalizados")
    public ResponseEntity<PageResult<ServicoResponseDTO>> listarServicosFinalizados(
            FilterQuery filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(servicoService.listarServicosFinalizados(filter, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ServicoResponseDTO> buscarServicoPorId(@PathVariable Long id) {
        return ResponseEntity.ok(servicoService.buscarServicoPorId(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> atualizarServicoCompleto(@PathVariable Long id, @RequestBody ServicoRequestDTO requestDTO) {
        servicoService.atualizarServicoCompleto(id, requestDTO);
        return ResponseEntity.ok(ApiResponse.okMessage("Serviço atualizado com sucesso."));
    }

    @PatchMapping("/{id}/status-servico")
    public ResponseEntity<Void> atualizarStatusServico(@PathVariable Long id, @RequestBody Map<String, String> updates) {
        String statusStr = updates.get("statusServico");
        if (statusStr == null || statusStr.isBlank()) {
            throw new BusinessException("Campo 'statusServico' é obrigatório.");
        }

        StatusServico novoStatus;
        try {
            novoStatus = StatusServico.valueOf(statusStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Valor inválido para 'statusServico': " + statusStr);
        }

        servicoService.atualizarStatusServico(id, novoStatus);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status-pagamento")
    public ResponseEntity<Void> atualizarStatusPagamento(@PathVariable Long id, @RequestBody Map<String, String> updates) {
        String statusStr = updates.get("statusPagamento");
        if (statusStr == null || statusStr.isBlank()) {
            throw new BusinessException("Campo 'statusPagamento' é obrigatório.");
        }

        StatusPagamento novoStatus;
        try {
            novoStatus = StatusPagamento.valueOf(statusStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Valor inválido para 'statusPagamento': " + statusStr);
        }

        servicoService.atualizarStatusPagamento(id, novoStatus);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletarServico(@PathVariable Long id) {
        servicoService.deletarServico(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/servico-relatorio-one")
    public ResponseEntity<byte[]> download() {
        List<Servico>  serList = servicoService.gerarRelatorio();
        WorkService work = new WorkService();


        work.setAba("Serviços")
                .setTitle("Relatório de Serviços")
                .titleUpperCase()
                .colUpperCase()
                .setColorCabecalho("bg-gray-100")
                .createCol("Nome", "Descrição", "Valor", "Data Cadastro", "Data Finalizacao");

        for (Servico serBean : serList) {
            work.createRow(serBean.getPessoa().getNome(), serBean.getDescricao(), serBean.getValor(), serBean.getDataCadastro(), serBean.getDataFinalizacao() );
        }

        work.fileName("relatorio-servicos.xlsx");
        byte[] bytes = work.getBytesXLSX();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"relatorio-servicos.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
