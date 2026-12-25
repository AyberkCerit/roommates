-- Oda sohbeti. Yazarın hesabı silinince mesaj kalır, yazar boşalır.
CREATE TABLE messages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    room_id BIGINT NOT NULL,
    author_id BIGINT NULL,
    content VARCHAR(1000) NOT NULL,
    sent_at DATETIME(6) NOT NULL,
    edited_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    -- Sayfalı liste (yeniden eskiye) ve odayla birlikte silme.
    KEY ix_messages_room_sent (room_id, sent_at, id),
    CONSTRAINT fk_messages_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE CASCADE,
    CONSTRAINT fk_messages_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
