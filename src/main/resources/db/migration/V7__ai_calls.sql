-- Mülakat koçunun çağrıları: günlük sınır ve maliyet raporu buradan sayılır. Konu, odak ve cevap saklanmaz.
CREATE TABLE ai_calls (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    duration_ms BIGINT NULL,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    outcome VARCHAR(20) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_ai_calls_user_created (user_id, created_at),
    CONSTRAINT fk_ai_calls_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
