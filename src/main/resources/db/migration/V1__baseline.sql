-- 2026-12-24 tarihinde ddl-auto=update ile oluşmuş şema. Sıra, yabancı anahtar bağımlılıklarına göredir.

CREATE TABLE `roles` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(30) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKofx66keruapi6vyqpv6f2or37` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `display_name` varchar(100) NOT NULL,
  `email` varchar(100) NOT NULL,
  `enabled` bit(1) NOT NULL,
  `password` varchar(255) NOT NULL,
  `username` varchar(50) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK6dotkott2kjsp8vw4d0m25fb7` (`email`),
  UNIQUE KEY `UKr43af9ap4edm43mmtq01oddj6` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_roles` (
  `user_id` bigint NOT NULL,
  `role_id` bigint NOT NULL,
  PRIMARY KEY (`user_id`,`role_id`),
  KEY `FKh8ciramu9cc9q3qcqiv4ue8a6` (`role_id`),
  CONSTRAINT `FKh8ciramu9cc9q3qcqiv4ue8a6` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`),
  CONSTRAINT `FKhfh9dx7w3ubf1co1vdev94g3f` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `rooms` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `closes_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `max_members` int NOT NULL,
  `name` varchar(100) NOT NULL,
  `type` enum('INTERVIEW','STUDY','WATCH') NOT NULL,
  `visibility` enum('PRIVATE','PUBLIC') NOT NULL,
  `owner_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKtnhxhxjvamaungwsm0q7e010` (`owner_id`),
  CONSTRAINT `FKtnhxhxjvamaungwsm0q7e010` FOREIGN KEY (`owner_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `video_queue_items` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `added_at` datetime(6) NOT NULL,
  `position` int NOT NULL,
  `title` varchar(200) NOT NULL,
  `youtube_video_id` varchar(20) NOT NULL,
  `added_by_id` bigint NOT NULL,
  `room_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK8wuar2dl9yyi7kot958ox2ln5` (`added_by_id`),
  KEY `FKnt9o6h736ocsl5jr4t80o9v7q` (`room_id`),
  CONSTRAINT `FK8wuar2dl9yyi7kot958ox2ln5` FOREIGN KEY (`added_by_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKnt9o6h736ocsl5jr4t80o9v7q` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `study_sessions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `break_minutes` int NOT NULL,
  `focus_minutes` int NOT NULL,
  `rounds` int NOT NULL,
  `started_at` datetime(6) DEFAULT NULL,
  `status` enum('FINISHED','PLANNED','RUNNING') NOT NULL,
  `title` varchar(100) NOT NULL,
  `room_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK8jvte5mc8fg9xktco9nh09oqi` (`room_id`),
  CONSTRAINT `FK8jvte5mc8fg9xktco9nh09oqi` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `interview_sessions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `category` enum('BEHAVIORAL','TECHNICAL') NOT NULL,
  `question` varchar(500) NOT NULL,
  `scheduled_at` datetime(6) NOT NULL,
  `status` enum('COMPLETED','IN_PROGRESS','SCHEDULED') NOT NULL,
  `topic` varchar(100) NOT NULL,
  `candidate_id` bigint NOT NULL,
  `interviewer_id` bigint NOT NULL,
  `room_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKdgvxiy3lscety5o48nl8tt4o1` (`candidate_id`),
  KEY `FK6nn3529ddqbl1hlwkg76ds4wd` (`interviewer_id`),
  KEY `FKj83nadafrk6qra7q5sm0rg5vu` (`room_id`),
  CONSTRAINT `FK6nn3529ddqbl1hlwkg76ds4wd` FOREIGN KEY (`interviewer_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKdgvxiy3lscety5o48nl8tt4o1` FOREIGN KEY (`candidate_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKj83nadafrk6qra7q5sm0rg5vu` FOREIGN KEY (`room_id`) REFERENCES `rooms` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
