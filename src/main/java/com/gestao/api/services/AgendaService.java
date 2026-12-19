package com.gestao.api.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.gen.core.db.Condicao;
import com.gen.core.db.DAOController;
import com.gen.core.db.QueryBuilder;
import com.gen.core.db.exception.NotFoundException;
import com.gen.core.security.exception.BusinessException;
import com.gestao.api.context.UserContext;
import com.gestao.api.controllers.DTOs.AgendaDisponibilidadeDTO;
import com.gestao.api.controllers.DTOs.AgendaExpedienteDTO;
import com.gestao.api.controllers.DTOs.AgendaExpedienteFaixaDTO;
import com.gestao.api.controllers.DTOs.AgendaPeriodoDTO;
import com.gestao.api.controllers.DTOs.AgendamentoDTO;
import com.gestao.api.controllers.DTOs.AgendamentoRequestDTO;
import com.gestao.api.controllers.DTOs.ServicoRequestDTO;
import com.gestao.api.entities.AgendaExpediente;
import com.gestao.api.entities.AgendaExpedienteFaixa;
import com.gestao.api.entities.Agendamento;
import com.gestao.api.entities.Configuracao;
import com.gestao.api.entities.Servico;
import com.gestao.api.entities.Usuario;
import com.gestao.api.enuns.StatusAgendamento;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@Service
public class AgendaService {

    private final DAOController daoController;
    private final ServicoService servicoService;
    private final PessoaService pessoaService;
    private final Clock clock;

    @PersistenceContext
    private EntityManager entityManager;

    public AgendaService(DAOController daoController, ServicoService servicoService,
            PessoaService pessoaService, Clock clock) {
        this.daoController = daoController;
        this.servicoService = servicoService;
        this.pessoaService = pessoaService;
        this.clock = clock;
    }

    // ===================== LISTAR =====================

    @Transactional(readOnly = true)
    public AgendaPeriodoDTO listar(LocalDate inicio, LocalDate fim) {
        validarConsultaPeriodo(inicio, fim);

        ZoneId fuso = buscarFusoHorario();
        List<Agendamento> agendamentos = buscarAgendamentos(
                inicio.atStartOfDay(fuso).toInstant(), fim.atStartOfDay(fuso).toInstant());
        Map<Long, Servico> servicos = buscarDadosServicos(agendamentos);
        List<AgendamentoDTO> eventos = new ArrayList<>();
        Set<Long> servicosSomados = new HashSet<>();
        BigDecimal valorPrevisto = BigDecimal.ZERO;
        int quantidade = 0;
        long aConfirmar = 0;

        for (Agendamento agendamento : agendamentos) {
            Servico servico = servicos.get(agendamento.getServico().getId());
            eventos.add(AgendamentoDTO.refactor(agendamento, servico));

            if (agendamento.getStatus() == StatusAgendamento.CANCELADO) {
                continue;
            }

            quantidade++;
            if (agendamento.getStatus() == StatusAgendamento.A_CONFIRMAR) {
                aConfirmar++;
            }
            if (servicosSomados.add(servico.getId()) && servico.getValor() != null) {
                valorPrevisto = valorPrevisto.add(servico.getValor());
            }
        }

        return new AgendaPeriodoDTO(eventos, quantidade, aConfirmar, valorPrevisto, fuso.getId());
    }

    @Transactional(readOnly = true)
    public AgendaExpedienteDTO expediente() {
        AgendaExpediente expediente = buscarExpediente();
        ZoneId fuso = buscarFusoHorario();
        List<AgendaExpedienteFaixaDTO> faixas = new ArrayList<>();

        if (expediente == null) {
            return new AgendaExpedienteDTO(null, 30, fuso.getId(), faixas);
        }

        List<AgendaExpedienteFaixa> horarios = buscarFaixas(expediente);
        for (AgendaExpedienteFaixa faixa : horarios) {
            faixas.add(AgendaExpedienteFaixaDTO.refactor(faixa));
        }

        return new AgendaExpedienteDTO(expediente.getUuid(), expediente.getIntervaloMinutos(), fuso.getId(), faixas);
    }

