-- VIEWER ve EDITOR kalkar: herkes USER olur, yöneticiler ADMIN'i korur. Rol satırlarının sahibi artık Flyway'dir.
INSERT INTO roles (name) VALUES ('ROLE_USER');

-- Boş veritabanında henüz yoktur, dolu olanda vardır.
INSERT INTO roles (name)
SELECT 'ROLE_ADMIN' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE name = 'ROLE_ADMIN');

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.name = 'ROLE_USER';

DELETE ur
FROM user_roles ur
JOIN roles r ON r.id = ur.role_id
WHERE r.name IN ('ROLE_VIEWER', 'ROLE_EDITOR');

DELETE FROM roles WHERE name IN ('ROLE_VIEWER', 'ROLE_EDITOR');
