-- İki turlu mülakat (MUL-04..06): tek soru iki tura ayrılır, IN_PROGRESS ilk tur olur.
ALTER TABLE interview_sessions
    RENAME COLUMN question TO question_round1,
    ADD COLUMN question_round2 VARCHAR(500) NULL;

UPDATE interview_sessions SET status = 'ROUND_1' WHERE status = 'IN_PROGRESS';

-- Geri bildirim (MUL-07, MUL-08). Hesap silinince satır kalır, silinen taraf boşalır (HSP-10).
CREATE TABLE interview_feedbacks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    author_id BIGINT NULL,
    receiver_id BIGINT NULL,
    technical INT NOT NULL,
    communication INT NOT NULL,
    problem_solving INT NOT NULL,
    comment VARCHAR(2000) NULL,
    created_at DATETIME(6) NOT NULL,
    edited_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    -- Bir katılımcı bir oturuma en fazla bir geri bildirim bırakır.
    UNIQUE KEY uk_interview_feedbacks_session_author (session_id, author_id),
    CONSTRAINT fk_interview_feedbacks_session FOREIGN KEY (session_id)
        REFERENCES interview_sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_interview_feedbacks_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_interview_feedbacks_receiver FOREIGN KEY (receiver_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