    // ===================== EXPEDIENTE =====================

    @Transactional
    public AgendaExpedienteDTO salvarExpediente(AgendaExpedienteDTO pedido) {
        Usuario usuario = bloquearUsuario();
        ZoneId fuso = validarExpediente(pedido);
        AgendaExpediente expediente = buscarExpediente();
        validarUuidExpediente(expediente, pedido.uuid());

        if (expediente == null) {
            expediente = new AgendaExpediente();
            expediente.setUsuario(usuario);
        }
        expediente.setIntervaloMinutos(pedido.intervaloMinutos());
        expediente = salvar(expediente);

        List<AgendaExpedienteFaixa> atuais = buscarFaixas(expediente);
        Map<UUID, AgendaExpedienteFaixa> porUuid = new HashMap<>();
        Set<UUID> mantidas = new HashSet<>();

        for (AgendaExpedienteFaixa atual : atuais) {
            porUuid.put(atual.getUuid(), atual);
        }
        for (AgendaExpedienteFaixaDTO faixa : pedido.faixas()) {
            if (faixa.uuid() != null && porUuid.containsKey(faixa.uuid()) == false) {
                throw new NotFoundException("Faixa de expediente não encontrada.");
            }
            if (faixa.uuid() != null) {
                mantidas.add(faixa.uuid());
            }
        }
        for (AgendaExpedienteFaixa atual : atuais) {
            if (mantidas.contains(atual.getUuid()) == false) {
                daoController.delete(atual);
            }
        }
        for (AgendaExpedienteFaixaDTO faixa : pedido.faixas()) {
            AgendaExpedienteFaixa entidade = porUuid.get(faixa.uuid());
            if (entidade == null) {
                entidade = new AgendaExpedienteFaixa();
                entidade.setExpediente(expediente);
            }
            entidade.setDiaSemana(faixa.diaSemana());
            entidade.setInicio(faixa.inicio());
            entidade.setFim(faixa.fim());
            salvar(entidade);
        }

        salvarFusoHorario(usuario, fuso);

        return expediente();
    }

    // ===================== DISPONIBILIDADE =====================

    @Transactional(readOnly = true)
    public AgendaDisponibilidadeDTO disponibilidade(LocalDate data, int duracaoMinutos, Long ignorarId) {
        validarDuracao(duracaoMinutos);
        if (data == null) {
            throw new BusinessException("Informe a data do atendimento.");
        }
        if (ignorarId != null) {
            buscarAgendamentoPorId(ignorarId);
        }

        ZoneId fuso = buscarFusoHorario();
        AgendaExpediente expediente = buscarExpediente();
        List<AgendaDisponibilidadeDTO.Horario> horarios = new ArrayList<>();
        if (expediente == null) {
            return new AgendaDisponibilidadeDTO(false, fuso.getId(), horarios);
        }

        List<AgendaExpedienteFaixa> faixas = buscarFaixasDoDia(expediente, data);
        if (faixas.isEmpty()) {
            return new AgendaDisponibilidadeDTO(false, fuso.getId(), horarios);
        }

        List<Agendamento> agendamentos = buscarAgendamentos(
                data.atStartOfDay(fuso).toInstant(), data.plusDays(1).atStartOfDay(fuso).toInstant());
        for (AgendaExpedienteFaixa faixa : faixas) {
            int abertura = faixa.getInicio().toSecondOfDay() / 60;
            int fechamento = faixa.getFim().toSecondOfDay() / 60;

            for (int minuto = abertura; minuto + duracaoMinutos <= fechamento;
                    minuto += expediente.getIntervaloMinutos()) {
                LocalTime horario = LocalTime.of(minuto / 60, minuto % 60);
                LocalDateTime dataHorario = data.atTime(horario);
                List<ZoneOffset> offsets = fuso.getRules().getValidOffsets(dataHorario);
                if (offsets.size() != 1) {
                    continue;
                }

                Instant inicio = dataHorario.toInstant(offsets.get(0));
                Instant fim = inicio.plusSeconds(duracaoMinutos * 60L);
                boolean livre = horarioCabeNaFaixa(data, inicio, fim, faixa, fuso);

                if (livre) {
                    livre = horarioEstaLivre(agendamentos, ignorarId, inicio, fim);
                }

                horarios.add(new AgendaDisponibilidadeDTO.Horario(horario, livre));
            }
        }

        return new AgendaDisponibilidadeDTO(true, fuso.getId(), horarios);
    }

