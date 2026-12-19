package com.gestao.api.services;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.hibernate.cfg.AvailableSettings;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import com.gen.core.db.*;
import com.gen.core.db.exception.NotFoundException;
import com.gen.core.security.exception.BusinessException;
import com.gestao.api.bo.EstoqueBO;
import com.gestao.api.controllers.DTOs.*;
import com.gestao.api.entities.Atelie;
import com.gestao.api.entities.Configuracao;
import com.gestao.api.entities.Pessoa;
import com.gestao.api.entities.Produto;
import com.gestao.api.entities.Servico;
import com.gestao.api.entities.Usuario;
import com.gestao.api.enuns.StatusAgendamento;
import jakarta.persistence.EntityManagerFactory;

/** Nunca usa as configurações da aplicação ou o banco de desenvolvimento. */
@EnabledIfEnvironmentVariable(named = "AGENDA_TEST_JDBC_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/gestao_agenda_test")
@SpringJUnitConfig(AgendaPostgresTest.Config.class)
class AgendaPostgresTest {
    private static final LocalDate DIA = LocalDate.of(2030, 1, 7);
    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() throws Exception {
            String url = System.getenv("AGENDA_TEST_JDBC_URL");
            if (url == null || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/gestao_agenda_test")) {
                throw new IllegalStateException("Banco isolado de teste obrigatório.");
            }
            DriverManagerDataSource ds = new DriverManagerDataSource(url + "?currentSchema=agenda_test", "agenda_test", "");
            try (var connection = ds.getConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS agenda_test CASCADE; CREATE SCHEMA agenda_test");
            }

            var base = new org.hibernate.cfg.Configuration()
                    .addAnnotatedClass(Usuario.class)
                    .addAnnotatedClass(Pessoa.class)
                    .addAnnotatedClass(Servico.class)
                    .addAnnotatedClass(Produto.class)
                    .addAnnotatedClass(Atelie.class)
                    .addAnnotatedClass(Configuracao.class)
                    .setProperty(AvailableSettings.HBM2DDL_AUTO, "create-only")
                    .setProperty(AvailableSettings.HBM2DDL_HALT_ON_ERROR, "true");
            base.getProperties().put(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, ds);
            base.buildSessionFactory().close();

            new ResourceDatabasePopulator(
                    new ClassPathResource("db/migration/V16__create_agenda.sql"),
                    new ClassPathResource("db/migration/V17__expand_agenda_expediente.sql"))
                    .execute(ds);
            return ds;
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(ds);
            factory.setPackagesToScan("com.gestao.api.entities");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "none"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean TransactionDB transactionDB() { return new TransactionDB(); }
        @Bean DAOController daoController(TransactionDB transactionDB) { return new DAOController(transactionDB); }
        @Bean PessoaService pessoaService(DAOController dao) { return new PessoaService(dao); }
        @Bean ServicoService servicoService(DAOController dao, PessoaService pessoa) {
            return new ServicoService(dao, clock(), mock(DespesaService.class), mock(ProdutoService.class), mock(EstoqueBO.class), pessoa);
        }
        @Bean Clock clock() { return Clock.fixed(Instant.parse("2030-01-07T10:00:00Z"), ZoneOffset.UTC); }
        @Bean AgendaService agendaService(DAOController dao, ServicoService servico, PessoaService pessoa, Clock clock) {
            return new AgendaService(dao, servico, pessoa, clock);
        }
        @Bean JdbcTemplate jdbcTemplate(DataSource ds) { return new JdbcTemplate(ds); }
    }

    @Autowired AgendaService agenda;
    @Autowired ServicoService servico;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    @BeforeEach void preparar() {
        jdbc.execute("TRUNCATE agendamentos, agenda_expediente, servicos, pessoas, usuarios, configuracoes RESTART IDENTITY CASCADE");
        jdbc.update("""
                INSERT INTO usuarios (id, usu_nome, email, usu_senha, usu_provider, usu_ativo,
                                      usu_data_cadastro, usu_data_atualizacao)
                VALUES (1,'Ana','ana@test.local','teste','LOCAL',true,now(),now()),
                       (2,'Bia','bia@test.local','teste','LOCAL',true,now(),now())
                """);
        jdbc.update("INSERT INTO pessoas(id,nome,usuario_id) VALUES (1,'Cliente Ana',1),(2,'Cliente Bia',2)");
        jdbc.update("INSERT INTO servicos(id,pessoa_id,usuario_id,descricao,valor,urgente,status_servico,status_pagamento,data_cadastro) VALUES (1,1,1,'Vestido',90,false,'PENDENTE','PENDENTE',now()),(2,2,2,'Unhas',90,false,'PENDENTE','PAGO',now()),(3,1,1,'Ajuste',90,false,'PENDENTE','PAGO',now())");
        jdbc.execute("ALTER TABLE servicos ALTER COLUMN id RESTART WITH 10; ALTER TABLE pessoas ALTER COLUMN id RESTART WITH 10");
        emf.runInTransaction(em -> {
            Configuracao manaus = new Configuracao();
            manaus.setUsuario(em.getReference(Usuario.class, 1L));
            manaus.setFusoHorario("America/Manaus");
            em.persist(manaus);

            Configuracao saoPaulo = new Configuracao();
            saoPaulo.setUsuario(em.getReference(Usuario.class, 2L));
            saoPaulo.setFusoHorario("America/Sao_Paulo");
            em.persist(saoPaulo);
        });
        autenticar(1);
        agenda.salvarExpediente(new AgendaExpedienteDTO(null, 30, "America/Manaus",
                List.of(new AgendaExpedienteFaixaDTO(null, (short) 1, LocalTime.of(9,0), LocalTime.of(18,0)))));
    }
    @AfterEach void limpar() { SecurityContextHolder.clearContext(); }

