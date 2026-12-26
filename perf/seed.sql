-- Yük testi verisi (SRS §6.2): 1.000 kullanıcı, 500 oda, oda başına 200 mesaj.
-- Yalnız bu iş için açılmış bir veritabanında, uygulama tabloları kurduktan sonra çalıştırılır (docs/performans.md).
-- Veri rastgele değil aritmetikle üretilir; her kurulumda aynıdır, yalnız zamanlar çalıştırma anına göredir.
-- Kullanıcılar perf0001..perf1000, hepsinin parolası Perf.2026! (yalnız ölçüm veritabanında).

-- İçinde oda olan veritabanında durur: mysql istemcisi ilk hatada çıkar.
CREATE TEMPORARY TABLE seed_kontrol (
    oda_sayisi BIGINT NOT NULL,
    CONSTRAINT veritabaninda_oda_var CHECK (oda_sayisi = 0)
);
INSERT INTO seed_kontrol SELECT COUNT(*) FROM rooms;

SET @simdi = UTC_TIMESTAMP(6);
SET @parola = '$argon2id$v=19$m=16384,t=2,p=1$BrUnIGR/Kn7wgv5SAXCDcw$PQ7tWYUt6n+lU0IgE5kwvGHfgnY23QDqMlP8cHrOgp4';

-- 1..1000 sayıları.
CREATE TEMPORARY TABLE sayi (n INT PRIMARY KEY);
INSERT INTO sayi
WITH RECURSIVE s (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM s WHERE n < 1000)
SELECT n FROM s;

START TRANSACTION;

-- Kullanıcı k'nin id'si 10000 + k'dir.
INSERT INTO users (id, created_at, display_name, email, enabled, password, username)
SELECT 10000 + n, @simdi - INTERVAL 60 DAY, CONCAT('Perf Kullanıcı ', n), CONCAT('perf', LPAD(n, 4, '0'), '@perf.test'),
       1, @parola, CONCAT('perf', LPAD(n, 4, '0'))
FROM sayi;

INSERT INTO user_roles (user_id, role_id)
SELECT 10000 + s.n, r.id FROM sayi s JOIN roles r ON r.name = 'ROLE_USER';

-- Oda n: tip ve görünürlük altı birleşimi sırayla dolaşır. Mülakat odası 2 kişilik, 1 numaralı (izleme) odası
-- uygulamanın izin verdiği en kalabalık oda (50), diğerleri 8-32 üyeli.
CREATE TEMPORARY TABLE oda (n INT PRIMARY KEY, tip VARCHAR(20), gorunurluk VARCHAR(20), uye INT);
INSERT INTO oda
SELECT n,
       ELT(1 + (n + 2) % 3, 'WATCH', 'STUDY', 'INTERVIEW'),
       IF(n % 2 = 1, 'PUBLIC', 'PRIVATE'),
       CASE WHEN (n + 2) % 3 = 2 THEN 2 WHEN n = 1 THEN 50 ELSE 8 + n % 25 END
FROM sayi WHERE n <= 500;

-- Odanın j'inci üyesi (j = 0 sahip).
CREATE TEMPORARY TABLE uyelik (oda INT, j INT, kullanici BIGINT, PRIMARY KEY (oda, j));
INSERT INTO uyelik
SELECT o.n, s.n - 1, 10001 + (o.n * 7 + (s.n - 1) * 131) % 1000
FROM oda o JOIN sayi s ON s.n <= o.uye;

INSERT INTO rooms (id, created_at, description, max_members, name, type, visibility, owner_id, last_activity_at)
SELECT o.n, @simdi - INTERVAL 45 DAY + INTERVAL o.n MINUTE, CONCAT('Yük testi odası ', o.n),
       IF(o.tip = 'INTERVIEW', 2, 50),
       CONCAT(ELT(1 + o.n % 5, 'Algoritma', 'Film', 'Veritabanı', 'Java', 'Sunum'), ' odası ', LPAD(o.n, 3, '0')),
       o.tip, o.gorunurluk, u.kullanici, @simdi
FROM oda o JOIN uyelik u ON u.oda = o.n AND u.j = 0;

INSERT INTO room_memberships (room_id, user_id, role, joined_at)
SELECT oda, kullanici, ELT(IF(j = 0, 1, IF(j = 1, 2, 3)), 'OWNER', 'MODERATOR', 'MEMBER'),
       @simdi - INTERVAL 40 DAY + INTERVAL j MINUTE
FROM uyelik ORDER BY oda, j;

-- Oda başına 200 mesaj, iki saat arayla; id'ler gerçek hayattaki gibi odalar arasında karışık ilerler.
INSERT INTO messages (room_id, author_id, content, sent_at)
SELECT o.n, u.kullanici, CONCAT('Mesaj ', s.n, ': yarınki buluşma için notları paylaşıyorum, oda ', o.n, '.'),
       @simdi - INTERVAL (201 - s.n) * 2 HOUR + INTERVAL o.n SECOND