    // ===================== CRIAR =====================

    @Transactional(rollbackFor = Exception.class)
    public AgendamentoDTO criar(AgendamentoRequestDTO pedido) throws Exception {
        bloquearUsuario();
        validarOrigemServico(pedido);

        PeriodoAgendamento periodo = validarPeriodo(pedido, null);
        Servico servico = resolverServico(pedido);
        Agendamento agendamento = new Agendamento();
        agendamento.setServico(servico);
        agendamento.setCriadoEm(clock.instant());
        aplicarPeriodo(agendamento, pedido, periodo);

        Agendamento salvo = salvar(agendamento);
        return AgendamentoDTO.refactor(salvo, servico);
    }

    // ===================== REMARCAR =====================

    @Transactional
    public AgendamentoDTO remarcar(Long id, AgendamentoRequestDTO pedido) {
        bloquearUsuario();
        Agendamento agendamento = buscarAgendamentoPorId(id);
        validarAgendamentoEditavel(agendamento);
        validarPedidoRemarcacao(agendamento, pedido);

        PeriodoAgendamento periodo = validarPeriodo(pedido, id);
        aplicarPeriodo(agendamento, pedido, periodo);

        Agendamento salvo = salvar(agendamento);
        Servico servico = buscarServicoPorId(salvo.getServico().getId());
        return AgendamentoDTO.refactor(salvo, servico);
    }

    // ===================== STATUS =====================

    @Transactional
    public AgendamentoDTO status(Long id, StatusAgendamento status) {
        bloquearUsuario();
        Agendamento agendamento = buscarAgendamentoPorId(id);
        if (status == null) {
            throw new BusinessException("Informe o status do agendamento.");
        }

        Servico servico = buscarServicoPorId(agendamento.getServico().getId());
        if (agendamento.getStatus() == status) {
            return AgendamentoDTO.refactor(agendamento, servico);
        }

        validarAgendamentoEditavel(agendamento);
        if (status == StatusAgendamento.A_CONFIRMAR) {
            throw new BusinessException("Transição de status inválida.");
        }

        agendamento.setStatus(status);
        agendamento.setAtualizadoEm(clock.instant());

        Agendamento salvo = salvar(agendamento);
        return AgendamentoDTO.refactor(salvo, servico);
    }

    // ===================== VALIDAÇÕES =====================

    private void validarConsultaPeriodo(LocalDate inicio, LocalDate fim) {
        if (inicio == null || fim == null) {
            throw new BusinessException("Informe as datas inicial e final da consulta.");
        }
        if (fim.isAfter(inicio) == false || fim.isAfter(inicio.plusDays(62))) {
            throw new BusinessException("Informe um período válido de até 62 dias (fim exclusivo).");
        }
    }

