package com.gestao.api.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.gen.core.db.Condicao;
import com.gen.core.db.DAOController;
import com.gen.core.db.TransactionDB;
import com.gen.core.db.filter.FilterQuery;
import com.gestao.api.config.TimeConfig;
import com.gestao.api.controllers.DTOs.DashboardStatsDTO;
import com.gestao.api.controllers.DTOs.FaturamentoServicoPeriodoDTO;
import com.gestao.api.controllers.DTOs.ResumoFinanceiroDTO;
import com.gestao.api.controllers.DTOs.ServicosPorMesDTO;
import com.gestao.api.entities.Atelie;
import com.gestao.api.entities.Pessoa;
import com.gestao.api.entities.Produto;
import com.gestao.api.entities.Servico;
import com.gestao.api.entities.Usuario;
import com.gestao.api.enuns.StatusPagamento;
import com.gestao.api.enuns.StatusServico;

import jakarta.persistence.EntityManager;

class ConsultasPerformancePostgresTest {

    // Em Porto Velho ainda é 31/12, embora em UTC já seja 01/01.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T02:30:00Z"), TimeConfig.RONDONIA_ZONE);
    private static final LocalDate HOJE = LocalDate.now(CLOCK);
    private static final YearMonth MES_CLIENTES = YearMonth.now();
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM");
    private static final String SCHEMA = "consultas_" + UUID.randomUUID().toString().replace("-", "");
    private static final String URL = System.getenv("ATELIE_TEST_PG_URL");
    private static final String USER = System.getenv().getOrDefault("ATELIE_TEST_PG_USER", "postgres");
    private static final String PASSWORD = System.getenv().getOrDefault("ATELIE_TEST_PG_PASSWORD", "");

    private static SessionFactory factory;
    private static Usuario titular;
    private static Usuario outroAtelie;
    private static Usuario semRegistros;
    private static Long clienteTitularId;

    private EntityManager em;
    private DAOController dao;
    private ServicoService servicos;

    @BeforeAll
    static void iniciarBanco() {
        assumeTrue(URL != null && !URL.isBlank(), "Configure ATELIE_TEST_PG_URL para um PostgreSQL 16 isolado");

        factory = new Configuration()
                .addAnnotatedClass(Atelie.class)
                .addAnnotatedClass(Usuario.class)
                .addAnnotatedClass(Pessoa.class)
                .addAnnotatedClass(Produto.class)
                .addAnnotatedClass(Servico.class)
                .setProperty("hibernate.connection.url", URL)
                .setProperty("hibernate.connection.username", USER)
                .setProperty("hibernate.connection.password", PASSWORD)
                .setProperty("hibernate.default_schema", SCHEMA)
                .setProperty("hibernate.hbm2ddl.auto", "create-only")
                .setProperty("jakarta.persistence.create-database-schemas", "true")
                .setProperty("hibernate.hbm2ddl.halt_on_error", "true")
                .setProperty("hibernate.generate_statistics", "true")
                .buildSessionFactory();

        factory.inTransaction(session -> {
            titular = criarAtelie(session, "titular");
            outroAtelie = criarAtelie(session, "outro");
            semRegistros = criarAtelie(session, "vazio");
            Pessoa cliente = criarPessoa(session, titular, "Cliente titular", HOJE);
            clienteTitularId = cliente.getId();
            Pessoa outroCliente = criarPessoa(session, outroAtelie, "Outro cliente", HOJE);
            criarPessoa(session, titular, "Primeiro cadastro", MES_CLIENTES.atDay(1));
            criarPessoa(session, titular, "Último cadastro", MES_CLIENTES.atEndOfMonth());
            criarPessoa(session, titular, "Mês anterior", MES_CLIENTES.atDay(1).minusDays(1));
            criarPessoa(session, titular, "Mês seguinte", MES_CLIENTES.atEndOfMonth().plusDays(1));
            criarPessoa(session, outroAtelie, "Cadastro de outro ateliê", MES_CLIENTES.atDay(1));

            criarServico(session, titular, cliente, "2025-06-30T23:59:59.999999", "9.99", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-07-01T00:00:00", "10.10", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-09-24T23:59:59.999999", "2.00", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-09-25T00:00:00", "2.30", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-10-02T12:00:00", null, StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-11-26T23:59:59.999999", "3.40", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-11-27T00:00:00", "4.50", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-04T00:00:00", "5.60", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-24T23:59:59.999999", "3.00", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-25T00:00:00", "7.42", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-29T07:00:00", "2.00", StatusServico.EM_ANDAMENTO, StatusPagamento.PENDENTE);
            criarServico(session, titular, null, "2025-12-30T07:00:00", "6.00", StatusServico.URGENTE, StatusPagamento.PENDENTE);
            criarServico(session, titular, null, "2025-12-31T23:59:59.999999", null, StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-31T00:00:00", "0.00", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2025-12-31T04:00:00", "99.90", StatusServico.FINALIZADO, StatusPagamento.PENDENTE);
            criarServico(session, titular, cliente, "2025-12-31T07:00:00", "30.00", StatusServico.PENDENTE, StatusPagamento.PAGO);
            criarServico(session, titular, cliente, "2026-01-01T00:00:00", "29.90", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, outroAtelie, outroCliente, "2025-12-31T04:00:00", "999.99", StatusServico.FINALIZADO, StatusPagamento.PAGO);
            criarServico(session, outroAtelie, outroCliente, "2025-12-30T11:00:00", "20.00", StatusServico.PENDENTE, StatusPagamento.PENDENTE);
        });
    }