    private static void autenticar(long id) {
        Usuario usuario = new Usuario(); usuario.setId(id);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(usuario, null, List.of()));
    }
    private AgendamentoRequestDTO pedido(long os, String hora, int duracao) {
        return new AgendamentoRequestDTO(os, null, null, "Prova", DIA, LocalTime.parse(hora), duracao);
    }
    private long contar(String tabela) { return jdbc.queryForObject("SELECT count(*) FROM " + tabela, Long.class); }

    @Test void variasProvasDaMesmaOsNaoDuplicamValorNemConfundemValoresIguais() throws Exception {
        agenda.criar(pedido(1, "09:00", 60));
        agenda.criar(pedido(1, "10:00", 60));
        agenda.criar(pedido(3, "11:00", 60));
        var periodo = agenda.listar(DIA, DIA.plusDays(1));
        assertThat(periodo.quantidade()).isEqualTo(3);
        assertThat(periodo.valorPrevisto()).isEqualByComparingTo("180.00");
        assertThat(contar("servicos")).isEqualTo(3);
    }

    @Test void sobreposicoesSaoRejeitadasELimitesAdjacentesSaoPermitidos() throws Exception {
        agenda.criar(pedido(1,"10:00",60));
        for (var pedido : List.of(pedido(3,"09:30",60),pedido(3,"10:30",60),pedido(3,"10:15",15),pedido(3,"09:00",180))) {
            assertThatThrownBy(() -> agenda.criar(pedido)).isInstanceOf(BusinessException.class);
        }
        agenda.criar(pedido(3,"09:00",60));
        agenda.criar(pedido(3,"11:00",60));
        assertThat(contar("agendamentos")).isEqualTo(3);
    }

    @Test void remarcacaoIgnoraProprioEventoMasRespeitaOutroECancelamentoLiberaHorario() throws Exception {
        var primeiro = agenda.criar(pedido(1,"09:00",60));
        var segundo = agenda.criar(pedido(3,"10:00",60));
        agenda.remarcar(primeiro.id(), pedido(1,"09:00",30));
        assertThatThrownBy(() -> agenda.remarcar(primeiro.id(), pedido(1,"10:00",30))).isInstanceOf(BusinessException.class);
        agenda.status(segundo.id(), StatusAgendamento.CANCELADO);
        agenda.remarcar(primeiro.id(), pedido(1,"10:00",30));
        assertThat(jdbc.queryForObject("SELECT status_servico FROM servicos WHERE id=3",String.class)).isEqualTo("PENDENTE");
        assertThat(jdbc.queryForObject("SELECT status_pagamento FROM servicos WHERE id=3",String.class)).isEqualTo("PAGO");
        assertThat(agenda.listar(DIA,DIA.plusDays(1)).valorPrevisto()).isEqualByComparingTo("90");
    }

    @Test void fusoDoUsuarioGovernaInstanteEConsultaPorIntersecao() throws Exception {
        var evento = agenda.criar(pedido(1,"09:00",90));
        assertThat(evento.inicio()).isEqualTo(Instant.parse("2030-01-07T13:00:00Z"));
        assertThat(evento.fim()).isEqualTo(Instant.parse("2030-01-07T14:30:00Z"));
        // Evento legado atravessando a borda: a consulta usa fim > início, não apenas data de início.
        jdbc.update("INSERT INTO agendamentos(agd_servico_id,agd_descricao,agd_inicio,agd_fim) VALUES (1,'Borda','2030-01-07T03:30:00Z','2030-01-07T04:30:00Z')");
        assertThat(agenda.listar(DIA,DIA.plusDays(1)).agendamentos()).hasSize(2);
    }

    @Test void semExpedienteNaoHaDisponibilidadeNemReserva() {
        var terca = DIA.plusDays(1);
        assertThat(agenda.disponibilidade(terca,60,null).configurado()).isFalse();
        assertThatThrownBy(() -> agenda.criar(new AgendamentoRequestDTO(1L,null,null,"Atendimento",terca,LocalTime.of(10,0),60)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("expediente");
        assertThatThrownBy(() -> agenda.criar(pedido(1,"17:30",60))).hasMessageContaining("expediente");
    }

    @Test void idsDeOutraContaNaoPermitemLeituraVinculoAlteracaoOuIgnorarEvento() throws Exception {
        var evento = agenda.criar(pedido(1,"09:00",60));
        assertThatThrownBy(() -> agenda.criar(pedido(2,"11:00",60))).isInstanceOf(NotFoundException.class);
        autenticar(2);
        assertThat(agenda.listar(DIA,DIA.plusDays(1)).agendamentos()).isEmpty();
        assertThatThrownBy(() -> agenda.status(evento.id(),StatusAgendamento.CANCELADO)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> agenda.remarcar(evento.id(),pedido(1,"12:00",60))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> agenda.disponibilidade(DIA,60,evento.id())).isInstanceOf(NotFoundException.class);
        assertThat(agenda.expediente().faixas()).isEmpty();
    }

    @Test void novoServicoReutilizaNegocioERollbackDesfazOsEClienteSeEventoFalhar() throws Exception {
        jdbc.execute("ALTER TABLE agendamentos ADD CONSTRAINT ck_test_falha CHECK (agd_descricao <> 'Falha após OS')");
        var novo = new ServicoRequestDTO(null,"Novo atendimento",null,new BigDecimal("65.00"),false,null,false);
        var cliente = new PessoaDTO(null,"Nova Cliente","92988887777",null,null);
        var pedido = new AgendamentoRequestDTO(null,novo,cliente,"Falha após OS",DIA,LocalTime.of(12,0),60);
        try {
            assertThatThrownBy(() -> agenda.criar(pedido)).isInstanceOf(RuntimeException.class);
            assertThat(contar("servicos")).isEqualTo(3);
            assertThat(contar("pessoas")).isEqualTo(2);
        } finally { jdbc.execute("ALTER TABLE agendamentos DROP CONSTRAINT ck_test_falha"); }
        var salvo = agenda.criar(new AgendamentoRequestDTO(null,novo,cliente,"Atendimento",DIA,LocalTime.of(12,0),60));
        assertThat(salvo.pessoaNome()).isEqualTo("Nova Cliente");
        assertThat(salvo.valor()).isEqualByComparingTo("65");
        assertThat(contar("servicos")).isEqualTo(4);
        assertThat(contar("pessoas")).isEqualTo(3);
    }

    @Test void clienteDeOutraContaNaoPodeOriginarNovaOs() {
        var novo = new ServicoRequestDTO(2L,"Atendimento",null,BigDecimal.TEN,false,null,false);
        assertThatThrownBy(() -> agenda.criar(new AgendamentoRequestDTO(null,novo,null,"Atendimento",DIA,LocalTime.of(12,0),60)))
                .isInstanceOf(NotFoundException.class);
        assertThat(contar("servicos")).isEqualTo(3);
    }

    @Test void confirmacaoConclusaoEAuditoriaNaoAlteramStatusDaOs() throws Exception {
        var evento = agenda.criar(pedido(1,"09:00",60));
        agenda.status(evento.id(),StatusAgendamento.CONFIRMADO);
        agenda.status(evento.id(),StatusAgendamento.CONCLUIDO);
        assertThatThrownBy(() -> agenda.status(evento.id(),StatusAgendamento.CANCELADO)).hasMessageContaining("concluídos");
        assertThat(jdbc.queryForObject("SELECT status_servico FROM servicos WHERE id=1",String.class)).isEqualTo("PENDENTE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agendamentos WHERE agd_criado_em = agd_atualizado_em",Long.class)).isEqualTo(1);
        assertThatThrownBy(() -> servico.deletarServico(1L)).hasMessageContaining("agendamentos");
    }

    @Test void duasPrimeirasReservasSimultaneasNaoConseguemOcuparMesmoHorario() throws Exception {
        var prontas = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<String>> resultados = new ArrayList<>();
            for (long os : List.of(1L,3L)) resultados.add(pool.submit(() -> {
                autenticar(1); prontas.countDown(); iniciar.await(5,TimeUnit.SECONDS);
                try { agenda.criar(pedido(os,"09:00",60)); return "salvo"; }
                catch (BusinessException ex) { return "conflito"; }
                finally { SecurityContextHolder.clearContext(); }
            }));
            assertThat(prontas.await(5,TimeUnit.SECONDS)).isTrue(); iniciar.countDown();
            List<String> estados = new ArrayList<>();
            for (var resultado : resultados) estados.add(resultado.get(15,TimeUnit.SECONDS));
            assertThat(estados).containsExactlyInAnyOrder("salvo","conflito");
        }
        assertThat(contar("agendamentos")).isEqualTo(1);
    }

    @Test void scriptUsaIdentityEIndiceEquivalenteNaoSeDuplica() {
        assertThat(jdbc.queryForObject("SELECT identity_generation FROM information_schema.columns WHERE table_schema='agenda_test' AND table_name='agendamentos' AND column_name='agd_id'",String.class))
                .isEqualTo("BY DEFAULT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE schemaname='agenda_test' AND tablename='servicos' AND indexdef LIKE '%(usuario_id)%'",Long.class)).isEqualTo(1);
    }
}