    private ZoneId validarExpediente(AgendaExpedienteDTO pedido) {
        if (pedido == null || pedido.faixas() == null) {
            throw new BusinessException("Informe a configuração e as faixas de expediente.");
        }
        if (pedido.intervaloMinutos() == null
                || List.of(15, 20, 30, 45, 60).contains(pedido.intervaloMinutos()) == false) {
            throw new BusinessException("O passo entre horários deve ser 15, 20, 30, 45 ou 60 minutos.");
        }
        if (pedido.fusoHorario() == null || pedido.fusoHorario().isBlank()) {
            throw new BusinessException("Informe um fuso horário válido para a conta.");
        }

        Set<UUID> identificadores = new HashSet<>();
        for (AgendaExpedienteFaixaDTO faixa : pedido.faixas()) {
            if (faixa == null || faixa.diaSemana() == null || faixa.diaSemana() < 1 || faixa.diaSemana() > 7) {
                throw new BusinessException("Informe um dia da semana válido.");
            }
            if (faixa.uuid() != null && identificadores.add(faixa.uuid()) == false) {
                throw new BusinessException("A mesma faixa de expediente não pode aparecer duas vezes.");
            }
            if (faixa.inicio() == null || faixa.fim() == null || faixa.fim().isAfter(faixa.inicio()) == false) {
                throw new BusinessException("O fim da faixa deve ser posterior ao início.");
            }
            if (possuiSegundos(faixa.inicio()) || possuiSegundos(faixa.fim())) {
                throw new BusinessException("Informe os horários das faixas em horas e minutos.");
            }
        }
        validarSobreposicaoFaixas(pedido.faixas());

        try {
            return ZoneId.of(pedido.fusoHorario().trim());
        } catch (DateTimeException exception) {
            throw new BusinessException("Informe um fuso horário válido para a conta.");
        }
    }

    private void validarSobreposicaoFaixas(List<AgendaExpedienteFaixaDTO> faixas) {
        for (int indice = 0; indice < faixas.size(); indice++) {
            AgendaExpedienteFaixaDTO atual = faixas.get(indice);
            for (int outroIndice = indice + 1; outroIndice < faixas.size(); outroIndice++) {
                AgendaExpedienteFaixaDTO outra = faixas.get(outroIndice);
                if (atual.diaSemana().equals(outra.diaSemana())
                        && atual.inicio().isBefore(outra.fim()) && atual.fim().isAfter(outra.inicio())) {
                    throw new BusinessException("As faixas de um mesmo dia não podem se sobrepor.");
                }
            }
        }
    }

    private void validarUuidExpediente(AgendaExpediente expediente, UUID uuid) {
        if (uuid == null) {
            return;
        }
        if (expediente == null || uuid.equals(expediente.getUuid()) == false) {
            throw new NotFoundException("Expediente não encontrado.");
        }
    }

    private void validarOrigemServico(AgendamentoRequestDTO pedido) {
        if (pedido == null || (pedido.servicoId() == null) == (pedido.novoServico() == null)) {
            throw new BusinessException("Selecione uma OS existente ou informe um novo serviço.");
        }
        if (pedido.servicoId() != null && pedido.novoCliente() != null) {
            throw new BusinessException("O cliente é definido pela OS selecionada.");
        }
    }

    private void validarPedidoRemarcacao(Agendamento agendamento, AgendamentoRequestDTO pedido) {
        if (pedido == null || pedido.novoServico() != null || pedido.novoCliente() != null) {
            throw new BusinessException("A remarcação mantém a OS e o cliente originais.");
        }
        if (pedido.servicoId() != null && pedido.servicoId().equals(agendamento.getServico().getId()) == false) {
            throw new BusinessException("A remarcação mantém a OS e o cliente originais.");
        }
    }

    private void validarAgendamentoEditavel(Agendamento agendamento) {
        if (agendamento.getStatus() == StatusAgendamento.CONCLUIDO
                || agendamento.getStatus() == StatusAgendamento.CANCELADO) {
            throw new BusinessException("Agendamentos concluídos ou cancelados não podem ser alterados.");
        }
    }