    @AfterAll
    static void fecharBanco() throws SQLException {
        if (URL != null && !URL.isBlank()) {
            if (factory != null) {
                factory.close();
            }
            try (var connection = DriverManager.getConnection(URL, USER, PASSWORD);
                 var statement = connection.createStatement()) {
                statement.execute("drop schema if exists " + SCHEMA + " cascade");
            }
        }
    }

    @BeforeEach
    void prepararServicos() {
        em = factory.createEntityManager();
        em.getTransaction().begin();
        TransactionDB db = new TransactionDB();
        ReflectionTestUtils.setField(db, "entityManager", em);
        dao = new DAOController(db);
        servicos = servicoService(CLOCK);
    }

    @AfterEach
    void terminarRequisicao() {
        SecurityContextHolder.clearContext();
        em.getTransaction().rollback();
        em.close();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1m", "3m", "6m", "1M", "intervalo desconhecido"})
    void faturamentoEquivaleAoAgrupamentoEmJava(String range) {
        for (Usuario dono : List.of(titular, outroAtelie, semRegistros)) {
            autenticar(dono);
            List<FaturamentoServicoPeriodoDTO> esperado = faturamentoAnterior(dono, range, HOJE);
            assertThat(servicos.getFaturamentoServicosPorPeriodo(range)).isEqualTo(esperado);
        }
    }

    @Test
    void mensalIncluiRestanteDoMesEnquantoIntervalosDiariosTerminamHoje() {
        Clock antesDaVirada = Clock.fixed(Instant.parse("2025-12-29T02:30:00Z"), TimeConfig.RONDONIA_ZONE);
        ServicoService consulta = servicoService(antesDaVirada);
        autenticar(titular);
        for (String intervalo : List.of("1m", "3m", "6m")) {
            assertThat(consulta.getFaturamentoServicosPorPeriodo(intervalo))
                    .isEqualTo(faturamentoAnterior(titular, intervalo, LocalDate.now(antesDaVirada)));
        }
    }

    @Test
    void servicosPorMesEquivalemAContagemEmJava() {
        YearMonth mesInicial = YearMonth.from(HOJE).minusMonths(5);
        for (Usuario dono : List.of(titular, outroAtelie, semRegistros)) {
            autenticar(dono);
            List<Servico> registros = servicosAnteriores(dono);
            List<ServicosPorMesDTO> esperado = IntStream.range(0, 6).mapToObj(i -> {
                YearMonth mes = mesInicial.plusMonths(i);
                long quantidade = registros.stream()
                        .filter(s -> YearMonth.from(s.getDataCadastro()).equals(mes))
                        .count();
                return new ServicosPorMesDTO(mes.format(MES), quantidade);
            }).toList();
            assertThat(servicos.getServicosCriadosUltimos6MesesAgrupado()).isEqualTo(esperado);
        }
    }

    @Test
    void graficosExecutamUmSqlCadaSemCarregarEntidades() {
        autenticar(titular);
        var estatisticas = factory.getStatistics();
        estatisticas.clear();
        servicos.getServicosCriadosUltimos6MesesAgrupado();
        servicos.getFaturamentoServicosPorPeriodo("6m");
        servicos.getFaturamentoServicosPorPeriodo("1m");
        servicos.getFaturamentoServicosPorPeriodo("3m");
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(4);
        assertThat(estatisticas.getEntityLoadCount()).isZero();
    }

    @Test
    void filaPreservaPaginacaoEContagemComFiltros() {
        autenticar(titular);
        var primeira = servicos.listarServicosEmAberto(null, 0, 1);
        var segunda = servicos.listarServicosEmAberto(null, 1, 1);
        var ultima = servicos.listarServicosEmAberto(null, 2, 1);
        var fora = servicos.listarServicosEmAberto(null, 3, 1);
        assertThat(primeira.getContent()).singleElement().satisfies(s -> {
            assertThat(s.statusServico()).isEqualTo(StatusServico.URGENTE);
            assertThat(s.pessoaId()).isNull();
        });
        assertThat(segunda.getContent()).singleElement()
                .satisfies(s -> assertThat(s.statusServico()).isEqualTo(StatusServico.EM_ANDAMENTO));
        assertThat(ultima.getContent()).singleElement()
                .satisfies(s -> assertThat(s.statusServico()).isEqualTo(StatusServico.PENDENTE));
        assertThat(fora.getContent()).isEmpty();
        assertThat(List.of(primeira, segunda, ultima, fora)).allSatisfy(pagina -> {
            assertThat(pagina.getTotalElements()).isEqualTo(3);
            assertThat(pagina.getTotalPages()).isEqualTo(3);
        });

        var filtros = filtro("pessoa.id|EQUAL|" + clienteTitularId, "descricao|ILIKE|AJUSTE");
        var filtrada = servicos.listarServicosEmAberto(filtros, 1, 1);
        assertThat(filtrada.getTotalElements()).isEqualTo(2);
        assertThat(filtrada.getContent()).singleElement()
                .satisfies(s -> assertThat(s.pessoaId()).isEqualTo(clienteTitularId));
        assertThat(servicos.listarServicosEmAberto(filtro("descricao|LIKE|inexistente"), 0, 1).getTotalElements())
                .isZero();

        autenticar(outroAtelie);
        assertThat(servicos.listarServicosEmAberto(filtros, 0, 1).getTotalElements()).isZero();
        assertThat(servicos.listarServicosEmAberto(null, 0, 1).getTotalElements()).isEqualTo(1);
    }

    @Test
    void finalizadosPreservamTotalParaFiltroDePagamentoEProprietario() {
        for (Usuario dono : List.of(titular, outroAtelie, semRegistros)) {
            autenticar(dono);
            long esperado = servicosAnteriores(dono).stream()
                    .filter(s -> s.getStatusServico() == StatusServico.FINALIZADO)
                    .filter(s -> s.getStatusPagamento() == StatusPagamento.PAGO)
                    .count();
            var pagina = servicos.listarServicosFinalizados(filtro("statusPagamento|EQUAL|PAGO"), 100, 1);
            assertThat(pagina.getContent()).isEmpty();
            assertThat(pagina.getTotalElements()).isEqualTo(esperado);
        }
    }

    @Test
    void estatisticasResumoSemanalEClientesEquivalemAListagensAnteriores() {
        for (Usuario dono : List.of(titular, outroAtelie, semRegistros)) {
            autenticar(dono);
            List<Servico> registros = servicosAnteriores(dono);
            long mesPago = registros.stream().filter(s -> s.getStatusPagamento() == StatusPagamento.PAGO)
                    .filter(s -> s.getDataFinalizacao() != null)
                    .filter(s -> YearMonth.from(s.getDataFinalizacao()).equals(YearMonth.from(HOJE)))
                    .count();
            DashboardStatsDTO stats = new DashboardStatsDTO(
                    contarStatus(registros, StatusServico.PENDENTE),
                    contarStatus(registros, StatusServico.EM_ANDAMENTO),
                    contarStatus(registros, StatusServico.URGENTE), mesPago);
            assertThat(servicos.getDashboardStats()).isEqualTo(stats);

            List<Servico> semana = registros.stream()
                    .filter(s -> s.getStatusServico() == StatusServico.FINALIZADO)
                    .filter(s -> s.getStatusPagamento() == StatusPagamento.PAGO)
                    .filter(s -> !s.getDataCadastro().isBefore(HOJE.minusDays(6).atStartOfDay()))
                    .toList();
            BigDecimal valor = semana.stream().map(Servico::getValor).filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(servicos.getResumoFinanceiroUltimos7Dias())
                    .isEqualTo(new ResumoFinanceiroDTO(valor, semana.size()));

            List<Pessoa> pessoas = dao.select().from(Pessoa.class).join("usuario")
                    .where("usuario.id", Condicao.EQUAL, dono.getId())
                    .where("dataCadastro", Condicao.GREATER_OR_EQUAL, MES_CLIENTES.atDay(1))
                    .where("dataCadastro", Condicao.LESS_OR_EQUAL, MES_CLIENTES.atEndOfMonth()).list();
            assertThat(new PessoaService(dao).getQtdClientesCadastradosMesAtual()).isEqualTo(pessoas.size());
        }
    }

    @Test
    void estatisticasResumoEClientesExecutamQuatroSqlsSemCarregarEntidades() {
        autenticar(titular);
        var estatisticas = factory.getStatistics();
        estatisticas.clear();
        servicos.getDashboardStats();
        servicos.getResumoFinanceiroUltimos7Dias();
        new PessoaService(dao).getQtdClientesCadastradosMesAtual();
        assertThat(estatisticas.getPrepareStatementCount()).isEqualTo(4);
        assertThat(estatisticas.getEntityLoadCount()).isZero();
    }

    private static long contarStatus(List<Servico> servicos, StatusServico status) {
        return servicos.stream().filter(s -> s.getStatusServico() == status).count();
    }

    private static FilterQuery filtro(String... termos) {
        FilterQuery filtro = new FilterQuery();
        filtro.setF(List.of(termos));
        return filtro;
    }

    private ServicoService servicoService(Clock clock) {
        return new ServicoService(dao, clock, null, null, null, null);
    }

    private List<FaturamentoServicoPeriodoDTO> faturamentoAnterior(Usuario dono, String range, LocalDate hoje) {
        String intervalo = range == null ? "6m" : range.toLowerCase();
        int dias = switch (intervalo) {
            case "1m" -> 7;
            case "3m" -> 14;
            default -> 0;
        };
        int periodos = dias == 7 ? 5 : dias == 14 ? 7 : 6;
        LocalDate primeiroDia = dias == 0
                ? YearMonth.from(hoje).minusMonths(5).atDay(1)
                : hoje.minusDays((long) periodos * dias - 1);
        List<Servico> pagos = servicosAnteriores(dono).stream()
                .filter(s -> s.getStatusServico() == StatusServico.FINALIZADO)
                .filter(s -> s.getStatusPagamento() == StatusPagamento.PAGO)
                .toList();
        return IntStream.range(0, periodos).mapToObj(i -> {
            LocalDate inicio = dias == 0 ? primeiroDia.plusMonths(i) : primeiroDia.plusDays((long) i * dias);
            LocalDate fim = dias == 0 ? inicio.plusMonths(1) : inicio.plusDays(dias);
            List<Servico> registros = pagos.stream()
                    .filter(s -> !s.getDataCadastro().toLocalDate().isBefore(inicio))
                    .filter(s -> s.getDataCadastro().toLocalDate().isBefore(fim))
                    .toList();
            BigDecimal valor = registros.stream().map(Servico::getValor).filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new FaturamentoServicoPeriodoDTO(inicio.format(dias == 0 ? MES : DIA), valor, (long) registros.size());
        }).toList();
    }

    private List<Servico> servicosAnteriores(Usuario dono) {
        return dao.select().from(Servico.class).join("usuario")
                .where("usuario.id", Condicao.EQUAL, dono.getId()).list();
    }

    private static void autenticar(Usuario usuario) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(usuario, null, List.of()));
    }

    private static Usuario criarAtelie(EntityManager em, String nome) {
        Usuario usuario = new Usuario(nome, nome + "@example.test", "senha-de-teste");
        em.persist(usuario);
        Atelie atelie = new Atelie();
        atelie.setUsuario(usuario);
        atelie.setNome(nome);
        em.persist(atelie);
        return usuario;
    }

    private static Pessoa criarPessoa(EntityManager em, Usuario usuario, String nome, LocalDate data) {
        Pessoa pessoa = new Pessoa();
        pessoa.setNome(nome);
        pessoa.setUsuario(usuario);
        pessoa.setDataCadastro(data);
        em.persist(pessoa);
        return pessoa;
    }

    private static void criarServico(EntityManager em, Usuario dono, Pessoa cliente, String cadastro, String valor,
                                     StatusServico status, StatusPagamento pagamento) {
        Servico servico = new Servico();
        servico.setUsuario(dono);
        servico.setPessoa(cliente);
        servico.setDescricao(cliente == null ? "Bainha" : "Ajuste de roupa");
        servico.setDataFinalizacao(LocalDateTime.parse(cadastro).toLocalDate());
        servico.setStatusServico(status);
        servico.setStatusPagamento(pagamento);
        servico.setValor(valor == null ? null : new BigDecimal(valor));
        em.persist(servico);
        em.createQuery("update Servico set dataCadastro = :data where id = :id")
                .setParameter("data", LocalDateTime.parse(cadastro))
                .setParameter("id", servico.getId())
                .executeUpdate();
    }
}
