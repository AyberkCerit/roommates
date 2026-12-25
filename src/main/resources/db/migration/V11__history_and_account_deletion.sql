-- Silinen odanın ve hesabın ardından geçmiş kalır (ODA-11, HSP-10).
-- Vizeden gelen kullanıcı yabancı anahtarları silmeyi engelliyordu; artık silinen kişi veritabanında boşalır.
ALTER TABLE interview_sessions
    DROP FOREIGN KEY FK6nn3529ddqbl1hlwkg76ds4wd,
    DROP FOREIGN KEY FKdgvxiy3lscety5o48nl8tt4o1;

ALTER TABLE interview_sessions
    MODIFY room_id BIGINT NULL,
    MODIFY interviewer_id BIGINT NULL,
    MODIFY candidate_id BIGINT NULL,
    -- Yalnız odası silinen oturumda doludur.
    ADD room_name VARCHAR(100) NULL,
    ADD CONSTRAINT fk_interview_sessions_interviewer FOREIGN KEY (interviewer_id)
        REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_interview_sessions_candidate FOREIGN KEY (candidate_id)
        REFERENCES users (id) ON DELETE SET NULL;

ALTER TABLE video_queue_items
    DROP FOREIGN KEY FK8wuar2dl9yyi7kot958ox2ln5;

ALTER TABLE video_queue_items
    MODIFY added_by_id BIGINT NULL,
    ADD CONSTRAINT fk_video_queue_items_added_by FOREIGN KEY (added_by_id)
        REFERENCES users (id) ON DELETE SET NULL;

-- Oturumu silinen odayla giden katılımlar oturumdan ayrılır; kişi ve oturum başına tek satır kalır.
ALTER TABLE study_participants
    MODIFY session_id BIGINT NULL,
    ADD room_name VARCHAR(100) NULL,
    ADD session_title VARCHAR(100) NULL,
    ADD focus_seconds BIGINT NULL;