    private PeriodoAgendamento validarPeriodo(AgendamentoRequestDTO pedido, Long ignorarId) {
        if (pedido.descricao() == null || pedido.descricao().isBlank()
                || pedido.descricao().trim().length() > 255) {
            throw new BusinessException("Informe uma descrição de até 255 caracteres.");
        }
        if (pedido.observacao() != null && pedido.observacao().length() > 1000) {
            throw new BusinessException("A observação deve ter até 1000 caracteres.");
        }
        if (pedido.data() == null || pedido.horario() == null || pedido.duracaoMinutos() == null) {
            throw new BusinessException("Informe data, horário e duração do agendamento.");
        }

        validarDuracao(pedido.duracaoMinutos());
        if (possuiSegundos(pedido.horario())) {
            throw new BusinessException("Informe o horário em horas e minutos.");
        }

        ZoneId fuso = buscarFusoHorario();
        LocalDateTime dataHorario = pedido.data().atTime(pedido.horario());
        List<ZoneOffset> offsets = fuso.getRules().getValidOffsets(dataHorario);
        if (offsets.size() != 1) {
            throw new BusinessException("Horário ambíguo ou inexistente no fuso configurado.");
        }

        Instant inicio = dataHorario.toInstant(offsets.get(0));
        Instant fim = inicio.plusSeconds(pedido.duracaoMinutos() * 60L);
        if (inicio.isBefore(clock.instant())) {
            throw new BusinessException("O agendamento não pode começar no passado.");
        }

        AgendaExpediente expediente = buscarExpediente();
        if (expediente == null) {
            throw new BusinessException("Configure o expediente para este dia antes de agendar.");
        }
        List<AgendaExpedienteFaixa> faixas = buscarFaixasDoDia(expediente, pedido.data());
        if (faixas.isEmpty()) {
            throw new BusinessException("Configure o expediente para este dia antes de agendar.");
        }

        boolean cabeEmUmaFaixa = false;
        for (AgendaExpedienteFaixa faixa : faixas) {
            if (horarioCabeNaFaixa(pedido.data(), inicio, fim, faixa, fuso)) {
                cabeEmUmaFaixa = true;
                break;
            }
        }
        if (cabeEmUmaFaixa == false) {
            throw new BusinessException("O atendimento deve caber integralmente em uma faixa de expediente.");
        }

        validarConflitoHorario(inicio, fim, ignorarId);
        return new PeriodoAgendamento(inicio, fim);
    }

