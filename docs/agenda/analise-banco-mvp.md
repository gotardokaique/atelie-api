# Agenda MVP — análise do banco e pontos de integração

Data: 17/11/2026. Primeira entrega solicitada na seção 7 da especificação.

Esta entrega analisa o código e os scripts presentes no workspace. Não altera entidades, serviços, endpoints, frontend, gen-core ou migrations. Nenhum script foi executado contra o banco.

**Conclusão:** a Agenda deve acrescentar uma relação de vários agendamentos para uma OS, mantendo cliente, valor e pagamento em `servicos`. O isolamento implementado hoje é por **usuário**, e não por unidade. Ainda faltam um expediente estruturado e a tabela de agendamentos. Não existem, nas entidades examinadas, etapas de produção ou pagamentos parciais.

## 1. Fontes e limites da análise

Foram examinados:

- API: `gestao/src/main/java/com/gestao/api/`, incluindo entidades, controllers, services, DTOs, autenticação e configurações.
- Todas as 14 migrations em [`gestao/src/main/resources/db/migration`](../../gestao/src/main/resources/db/migration).
- Biblioteca local [`gen-core`](../../../gen-core/src/main/java/com/gen/core), especialmente `DAOController`, `TransactionDB`, `QueryBuilder`, contextos, auditoria e respostas HTTP.
- Frontend Next.js em `gestao-de-atelie/gestao-atelie-front`, incluindo Serviços, clientes, formulários e componentes compartilhados.
- SQLs externos ao módulo da API, examinados como arquivos auxiliares, sem execução.

**Não foi consultado o catálogo de uma instância PostgreSQL.** Por isso, o relatório distingue declarações JPA, DDL versionado e propostas. Constraints, defaults e índices de tabelas antigas sem DDL não podem ser certificados fisicamente apenas pelas entidades. O arquivo [`inventario-schema.sql`](inventario-schema.sql) contém consultas somente de leitura para fechar essa lacuna no ambiente correto.

A API referencia `gen-core:1.1.13`; o profile Maven `local` troca essa versão por `0.0.2-SNAPSHOT`, que é a versão do projeto local. Os detalhes observados no código local do core precisam ser confrontados com a versão efetivamente utilizada no build. Não foi trocada a dependência.

Não foi encontrado um projeto React Native/Expo neste workspace: o único `package.json` de aplicação encontrado pertence ao frontend Next.js. A inspeção da aplicação nativa depende de seu código; o frontend responsivo não substitui essa entrega.

## 2. Tabelas e relacionamentos atuais

Nas entidades listadas abaixo, os IDs são `Long`, com `@GeneratedValue(IDENTITY)`. Nas migrations que criam tabelas, a representação é `BIGSERIAL` para a PK e `BIGINT` para FKs. Para as tabelas legadas sem DDL, `BIGINT`/identity é o mapeamento esperado, não uma constatação do catálogo.

