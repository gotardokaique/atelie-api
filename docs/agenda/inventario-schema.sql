-- Agenda MVP: inventário SOMENTE DE LEITURA, não executado nesta entrega.
-- Executar na instância e com o search_path do ambiente que será migrado.
-- Nenhum dado de cliente, senha, token ou configuração de conexão é selecionado.
-- O catálogo pode exigir permissões adicionais para revelar todos os objetos.

BEGIN TRANSACTION READ ONLY;

SELECT current_database() AS banco,
       current_schema() AS schema_atual,
       current_setting('search_path') AS search_path,
       current_setting('TimeZone') AS fuso_sessao;

-- Tabelas centrais, tabelas propostas e localização do histórico Flyway.
SELECT table_schema, table_name
FROM information_schema.tables
WHERE table_schema NOT IN ('pg_catalog', 'information_schema')
  AND table_type = 'BASE TABLE'
  AND table_name IN (
      'usuarios', 'pessoas', 'servicos', 'atelies', 'configuracoes',
      'tipos_servico', 'perfil_acesso', 'usuario_acesso', 'despesas',
      'estoque_itens', 'produto', 'insumo', 'ficha_tecnica',
      'servico_produto', 'movimentacao_estoque', 'notificacoes',
      'dispositivos_push', 'agendamentos', 'agenda_expediente',
      'flyway_schema_history'
  )
ORDER BY table_schema, table_name;

-- Tipos físicos, nullability, defaults, identity e precisão.
SELECT table_schema, table_name, ordinal_position, column_name,
       data_type, udt_name, character_maximum_length,
       numeric_precision, numeric_scale, datetime_precision,
       is_nullable, column_default, is_identity, identity_generation
FROM information_schema.columns
WHERE table_schema NOT IN ('pg_catalog', 'information_schema')
  AND table_name IN (
      'usuarios', 'pessoas', 'servicos', 'atelies', 'configuracoes',
      'tipos_servico', 'perfil_acesso', 'usuario_acesso', 'despesas',
      'estoque_itens', 'produto', 'insumo', 'ficha_tecnica',
      'servico_produto', 'movimentacao_estoque', 'notificacoes',
      'dispositivos_push', 'agendamentos', 'agenda_expediente'
  )
ORDER BY table_schema, table_name, ordinal_position;

-- PKs, FKs (incluindo ON DELETE), unicidades, CHECKs e exclusões.
SELECT ns.nspname AS table_schema, rel.relname AS table_name,
       con.conname AS constraint_name, con.contype AS constraint_type,
       pg_get_constraintdef(con.oid, true) AS definition
FROM pg_catalog.pg_constraint con
JOIN pg_catalog.pg_class rel ON rel.oid = con.conrelid
JOIN pg_catalog.pg_namespace ns ON ns.oid = rel.relnamespace
WHERE ns.nspname NOT IN ('pg_catalog', 'information_schema')
  AND rel.relname IN (
      'usuarios', 'pessoas', 'servicos', 'atelies', 'configuracoes',
      'tipos_servico', 'perfil_acesso', 'usuario_acesso', 'despesas',
      'estoque_itens', 'produto', 'insumo', 'ficha_tecnica',
      'servico_produto', 'movimentacao_estoque', 'notificacoes',
      'dispositivos_push', 'agendamentos', 'agenda_expediente'
  )
ORDER BY ns.nspname, rel.relname, con.contype, con.conname;

-- Índices reais, inclusive únicos e parciais.
SELECT schemaname, tablename, indexname, indexdef
FROM pg_catalog.pg_indexes
WHERE schemaname NOT IN ('pg_catalog', 'information_schema')
  AND tablename IN (
      'usuarios', 'pessoas', 'servicos', 'atelies', 'configuracoes',
      'tipos_servico', 'perfil_acesso', 'usuario_acesso', 'despesas',
      'estoque_itens', 'produto', 'insumo', 'ficha_tecnica',
      'servico_produto', 'movimentacao_estoque', 'notificacoes',
      'dispositivos_push', 'agendamentos', 'agenda_expediente'
  )
ORDER BY schemaname, tablename, indexname;

-- Triggers que possam complementar auditoria ou regras não declaradas em JPA.
SELECT ns.nspname AS table_schema, rel.relname AS table_name,
       trg.tgname AS trigger_name,
       pg_get_triggerdef(trg.oid, true) AS definition
FROM pg_catalog.pg_trigger trg
JOIN pg_catalog.pg_class rel ON rel.oid = trg.tgrelid
JOIN pg_catalog.pg_namespace ns ON ns.oid = rel.relnamespace
WHERE NOT trg.tgisinternal
  AND ns.nspname NOT IN ('pg_catalog', 'information_schema')
  AND rel.relname IN (
      'usuarios', 'pessoas', 'servicos', 'atelies', 'configuracoes',
      'agendamentos', 'agenda_expediente'
  )
ORDER BY ns.nspname, rel.relname, trg.tgname;

COMMIT;

-- Após identificar o schema do histórico na primeira consulta, executar
-- separadamente a consulta abaixo, qualificando a tabela se necessário.
-- Está comentada porque o histórico pode não existir ou estar em outro schema.
-- SELECT installed_rank, version, description, type, script, checksum,
--        installed_on, success
-- FROM flyway_schema_history
-- ORDER BY installed_rank;
