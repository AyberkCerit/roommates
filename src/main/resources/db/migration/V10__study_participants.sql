ALTER TABLE study_sessions
    ADD finished_at DATETIME(6) NULL;

-- Başlangıcı olmayan çalışan oturumun süresi hesaplanamaz. Süresi dolmuş olanları uygulama açılışta kapatır.
UPDATE study_sessions
SET status = 'FINISHED'
WHERE status = 'RUNNING' AND started_at IS NULL;

-- Her katılım ayrı satırdır; left_at boşsa kullanıcı oturumdadır.
CREATE TABLE study_participants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    joined_at DATETIME(6) NOT NULL,
    left_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY ix_study_participants_session (session_id),
    -- Kullanıcının o anki katılımı.
    KEY ix_study_participants_user_left (user_id, left_at),
    CONSTRAINT fk_study_participants_session FOREIGN KEY (session_id) REFERENCES study_sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_study_participants_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