| Domínio | Tabela / entidade | Chave e relacionamentos declarados | Dados relevantes |
| --- | --- | --- | --- |
| OS | `servicos` / `Servico` | PK `id`; `usuario_id` obrigatório → `usuarios.id`; `pessoa_id` opcional → `pessoas.id`; `produto_id` opcional → `produto.id` | `descricao`, `valor`, `urgente`, `status_servico`, `status_pagamento`, `data_cadastro`, `data_entrega_prevista`, `data_finalizacao` |
| Clientes | `pessoas` / `Pessoa` | PK `id`; `usuario_id` obrigatório → `usuarios.id` | `nome` obrigatório; `idade`, `telefone`, `medidas`, `pes_datacadastro` |
| Usuários | `usuarios` / `Usuario` | PK `id`; unicidade JPA para `email` e `google_id` | `usu_nome`, `usu_senha`, `usu_provider`, `usu_foto`, `usu_ativo`, `usu_data_cadastro`, `usu_data_atualizacao` |
| Ateliê | `atelies` / `Atelie` | PK `ate_id`; `ate_usuario_id` obrigatório, único → `usuarios.id` | Nome, logo, endereço, documento, contato público, horário em texto, abertura MEI, responsável, cidade e UF |
| Preferências | `configuracoes` / `Configuracao` | PK `cfg_id`; `cfg_usuario_id` obrigatório, único → `usuarios.id` | Tema, paleta, idioma, moeda, formato de data, fuso horário e preferências de notificações |
| Tipos de serviço | `tipos_servico` / `TipoServico` | PK `id`; `usuario_id` obrigatório → `usuarios.id`; `nome` com `unique=true` em JPA | Catálogo de nomes, sem preço ou duração; não há FK de `servicos` para esta tabela |
| Perfis | `perfil_acesso` / `PerfilAcesso` | PK `pera_id`; `pera_uuid` e `pera_codigo` únicos em JPA | UUID é uma chave alternativa, não a PK; descrição e datas de auditoria |
| Vínculos de acesso | `usuario_acesso` / `UsuarioAcesso` | PK `usua_id`; `usua_usuario_id` → `usuarios.id`; `usua_perfil_id` → `perfil_acesso.pera_id`, ambos obrigatórios | `usua_data_cadastro`; não representa vínculo com unidade ou profissional |
| Produtos | `produto` / `Produto` | PK `id`; `usuario_id` obrigatório → `usuarios.id` | `descricao`, `preco_venda NUMERIC(12,2)`, `ativo` |
| Produtos da OS | `servico_produto` / `ServicoProduto` | PK `id`; `servico_id` e `produto_id` obrigatórios | Quantidade e preço de venda congelado no vínculo |
| Insumos | `insumo` / `Insumo` | PK `id`; `usuario_id` obrigatório → `usuarios.id` | Saldo, estoque mínimo, custo médio, unidade de medida e ativo |
| Ficha técnica | `ficha_tecnica` / `FichaTecnica` | PK `id`; FKs obrigatórias para produto e insumo; par produto/insumo único | Quantidade de insumo por produto; não são etapas de produção |
| Estoque da OS | `movimentacao_estoque` / `MovimentacaoEstoque` | PK `id`; `insumo_id` obrigatório; `servico_id` opcional | Tipo, quantidade, custo unitário, data e observação; histórico de estoque |
| Despesas | `despesas` / `Despesa` | PK `id`; `usuario_id` obrigatório; `servico_id` opcional | Valor `NUMERIC(10,2)` declarado em JPA, descrição, mês e ano |
| Notificações | `notificacoes` / `Notificacao` | PK `ntf_id`; `ntf_usuario_id` obrigatório; `ntf_servico_id` opcional | FK para OS no SQL com `ON DELETE SET NULL`; no Java, o vínculo com OS é um `Long` |
| Dispositivos | `dispositivos_push` / `DispositivoPush` | PK `dpu_id`; `dpu_usuario_id` obrigatório; token único | Plataforma, ativo e datas; infraestrutura existente para evolução futura |

Existe ainda `estoque_itens` / `Estoque`, um controle anterior de itens e gastos por usuário. Ele não é uma tabela financeira de recebimentos nem uma estrutura de agendamento.

Fontes principais: [`Servico.java`](../../gestao/src/main/java/com/gestao/api/entities/Servico.java), [`Pessoa.java`](../../gestao/src/main/java/com/gestao/api/entities/Pessoa.java), [`Usuario.java`](../../gestao/src/main/java/com/gestao/api/entities/Usuario.java), [`Atelie.java`](../../gestao/src/main/java/com/gestao/api/entities/Atelie.java), [`Configuracao.java`](../../gestao/src/main/java/com/gestao/api/entities/Configuracao.java), [`TipoServico.java`](../../gestao/src/main/java/com/gestao/api/entities/TipoServico.java).

```mermaid
erDiagram
    usuarios ||--o{ pessoas : possui
    usuarios ||--o{ servicos : possui
    usuarios ||--o| atelies : identifica
    usuarios ||--o| configuracoes : configura
    usuarios ||--o{ tipos_servico : cadastra
    usuarios ||--o{ usuario_acesso : recebe
    perfil_acesso ||--o{ usuario_acesso : concede
    pessoas o|--o{ servicos : cliente
    produto o|--o{ servicos : produto_opcional
    servicos ||--o{ servico_produto : contem
    produto ||--o{ servico_produto : vendido
    servicos o|--o{ despesas : origina
    servicos o|--o{ movimentacao_estoque : consome
```

