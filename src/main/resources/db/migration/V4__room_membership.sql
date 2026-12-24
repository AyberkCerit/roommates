-- Zamanlar UTC_TIMESTAMP ile yazılır: uygulama Instant sütunlarını UTC tutar, NOW() ise sunucunun saat dilimini verir.
CREATE TABLE room_memberships (
    id BIGINT NOT NULL AUTO_INCREMENT,
    room_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role VARCHAR(20) NOT NULL,
    joined_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_room_memberships_room_user UNIQUE (room_id, user_id),
    CONSTRAINT fk_room_memberships_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE CASCADE,
    CONSTRAINT fk_room_memberships_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO room_memberships (room_id, user_id, role, joined_at)
SELECT id, owner_id, 'OWNER', UTC_TIMESTAMP(6)
FROM rooms;

-- UNION aynı kişiyi odada bir kez bırakır; sahip zaten üyedir.
INSERT INTO room_memberships (room_id, user_id, role, joined_at)
SELECT k.room_id, k.user_id, 'MEMBER', UTC_TIMESTAMP(6)
FROM (
    SELECT room_id, interviewer_id AS user_id FROM interview_sessions
    UNION
    SELECT room_id, candidate_id FROM interview_sessions
    UNION
    SELECT room_id, added_by_id FROM video_queue_items
) k
JOIN rooms r ON r.id = k.room_id
WHERE k.user_id <> r.owner_id;

-- Eski odalar geçiş anında etkin sayılır; yoksa ilk temizlikte silinirlerdi.
ALTER TABLE rooms ADD COLUMN last_activity_at DATETIME(6) NULL;
UPDATE rooms SET last_activity_at = UTC_TIMESTAMP(6);
ALTER TABLE rooms
    MODIFY last_activity_at DATETIME(6) NOT NULL,
    DROP COLUMN closes_at;

-- Üyesi ikiden fazla olan mülakat odası sınırının üstünde kalır; üyeleri silinmez.
UPDATE rooms SET max_members = 2 WHERE type = 'INTERVIEW';
