-- İzleme odasının ortak oynatma durumu (VID-08, GVN-03). Satır ilk yüklemede oluşur; video silinirse boşalır.
CREATE TABLE playback_states (
    room_id BIGINT NOT NULL,
    video_id BIGINT NULL,
    playing BIT NOT NULL,
    position_seconds DOUBLE NOT NULL,
    measured_at DATETIME(6) NOT NULL,
    PRIMARY KEY (room_id),
    CONSTRAINT fk_playback_states_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE CASCADE,
    CONSTRAINT fk_playback_states_video FOREIGN KEY (video_id) REFERENCES video_queue_items (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