As cardinalidades representam o mapeamento Java/DDL disponível. Não foi encontrada FK de OS para unidade, profissional ou catálogo de tipos de serviço.

## 3. Unidade, autenticação e autorização

[`UserContext` da API](../../gestao/src/main/java/com/gestao/api/context/UserContext.java) extrai o `Usuario` do `SecurityContextHolder`. Consultas de Serviços e Pessoas acrescentam explicitamente `usuario.id = UserContext.getIdUsuario()`; produtos e insumos também seguem o proprietário usuário, direta ou indiretamente.

O [`SecurityConfig`](../../gestao/src/main/java/com/gestao/api/config/SecurityConfig.java) exige autenticação nas rotas privadas. O [`JwtAuthenticationFilter`](../../gestao/src/main/java/com/gestao/api/security/JwtAuthenticationFilter.java) valida JWT e sessão Redis, carrega os perfis e instala o principal autenticado. Há tratamento de sessão web e mobile. Não é necessário criar autenticação própria para a Agenda.

O core possui contrato de unidade, mas `Usuario.getUnidadeId()` retorna `null`. O contexto da API usado em Serviços não oferece unidade ativa. `atelies` é um cadastro 1:1 do usuário, não um modelo de unidades com equipe compartilhada.

**Regra mínima proposta:** uma agenda exclusiva por usuário autenticado, coerente com o isolamento atual. Esse usuário é o recurso atendente do MVP. Não chamar essa regra de isolamento por unidade já implementado. Compartilhar agenda entre usuários de uma mesma unidade exigiria uma evolução de domínio que não existe hoje.

Em toda operação futura, validar propriedade da OS e do agendamento no backend. Não aceitar um `usuarioId` do formulário como autoridade. Ao selecionar uma OS existente, derivar o cliente da própria OS; se o formulário também enviar cliente, rejeitar divergência. A Agenda deve exigir um cliente válido, preservando a possibilidade atual de OS sem cliente fora desse fluxo.

## 4. Convenções SQL, constraints, índices e defaults

Há duas convenções coexistindo, sem uma estratégia automática de prefixação encontrada:

- Tabelas antigas usam nomes como `servicos`, `pessoas` e `usuarios`, com PK `id` e FKs `usuario_id`, `pessoa_id`, `produto_id`.
- Tabelas mais recentes usam prefixos explícitos: `ate_*`, `cfg_*`, `ntf_*`, `dpu_*`. Usuários e pessoas já possuem alguns campos prefixados. Também existem nomes no singular, como `produto`, `insumo` e `servico_produto`.

Nas migrations examinadas:

- PKs são `BIGSERIAL PRIMARY KEY`; FKs usam `BIGINT` e constraints `fk_<dominio>_<referencia>`.
- Constraints únicas nomeadas usam `uk_*`, como `uk_ficha_produto_insumo`, `uk_ntf_chave_dedupe` e `uk_dpu_expo_push_token`. Outras unicidades são declaradas inline, como `ate_usuario_id` e `cfg_usuario_id`.
- Índices explícitos usam `idx_*`: `idx_mov_insumo_data`, `idx_dpu_usuario_ativo`, `idx_ntf_usuario_criada` e `idx_ntf_usuario_nao_visualizada`. Há índices parciais para dispositivos ativos e notificações não visualizadas.
- Defaults SQL incluem `TRUE`, `FALSE`, números, strings de preferências e `now()`. Defaults Java são independentes dos defaults SQL; não é possível deduzir um default físico a partir de um inicializador Java.
- Não há `CHECK` de intervalo de agenda ou restrição de sobreposição, pois o domínio ainda não foi criado.
- Na ausência de ação explícita, as FKs criadas nos scripts não recebem exclusão em cascata. A exceção relevante é a notificação, cujo vínculo com OS recebe `SET NULL`.

A unicidade declarada em `TipoServico.nome` é global, apesar de o catálogo ser consultado por usuário. Não há migration disponível que permita verificar se essa constraint existe no banco. Reutilizar o catálogo como sugestão de descrição, sem pressupor uma associação ou alterar sua unicidade neste MVP.

