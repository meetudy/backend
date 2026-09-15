-- 사진은 DB에 저장한다. 기존 메모는 공개 설명으로 복사하지 않는다.
ALTER TABLE place_submission ADD COLUMN submitted_description TEXT NULL;
ALTER TABLE curated_place ADD COLUMN description TEXT NULL;
CREATE TABLE place_submission_photo (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 submission_id BIGINT NOT NULL,
 display_order INT NOT NULL,
 image_data MEDIUMBLOB NOT NULL,
 CONSTRAINT fk_submission_photo FOREIGN KEY (submission_id) REFERENCES place_submission(id) ON DELETE RESTRICT,
 CONSTRAINT uk_submission_photo_order UNIQUE (submission_id, display_order),
 CONSTRAINT chk_submission_photo_order CHECK (display_order BETWEEN 1 AND 5),
 CONSTRAINT chk_submission_photo_size CHECK (OCTET_LENGTH(image_data) BETWEEN 1 AND 5000000)
) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