FROM sayi s
JOIN oda o
JOIN uyelik u ON u.oda = o.n AND u.j = (s.n * 13 + o.n) % o.uye
WHERE s.n <= 200
ORDER BY s.n, o.n;

-- İzleme odalarının video kuyruğu: 5-20 video, 1 numaralı odada sınır olan 200.
INSERT INTO video_queue_items (added_at, position, title, youtube_video_id, added_by_id, room_id)
SELECT @simdi - INTERVAL 10 DAY + INTERVAL s.n SECOND, s.n, CONCAT('Ders videosu ', s.n), 'dQw4w9WgXcQ',
       u.kullanici, o.n
FROM oda o
JOIN sayi s ON s.n <= IF(o.n = 1, 200, 5 + o.n % 16)
JOIN uyelik u ON u.oda = o.n AND u.j = s.n % o.uye
WHERE o.tip = 'WATCH'
ORDER BY o.n, s.n;

INSERT INTO playback_states (room_id, video_id, playing, position_seconds, measured_at)
SELECT room_id, id, 0, 0, @simdi FROM video_queue_items WHERE position = 1;

-- Çalışma odalarında üç bitmiş, bir planlı oturum; çalışan oturum yoktur.
INSERT INTO study_sessions (break_minutes, focus_minutes, rounds, started_at, status, title, room_id, finished_at)
SELECT 5, 25, 4,
       IF(s.n <= 3, @simdi - INTERVAL s.n DAY, NULL),
       IF(s.n <= 3, 'FINISHED', 'PLANNED'),
       CONCAT('Çalışma ', s.n, ' / oda ', o.n), o.n,
       IF(s.n <= 3, @simdi - INTERVAL s.n DAY + INTERVAL 115 MINUTE, NULL)
FROM oda o JOIN sayi s ON s.n <= 4
WHERE o.tip = 'STUDY'
ORDER BY s.n, o.n;

-- Bitmiş her oturuma sekiz üye katılmış.
INSERT INTO study_participants (session_id, user_id, joined_at, left_at)
SELECT c.id, u.kullanici, c.started_at, c.finished_at
FROM study_sessions c
JOIN uyelik u ON u.oda = c.room_id AND u.j < 8
WHERE c.status = 'FINISHED';

-- Mülakat odalarında iki tamamlanmış (karşılıklı geri bildirimli), bir planlı mülakat.
INSERT INTO interview_sessions (category, question_round1, question_round2, scheduled_at, status, topic,
                                candidate_id, interviewer_id, room_id)
SELECT IF(s.n = 2, 'BEHAVIORAL', 'TECHNICAL'), 'Bir bağlı listeyi nasıl ters çevirirsiniz?',
       IF(s.n <= 2, 'İndeks ne zaman işe yaramaz?', NULL),
       IF(s.n <= 2, @simdi - INTERVAL s.n * 3 DAY, @simdi + INTERVAL 3 DAY),
       IF(s.n <= 2, 'COMPLETED', 'SCHEDULED'), CONCAT('Konu ', s.n), a.user_id, g.user_id, o.n
FROM oda o
JOIN sayi s ON s.n <= 3
JOIN room_memberships g ON g.room_id = o.n AND g.role = 'OWNER'
JOIN room_memberships a ON a.room_id = o.n AND a.role = 'MODERATOR'
WHERE o.tip = 'INTERVIEW'
ORDER BY s.n, o.n;

INSERT INTO interview_feedbacks (session_id, author_id, receiver_id, technical, communication, problem_solving,
                                 comment, created_at)
SELECT id, interviewer_id, candidate_id, 1 + id % 5, 4, 3, 'Anlatım açıktı, sınır durumları atlandı.',
       scheduled_at + INTERVAL 1 HOUR
FROM interview_sessions WHERE status = 'COMPLETED'
UNION ALL
SELECT id, candidate_id, interviewer_id, 4, 1 + id % 5, 4, 'Sorular yerindeydi.', scheduled_at + INTERVAL 1 HOUR
FROM interview_sessions WHERE status = 'COMPLETED';

COMMIT;

ANALYZE TABLE users, user_roles, rooms, room_memberships, messages, video_queue_items, playback_states,
    study_sessions, study_participants, interview_sessions, interview_feedbacks;

SELECT (SELECT COUNT(*) FROM users) AS kullanici,
       (SELECT COUNT(*) FROM rooms) AS oda,
       (SELECT COUNT(*) FROM room_memberships) AS uyelik,
       (SELECT COUNT(*) FROM messages) AS mesaj,
       (SELECT COUNT(*) FROM video_queue_items) AS video,
       (SELECT COUNT(*) FROM study_sessions) AS calisma_oturumu,
       (SELECT COUNT(*) FROM study_participants) AS katilim,
       (SELECT COUNT(*) FROM interview_sessions) AS mulakat,
       (SELECT COUNT(*) FROM interview_feedbacks) AS geri_bildirim;