Não foram encontrados índices versionados para usuário/data em `servicos`, nem para `pessoas.usuario_id`. Isso significa ausência nos scripts disponíveis, não prova de ausência física no banco.

## 5. Cobertura das migrations

| Versões | Conteúdo | Observação |
| --- | --- | --- |
| V1 e V2 | Adicionam/preenchem `pessoas.pes_datacadastro` | Repetem o backfill com `2026-01-01`; o `SET NOT NULL` está comentado |
| V3–V7 | Insumo, produto, ficha técnica, produtos da OS e movimentação de estoque | FKs explícitas para usuários e OS; pressupõem tabelas centrais já existentes |
| V8 | Foto do usuário e configurações | Contém `DROP TABLE IF EXISTS configuracoes` seguido de criação; preservar o histórico, sem reutilizar esse padrão para evolução |
| V9 | Ateliês | Cadastro 1:1 com usuário; horário em texto |
| V10 | Notificações e dispositivos push | Auditoria com `TIMESTAMPTZ`; índices parciais e deduplicação |
| V11–V14 | Limites MEI e campos adicionais do ateliê | V14 é a maior versão presente no checkout |

**Lacuna:** não existe nessas migrations a criação de `usuarios`, `pessoas`, `servicos`, `tipos_servico`, `perfil_acesso`, `usuario_acesso`, `despesas` e `estoque_itens`. O conjunto disponível não inicializa sozinho um banco vazio. O arquivo SQL auxiliar `V1__create_Teste.sql`, fora do módulo da API, cria apenas `Teste` e não supre esse baseline. O seed de dashboard pressupõe tabelas e usuário existentes; não é migration de schema.

A configuração local disponível usa `spring.jpa.hibernate.ddl-auto=${JPA_DDL_AUTO:validate}`. Esse arquivo está não rastreado no Git; configurações externas ou variáveis podem alterar o comportamento real. Não foi verificado o histórico Flyway da instância nem seu schema ativo.

A próxima migration seria V15 **se** não houver nova versão no branch/ambiente de destino. Ela deve ser aditiva; não editar migrations aplicadas e não alterar `ddl-auto` para gerar o schema da Agenda.

## 6. Datas, horários e auditoria

| Local | Java / SQL observado | Criação e atualização |
| --- | --- | --- |
| `pessoas.pes_datacadastro` | `LocalDate`; `DATE` confirmado em V1/V2 | `@PrePersist` preenche se ausente; sem data de atualização |
| `servicos.data_cadastro` | `LocalDateTime`; tipo físico não confirmado por DDL | `@PrePersist` atribui `LocalDateTime.now()`; não atualizável |
| Entrega e finalização da OS | `LocalDate`; tipo físico esperado `DATE` | Prazo informado; finalização preenchida pelo serviço de negócio |
| Auditoria de usuário | `LocalDateTime`; tipo físico não confirmado | `@CreationTimestamp` e `@UpdateTimestamp` |
| Perfis e vínculos | `LocalDateTime`; tipo físico não confirmado | `@PrePersist`; perfil também usa `@PreUpdate` |
| `movimentacao_estoque.data_movimentacao` | `LocalDateTime` / `TIMESTAMP DEFAULT NOW()` | Preenchimento no fluxo de estoque e default SQL |
| Datas de notificações e dispositivos | `Instant` / `TIMESTAMPTZ` | Defaults SQL `now()` para criação/uso; serviços preenchem instantes |
| Ateliê e configurações | Sem campos gerais de criação/atualização | Não há auditoria uniforme para todas as tabelas |

As entidades de negócio examinadas não herdam `AbstractEntity`. O core oferece essa classe e listener de auditoria, mas isso não significa que seus campos sejam aplicados às OS ou aos clientes. Não introduzir uma herança ou renomeação transversal para a Agenda.

Existem três referências de horário a conciliar: `TimeConfig` fixa o `Clock` em `America/Porto_Velho`; `cfg_fuso_horario` tem default `America/Sao_Paulo`; callbacks como o de `Servico` usam `now()` sem o `Clock` injetado. A nova Agenda deve usar o fuso IANA validado das configurações para interpretar datas locais, sem depender do fuso do navegador/servidor.