    private void validarConflitoHorario(Instant inicio, Instant fim, Long ignorarId) {
        QueryBuilder consulta = daoController
                .select()
                .from(Agendamento.class)
                .join("servico")
                .where("servico.usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("status", Condicao.NOT_EQUAL, StatusAgendamento.CANCELADO)
                .where("inicio", Condicao.LESS_THAN, fim)
                .where("fim", Condicao.GREATER_THAN, inicio);

        if (ignorarId != null) {
            consulta.where("id", Condicao.NOT_EQUAL, ignorarId);
        }

        List<Agendamento> conflitos = consulta.limit(1).list();
        if (conflitos.isEmpty() == false) {
            throw new BusinessException("Este horário já está ocupado. Escolha outro horário.");
        }
    }

    private void validarDuracao(int minutos) {
        if (minutos < 5 || minutos > 1440) {
            throw new BusinessException("A duração deve ser de 5 a 1440 minutos.");
        }
    }

    private boolean possuiSegundos(LocalTime horario) {
        return horario.getSecond() != 0 || horario.getNano() != 0;
    }

    private boolean horarioCabeNaFaixa(LocalDate data, Instant inicio, Instant fim,
            AgendaExpedienteFaixa faixa, ZoneId fuso) {
        if (inicio.isBefore(clock.instant())) {
            return false;
        }
        if (inicio.atZone(fuso).toLocalTime().isBefore(faixa.getInicio())) {
            return false;
        }
        if (fim.atZone(fuso).toLocalDate().equals(data) == false) {
            return false;
        }
        return fim.atZone(fuso).toLocalTime().isAfter(faixa.getFim()) == false;
    }

    private boolean horarioEstaLivre(List<Agendamento> agendamentos, Long ignorarId, Instant inicio, Instant fim) {
        for (Agendamento agendamento : agendamentos) {
            if (Objects.equals(agendamento.getId(), ignorarId)
                    || agendamento.getStatus() == StatusAgendamento.CANCELADO) {
                continue;
            }
            if (sobrepoe(agendamento.getInicio(), agendamento.getFim(), inicio, fim)) {
                return false;
            }
        }
        return true;
    }

    public static boolean sobrepoe(Instant inicioExistente, Instant fimExistente,
            Instant inicioNovo, Instant fimNovo) {
        return inicioExistente.isBefore(fimNovo) && fimExistente.isAfter(inicioNovo);
    }

    // ===================== BUSCAS =====================

    private Usuario bloquearUsuario() {
        Usuario usuario = daoController
                .select()
                .from(Usuario.class)
                .id(UserContext.getIdUsuario());

        entityManager.lock(usuario, LockModeType.PESSIMISTIC_WRITE);
        return usuario;
    }

    private ZoneId buscarFusoHorario() {
        List<Configuracao> configuracoes = daoController
                .select("fusoHorario")
                .from(Configuracao.class)
                .join("usuario")
                .where("usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .limit(1)
                .list();

        String fuso = "America/Sao_Paulo";
        if (configuracoes.isEmpty() == false) {
            fuso = configuracoes.get(0).getFusoHorario();
        }

        try {
            return ZoneId.of(fuso);
        } catch (DateTimeException | NullPointerException exception) {
            throw new BusinessException("Configure um fuso horário IANA válido nas preferências.");
        }
    }

    private AgendaExpediente buscarExpediente() {
        List<AgendaExpediente> expedientes = daoController
                .select()
                .from(AgendaExpediente.class)
                .join("usuario")
                .where("usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .limit(1)
                .list();

        if (expedientes.isEmpty()) {
            return null;
        }
        return expedientes.get(0);
    }

    private List<AgendaExpedienteFaixa> buscarFaixas(AgendaExpediente expediente) {
        return daoController
                .select()
                .from(AgendaExpedienteFaixa.class)
                .join("expediente")
                .where("expediente.usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("expediente.id", Condicao.EQUAL, expediente.getId())
                .orderBy("diaSemana", true)
                .orderBy("inicio", true)
                .list();
    }

    private List<AgendaExpedienteFaixa> buscarFaixasDoDia(AgendaExpediente expediente, LocalDate data) {
        return daoController
                .select()
                .from(AgendaExpedienteFaixa.class)
                .join("expediente")
                .where("expediente.usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("expediente.id", Condicao.EQUAL, expediente.getId())
                .where("diaSemana", Condicao.EQUAL, (short) data.getDayOfWeek().getValue())
                .orderBy("inicio", true)
                .list();
    }

    private List<Agendamento> buscarAgendamentos(Instant inicio, Instant fim) {
        return daoController
                .select()
                .from(Agendamento.class)
                .join("servico")
                .where("servico.usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("inicio", Condicao.LESS_THAN, fim)
                .where("fim", Condicao.GREATER_THAN, inicio)
                .orderBy("inicio", true)
                .orderBy("id", true)
                .list();
    }

    private Agendamento buscarAgendamentoPorId(Long id) {
        List<Agendamento> agendamentos = daoController
                .select()
                .from(Agendamento.class)
                .join("servico")
                .where("servico.usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("id", Condicao.EQUAL, id)
                .limit(1)
                .list();

        if (agendamentos.isEmpty()) {
            throw new NotFoundException("Agendamento não encontrado.");
        }
        return agendamentos.get(0);
    }

    private Servico buscarServicoPorId(Long id) {
        List<Servico> servicos = daoController
                .select()
                .from(Servico.class)
                .join("usuario")
                .leftJoin("pessoa")
                .where("usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("id", Condicao.EQUAL, id)
                .limit(1)
                .list();

        if (servicos.isEmpty()) {
            throw new NotFoundException("Serviço não encontrado.");
        }
        return servicos.get(0);
    }

    /** A projeção traz OS e cliente em lote, sem inicializar um proxy por evento. */
    private Map<Long, Servico> buscarDadosServicos(List<Agendamento> agendamentos) {
        Set<Long> ids = new HashSet<>();
        for (Agendamento agendamento : agendamentos) {
            ids.add(agendamento.getServico().getId());
        }

        Map<Long, Servico> porId = new HashMap<>();
        if (ids.isEmpty()) {
            return porId;
        }

        List<Servico> servicos = daoController
                .select("id", "descricao", "valor", "statusPagamento", "pessoa")
                .from(Servico.class)
                .join("usuario")
                .leftJoin("pessoa")
                .where("usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .where("id", Condicao.IN, ids.toArray())
                .list();

        for (Servico servico : servicos) {
            porId.put(servico.getId(), servico);
        }
        return porId;
    }

    private Servico resolverServico(AgendamentoRequestDTO pedido) throws Exception {
        if (pedido.servicoId() != null) {
            Servico servico = buscarServicoPorId(pedido.servicoId());
            if (servico.getPessoa() == null) {
                throw new BusinessException("Vincule um cliente à OS antes de agendar.");
            }
            return servico;
        }

        ServicoRequestDTO novoServico = pedido.novoServico();
        if (novoServico.produtoId() != null || Boolean.TRUE.equals(novoServico.geraDespesa())) {
            throw new BusinessException("Crie serviços com produto pelo fluxo existente e selecione a OS na Agenda.");
        }

        Long pessoaId = novoServico.pessoaId();
        if (pedido.novoCliente() != null) {
            if (pessoaId != null) {
                throw new BusinessException("Selecione um cliente ou cadastre um novo.");
            }
            pessoaId = pessoaService.criarPessoaEntity(pedido.novoCliente()).getId();
        }

        ServicoRequestDTO servicoRequest = new ServicoRequestDTO(pessoaId, novoServico.descricao(),
                novoServico.dataEntregaPrevista(), novoServico.valor(), novoServico.urgente(), null, false);
        return servicoService.criarServicoParaAgenda(servicoRequest);
    }

    private void aplicarPeriodo(Agendamento agendamento, AgendamentoRequestDTO pedido, PeriodoAgendamento periodo) {
        agendamento.setDescricao(pedido.descricao().trim());
        String observacao = pedido.observacao();
        if (observacao != null) {
            observacao = observacao.trim();
            if (observacao.isEmpty()) {
                observacao = null;
            }
        }
        agendamento.setObservacao(observacao);
        agendamento.setInicio(periodo.inicio());
        agendamento.setFim(periodo.fim());
        agendamento.setAtualizadoEm(clock.instant());
    }

    private void salvarFusoHorario(Usuario usuario, ZoneId fuso) {
        List<Configuracao> configuracoes = daoController
                .select()
                .from(Configuracao.class)
                .join("usuario")
                .where("usuario.id", Condicao.EQUAL, UserContext.getIdUsuario())
                .limit(1)
                .list();

        Configuracao configuracao;
        if (configuracoes.isEmpty()) {
            configuracao = new Configuracao();
            configuracao.setUsuario(usuario);
        } else {
            configuracao = configuracoes.get(0);
        }
        configuracao.setFusoHorario(fuso.getId());
        salvar(configuracao);
    }

    private record PeriodoAgendamento(Instant inicio, Instant fim) {
    }

    // ===================== SALVAR =====================

    private Agendamento salvar(Agendamento agendamento) {
        if (agendamento.getId() != null) {
            return daoController.update(agendamento);
        }
        return daoController.insert(agendamento);
    }

    private AgendaExpediente salvar(AgendaExpediente expediente) {
        if (expediente.getId() != null) {
            return daoController.update(expediente);
        }
        return daoController.insert(expediente);
    }

    private AgendaExpedienteFaixa salvar(AgendaExpedienteFaixa faixa) {
        if (faixa.getId() != null) {
            return daoController.update(faixa);
        }
        return daoController.insert(faixa);
    }

    private Configuracao salvar(Configuracao configuracao) {
        if (configuracao.getId() != null) {
            return daoController.update(configuracao);
        }
        return daoController.insert(configuracao);
    }
}
