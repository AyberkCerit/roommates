-- ddl-auto=update enum(...) sütunlarını genişletmiyor; yeni durum eklenebilsin diye VARCHAR'a geçilir.
ALTER TABLE rooms
    MODIFY type VARCHAR(20) NOT NULL,
    MODIFY visibility VARCHAR(20) NOT NULL;

ALTER TABLE study_sessions
    MODIFY status VARCHAR(20) NOT NULL;

ALTER TABLE interview_sessions
    MODIFY category VARCHAR(20) NOT NULL,
    MODIFY status VARCHAR(20) NOT NULL;