**Proposta temporal:** persistir início/fim como `Instant` / `TIMESTAMPTZ`, seguindo o precedente das notificações. Entrada local de data/horário é convertida no backend usando o fuso configurado; resposta inclui instantes e fuso de exibição. Interpretar o período consultado como `[início, fim)`, com limites locais convertidos para instantes. Validar horários locais inexistentes/ambíguos quando aplicável. Duração é derivada de fim menos início, sem coluna duplicada de duração ou data.

## 7. Criação da OS, pagamentos e histórico

[`ServicoService`](../../gestao/src/main/java/com/gestao/api/services/ServicoService.java) já concentra a criação:

1. `criarServico(ServicoRequestDTO)` resolve cliente quando informado e delega ao helper privado `criarServicoPara`.
2. O helper valida descrição e prazo, resolve produto, atribui usuário autenticado, grava `PENDENTE`/`URGENTE` e pagamento `PENDENTE`, e salva pelo `DAOController`.
3. Conforme `geraDespesa` e produto, pode baixar estoque e gerar despesa associada à OS.
4. `criarServicoComCliente` cria pessoa e OS em um método `@Transactional`, retornando os dois IDs.

O endpoint `POST /api/v1/servicos` retorna HTTP 201 com `ApiResponse<Void>`, sem ID. O método público `criarServico` também retorna `void`; o helper que retorna `Servico` é privado. Portanto, a futura criação integrada precisa de uma pequena entrada de negócio que devolva a entidade/ID e reutilize esse helper, preservando o contrato atual do endpoint. Não buscar a “última OS criada” nem fazer duas requisições independentes para obter consistência.

O caminho de novo cliente pode reutilizar `PessoaService.criarPessoaEntity`, com as mesmas validações de nome e telefone. A referência existente é o fluxo `com-cliente`; o teste [`ServicoComClienteTransacaoTest`](../../gestao/src/test/java/com/gestao/api/services/ServicoComClienteTransacaoTest.java) verifica participação em uma transação e rollback usando DAO simulado e gerenciador de transação de teste, não PostgreSQL real.

Cuidados observados para a integração:

- `buscarPessoaById` em `ServicoService` captura exceções e devolve `new Pessoa()`. A Agenda precisa de busca estrita com propriedade validada e erro de não encontrado, sem associar uma entidade vazia.
- `gerarDespesaEBaixarEstoque` captura exceções. Não basear a garantia transacional da Agenda nesse comportamento: erros no fluxo novo devem propagar e desfazer OS/agendamento. Para o MVP de atendimento simples, não acionar baixa automática de produto.
- Remarcar ou confirmar um evento não deve chamar `atualizarServicoCompleto`, que estorna estoque/despesas e pode alterar o status da OS.
- Cancelar um evento não deve chamar `deletarServico` nem alterar status de execução/pagamento da OS.

**Financeiro atual:** o valor principal é `servicos.valor`, `BigDecimal` com precisão JPA `(10,2)`, opcional. O pagamento possui somente `PENDENTE` e `PAGO`; não há tabela de parcelas ou campo de valor pago. Consultas financeiras e de receita usam OS, seus status e datas; a Agenda não deve criar um segundo livro de receitas.

Há uma distinção existente: `ServicoProdutoService.resumo` calcula `totalProdutos + servicos.valor`, tratando este último como mão de obra no fechamento com itens; Lista/consultas financeiras usam o valor da OS. Para manter a semântica atual no MVP, exibir na Agenda o mesmo `valor` do `ServicoResponseDTO`, identificado como valor do serviço. Não incorporar produtos novamente nem gravar um total próprio. O total do fechamento permanece disponível ao abrir a OS. Essa diferença não deve ser escondida por uma soma nova na Agenda.

O resumo previsto deve contar cada **ID de OS** uma vez no período entre eventos não cancelados. Exemplo: duas provas da OS A de R$ 90 e uma entrega da OS B de R$ 90 resultam em três eventos e R$ 180 previstos. `SUM(DISTINCT valor)` seria incorreto, pois OS diferentes podem ter valores iguais. Valor ausente contribui zero para a soma, mas aparece como “Não informado” no evento.

