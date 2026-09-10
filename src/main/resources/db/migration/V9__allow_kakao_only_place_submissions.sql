-- 사용자 선택은 카카오 기본정보 저장 허용을 뜻하지 않는다. ID·링크와 직접 입력 시설만 접수한다.
-- 기존 제출 원문은 유지하고 컬럼 추가 없이 이름·주소의 NULL만 허용한다.
ALTER TABLE place_submission
    MODIFY submitted_name VARCHAR(100) NULL,
    MODIFY submitted_road_address VARCHAR(200) NULL;
