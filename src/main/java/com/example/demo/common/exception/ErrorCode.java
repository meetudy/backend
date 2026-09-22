package com.example.demo.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 에러 상황의 목록. <b>새 에러 상황은 반드시 여기에 먼저 추가한다</b> (CLAUDE.md §4).
 *
 * 왜 enum 인가 — 에러 코드를 문자열로 흩뿌리면 오타가 나도 컴파일이 되고,
 * 프론트와 맞춰야 할 코드 목록이 어디에 있는지 아무도 모르게 된다.
 * enum 이면 <b>가능한 에러의 전체 목록이 이 파일 하나</b>다.
 *
 * HTTP 상태코드를 여기 함께 둔 이유는, "그런 역이 없다"가 404 라는 판단이
 * 에러의 성질에 딸린 것이지 컨트롤러마다 정할 일이 아니기 때문이다.
 */
public enum ErrorCode {
    NOTIFICATION_SLACK_CONFIGURATION_INVALID(HttpStatus.INTERNAL_SERVER_ERROR, "Slack 알림 연결 설정을 확인해 주세요"),
    NOTIFICATION_MESSAGE_INVALID(HttpStatus.BAD_REQUEST, "알림 메시지 형식이 올바르지 않다"),
    NOTIFICATION_JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "알림 작업을 찾을 수 없다"),
    NOTIFICATION_PUBLISH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "알림 작업의 큐 전달을 확인하지 못했다"),
    ADMIN_LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "로그인 실패가 누적되어 일시적으로 잠겼다. 잠시 후 다시 시도해 주세요"),
    ADMIN_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "관리자 인증이 필요하거나 로그인 정보가 올바르지 않다"),
    ADMIN_FORBIDDEN(HttpStatus.FORBIDDEN, "관리자 접근 권한 또는 CSRF 토큰을 확인해 주세요"),
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "모임을 찾을 수 없다"),
    ROOM_EXPIRED(HttpStatus.GONE, "만료된 모임이다"),
    ROOM_CREATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "모임을 생성할 수 없다"),
    ROOM_NOT_OPEN(HttpStatus.CONFLICT, "참가자를 변경할 수 있는 모임 상태가 아니다"),
    PARTICIPANT_NOT_FOUND(HttpStatus.NOT_FOUND, "모임에서 참가자를 찾을 수 없다"),
    ROOM_FULL(HttpStatus.CONFLICT, "참가자는 최대 8명까지 추가할 수 있다"),
    NOT_ENOUGH_PARTICIPANTS(HttpStatus.BAD_REQUEST, "추천에는 실제 참가자가 최소 3명 필요하다"),
    DUPLICATE_NICKNAME(HttpStatus.BAD_REQUEST, "이미 사용 중인 닉네임이다"),

    /** 요청한 역 이름이 그래프에 없다. 오타이거나 우리가 다루지 않는 역. */
    STATION_NOT_FOUND(HttpStatus.NOT_FOUND, "그런 역이 없다"),

    /** 파라미터가 비었거나 형식이 틀렸다. */
    INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않다"),

    /** 장소 제안이 필수값·시설값·출처 규칙을 만족하지 않는다. */
    INVALID_PLACE_SUBMISSION(HttpStatus.BAD_REQUEST, "장소 제안 값이 올바르지 않다"),

    PLACE_ALREADY_REGISTERED(HttpStatus.CONFLICT, "이미 등록된 장소다. 시설 수정 제보를 이용해 주세요"),
    PLACE_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "조회하거나 평가할 수 있는 장소를 찾을 수 없다"),
    /** 검색 범위·페이지 내 재발견 실패이며 폐업이나 외부 장소의 부재를 뜻하지 않는다. */
    PLACE_NOT_IN_SEARCH_RESULTS(HttpStatus.NOT_FOUND, "현재 역 주변 검색에서 장소를 다시 찾지 못했다. 목록을 다시 조회해 주세요"),
    PLACE_SUBMISSION_NOT_FOUND(HttpStatus.NOT_FOUND, "장소 제안을 찾을 수 없다"),

    /** 승인 또는 반려가 끝난 장소 제안을 다시 처리하려 했다. */
    PLACE_SUBMISSION_ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 처리된 장소 제안이다"),

    /** 시설 제보가 필수값·시설값·출처 규칙을 만족하지 않는다. */
    INVALID_FACILITY_REPORT(HttpStatus.BAD_REQUEST, "시설 제보 값이 올바르지 않다"),

    /** 승인 또는 반려가 끝난 시설 제보를 다시 처리하려 했다. */
    FACILITY_REPORT_ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 처리된 시설 제보다"),

    /** 확정 장소 스냅샷의 출처·식별자·좌표 조합이 올바르지 않다. */
    INVALID_ROOM_CONFIRMATION(HttpStatus.BAD_REQUEST, "확정 장소 값이 올바르지 않다"),

    /** 예상 못 한 오류. 스택트레이스는 로그로만 남기고 클라이언트에는 안 내보낸다. */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했다"),

    /** 외부 장소 조회 실패 또는 사용할 수 없는 외부 좌표 응답. 부분 성공으로 숨기지 않는다. */
    PLACE_PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "외부 장소 정보를 가져오지 못했다"),
    WALKING_ROUTE_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "도보 경로를 불러오지 못했다. 다시 시도해 주세요");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus getStatus()         { return status; }
    public String getDefaultMessage()     { return defaultMessage; }
}