[`PessoaService.buscarDetalhesCliente`](../../gestao/src/main/java/com/gestao/api/services/PessoaService.java) monta histórico e totais a partir de `servicos`, filtrados por usuário e pessoa. Criar a OS pelo negócio existente mantém sua presença nesse histórico; adicionar eventos à mesma OS não deve adicionar OS duplicadas ou aumentar gasto/contagem de serviços. Hoje, “último atendimento” é a maior data de finalização de OS, não o último evento de agenda.

Os status existentes permanecem: execução `PENDENTE`, `EM_ANDAMENTO`, `FINALIZADO`, `URGENTE`; pagamento `PENDENTE`, `PAGO`. Confirmar/concluir agendamento é independente deles. Não apresentar a barra de pagamento parcial ou etapas do print como dados reais: essas estruturas não foram encontradas.

## 8. Proposta mínima de dados para a próxima etapa

Esta seção é uma proposta de implementação, não schema existente ou migration aplicada.

### Agendamentos

| Coluna proposta em `agendamentos` | Tipo | Regra |
| --- | --- | --- |
| `agd_id` | `BIGSERIAL` | PK, mapeada para propriedade Java `id` |
| `agd_servico_id` | `BIGINT NOT NULL` | FK para `servicos.id`; índice não único permite vários eventos por OS |
| `agd_descricao` | `VARCHAR(255) NOT NULL` | Motivo do encontro, como “Primeira prova”; diferente da descrição da OS |
| `agd_inicio` | `TIMESTAMPTZ NOT NULL` | Início como instante |
| `agd_fim` | `TIMESTAMPTZ NOT NULL` | Fim como instante; `CHECK (agd_fim > agd_inicio)` |
| `agd_status` | `VARCHAR(20) NOT NULL DEFAULT 'A_CONFIRMAR'` | `CHECK` para `A_CONFIRMAR`, `CONFIRMADO`, `CONCLUIDO`, `CANCELADO`; Java enum string separado |
| `agd_criado_em` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | Não atualizável na entidade |
| `agd_atualizado_em` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | Atualizar explicitamente no negócio a cada alteração; default sozinho não audita UPDATE |

Não copiar cliente, telefone, pagamento, valor, moeda ou usuário para a tabela. O proprietário é obtido por `agendamento.servico.usuario`; a FK com OS é a fonte desse vínculo. Não criar relação única por OS. Índices iniciais propostos: `idx_agd_servico` e `idx_agd_inicio_fim`; confirmar no catálogo um índice de `servicos.usuario_id` e acrescentá-lo em migration aditiva se necessário para a consulta por proprietário. Validar o plano com dados reais antes de criar índices adicionais.

Usar FK `fk_agd_servico`, sem cascata. Para manter o histórico, a exclusão de OS com qualquer agendamento deve ser recusada com mensagem de negócio, em vez de deixar a FK gerar um erro genérico. Cancelamento libera horário e conserva OS/evento. Essa condição deve ser tratada no caminho existente de exclusão quando a integração for implementada.

### Expediente

`atelies.ate_horario_funcionamento VARCHAR(255)` é texto de apresentação. Não convertê-lo automaticamente em horários de reserva.

Proposta mínima: `agenda_expediente`, vinculada a `usuarios.id`, com PK `exp_id`, `exp_usuario_id BIGINT NOT NULL`, `exp_dia_semana SMALLINT NOT NULL` (1–7), `exp_inicio TIME NOT NULL`, `exp_fim TIME NOT NULL` e `exp_intervalo_minutos INTEGER NOT NULL DEFAULT 30`. Uma linha por usuário/dia, constraint única nesse par, checks de dia válido, fim maior que início e intervalo positivo. Ausência de linha representa dia sem expediente configurado. Um intervalo diário é suficiente para esta versão; múltiplos turnos/recorrência ficam fora dela.

Persistir a configuração por um formulário simples acessível pela Agenda. Até configurá-la, mostrar os eventos existentes e orientar a configurar o expediente; não listar “horários livres” ou habilitar reservas baseadas em expediente inventado. O backend calcula inícios candidatos dentro do intervalo, considera a duração solicitada e remove conflitos. Cancelados não bloqueiam; eventos a confirmar, confirmados e concluídos bloqueiam seus intervalos. A mudança de expediente não cancela eventos existentes, que continuam visíveis.

