ALTER TABLE atelies ADD COLUMN ate_limite_diario_entregas INTEGER NOT NULL DEFAULT 5;
ALTER TABLE atelies ADD CONSTRAINT ck_atelie_limite_diario_entregas CHECK (ate_limite_diario_entregas > 0);
CREATE INDEX idx_servicos_usuario_data_entrega ON servicos (usuario_id, data_entrega_prevista);