### Concorrência e transação

A verificação `inicioExistente < fimNovo AND fimExistente > inicioNovo` precisa ocorrer dentro da mesma transação da gravação. Somente consultar e inserir sob transações comuns deixa uma corrida entre duas requisições.

Proposta sem nova biblioteca ou extensão PostgreSQL: obter um lock pessimista de escrita sobre a linha do **usuário autenticado** antes de validar expediente/conflitos e inserir/alterar evento. A linha existe mesmo na primeira reserva; bloquear somente eventos existentes não protege uma agenda vazia. Usar `EntityManager` no serviço, que já é utilizado no projeto, sem criar repository genérico ou alterar o core. O lock é no banco e protege instâncias diferentes da API quando todos os caminhos seguem o protocolo.

Criação, remarcação, confirmação que reative ocupação, conclusão, cancelamento e alteração de expediente devem seguir o mesmo protocolo por usuário. Fixar a OS do evento durante remarcação; alterar o vínculo com OS não é necessário no MVP. Excluir o próprio ID da consulta de conflito ao remarcar. Intervalos adjacentes, como 09:00–10:00 e 10:00–11:00, são permitidos. Tratar leitura de disponibilidade como informativa e revalidar ao salvar.

Para nova OS: lock → validação → criação da OS pelo serviço existente → criação do evento → flush/commit. Se qualquer passo falhar, desfazer tudo. Definir rollback também para exceções verificadas que possam escapar dos métodos reutilizados. Invalidar caches após resultado bem-sucedido, preservando as invalidações atuais. Não acionar receita, pagamento, estoque ou despesa ao apenas vincular uma OS existente.

Para alterações de evento, exigir status de origem válido e carregar o estado após obter o lock, evitando sobrescrever silenciosamente um cancelamento concorrente. Proposta de transições: a confirmar → confirmado/concluído/cancelado; confirmado → concluído/cancelado; concluído e cancelado terminais. Remarcar somente eventos a confirmar ou confirmados. Confirmação da cliente é uma mudança de status; não implica envio de mensagem.

O código local do core não expõe lock no `QueryBuilder`. Ele também não aplica isolamento automaticamente: é responsabilidade da consulta de negócio. No core local, `id()` conserva os filtros anteriores, mas converte falhas em `EntityNotFoundException`; a Agenda deve normalizar ausência para o erro de domínio adequado em vez de pressupor captura por `NotFoundException`.

## 9. API e interface: pontos concretos de integração

Preservar controllers de Serviços e seus contratos. Proposta de novas rotas autenticadas:

| Rota proposta | Finalidade |
| --- | --- |
| `GET /api/v1/agendamentos?inicio=...&fim=...` | Eventos reais do período, dados da OS/cliente e resumo deduplicado |
| `GET /api/v1/agendamentos/disponibilidade?data=...&duracaoMinutos=...&ignorarId=...` | Expediente e candidatos livres/ocupados; validar propriedade de `ignorarId` |
| `POST /api/v1/agendamentos` | OS existente **ou** nova OS; alternativas mutuamente exclusivas, criação transacional |
| `PUT /api/v1/agendamentos/{id}` | Remarcação de data, horário, duração e descrição |
| `PATCH /api/v1/agendamentos/{id}/status` | Confirmar, concluir ou cancelar conforme transições |
| `GET/PUT /api/v1/agendamentos/expediente` | Consultar e salvar configuração semanal mínima |

Não depender de uma página limitada de OS para montar o calendário. Consultar eventos por interseção com o período e retornar seus dados necessários por DTO, sem serializar entidades lazy. Para escolher uma OS, reaproveitar as consultas paginadas existentes com filtro de cliente e acesso aos estados relevantes.

Usar `ApiResponse` para as mutações, conforme o projeto, HTTP 201 na criação e o padrão existente de consultas/DTOs. O core local trata `BusinessException` como 422. A API já possui [`ConflitoExceptionHandler`](../../gestao/src/main/java/com/gestao/api/config/ConflitoExceptionHandler.java), com prioridade, que devolve 409 para telefone duplicado; um conflito de horário pode seguir esse precedente com exceção específica, sem modificar globalmente os erros do core. Registro de outro proprietário deve resultar em não encontrado, sem expor dados de outra conta.

Componentes existentes a reutilizar:

- [`servicos/page.tsx`](../../../gestao-de-atelie/gestao-atelie-front/src/app/(app)/servicos/page.tsx): mantém criação Wizard, Simples, com Produto e detalhe da OS. Adicionar estado Lista/Agenda sem desmontar ou substituir a lógica desses fluxos.
- `servicos/components/servico-table.tsx`: continua responsável pela Lista. Se for acrescentado o selo de horário da referência, deve vir de dados reais e suportar vários eventos por OS; não substituir o status de execução.
- [`WindowContainer`](../../../gestao-de-atelie/gestao-atelie-front/src/components/window-container/window-container.tsx): já abre lateralmente no desktop e por baixo em tela inteira no mobile, com `h-dvh` e safe area. Adequado ao formulário e detalhes; não precisa de novo sistema de modal.
- [`PessoaField`](../../../gestao-de-atelie/gestao-atelie-front/src/components/fields/PessoaField.tsx), `PessoaForm`, `GenForm`, `Custom`, `DatePicker` e `Money`: seleção/criação de cliente e campos existentes.
- `ui/tabs`, `ui/calendar`, `ui/sheet`, botões e ícones Lucide: controle Lista/Agenda, datas e painéis. O calendário de escolha de data não é uma grade semanal pronta; a grade deve ser composta sem biblioteca adicional por padrão.
- TanStack Query e serviço HTTP existentes: chave de agenda por período, usuário/contexto e duração quando aplicável; invalidar disponibilidade/eventos ao salvar. Nova OS também atualiza Lista, cliente e consultas financeiras pertinentes. Alterar valor/pagamento da OS deve atualizar o dado exibido na agenda.

Usar os tokens do tema existente, preservando suporte aos temas/paletas; aplicar o vermelho principal e cartões arredondados das referências no tema correspondente. Formatar data, moeda e idioma pelas configurações existentes, evitando tornar `R$` ou datas brasileiras parte do contrato.

Desktop: semana com colunas por dia, posição/altura dos eventos por horário/duração, navegação e painel selecionado. Mobile web: seleção horizontal de dias, resumo e eventos do dia; tocar em slot livre preenche o formulário. Não mostrar abas mensal, lembrete, etapas ou progresso de pagamento sem implementação/dados. O aplicativo Expo permanece uma integração separada quando seu código estiver disponível.

## 10. Verificação necessária na implementação

Esta entrega é documental; não foi necessário executar build ou testes de aplicação. Os testes existentes foram inspecionados, não executados. O inventário SQL também não foi executado.

A implementação deverá comprovar, com testes proporcionais ao risco:

1. Mesma OS com vários eventos e resumo por ID, inclusive duas OS com valores iguais.
2. Conflito parcial, contido, envolvente e limites adjacentes; remarcação ignorando o próprio evento e cancelamento liberando horário.
3. Duas transações simultâneas na primeira reserva: só uma confirma a gravação. Usar PostgreSQL real para validar locks e rollback, não apenas mocks.
4. Nenhum acesso/vínculo por IDs de outra conta, incluindo OS, cliente, evento e expediente.
5. Falha de reserva desfaz nova OS; falha de OS desfaz a operação; OS existente não gera receita/despesa/estoque novamente.
6. Fuso configurado diferente do navegador/servidor, limites de dia/semana e persistência de início/fim.
7. Cancelamento preserva OS; exclusão da OS agendada tem resposta de negócio; estados da OS e do evento permanecem independentes.
8. Lista, criação existente, financeiro e histórico continuam funcionando; interface semanal desktop e diária mobile sem controles fictícios.

Antes da primeira migration, confrontar o inventário físico e `flyway_schema_history` com esta análise, especialmente baseline, schema ativo, tipos das FKs e índices existentes. Esta primeira entrega encerra a análise solicitada; a funcionalidade Agenda ainda não foi implementada.
