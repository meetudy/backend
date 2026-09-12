package com.example.demo.meeting.entity;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.CuratedPlace;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.security.SecureRandom;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 모임. 초대 코드로 접근하는 <b>참가자와 후보가 모이는 공간</b>이다.
 *
 * 이름이 {@code meeting} 이 아니라 {@code Room} 인 이유 — "만남"은 행위이고
 * 우리가 저장하는 것은 그 행위가 일어나는 공간이다 (docs/erd.md §6).
 * 패키지 이름만 CLAUDE.md 표기대로 {@code meeting} 을 유지한다.
 *
 * <h3>확정 정보가 FK 가 아니라 값 복사(스냅샷)인 이유</h3>
 * 자체 장소는 나중에 이름·주소·노출 상태가 바뀔 수 있고 Kakao 실시간 결과는 저장하지 않는다.
 * 확정은 <b>"그 시점의 사실"</b>이므로 어느 쪽도 FK로 연결하지 않고 표시값을 복사한다.
 *
 * <h3>host_token</h3>
 * 대리 입력이 있어서 "입력한 사람"이 여러 명일 수 있다. 그래서 확정 권한을
 * <b>방을 만든 사람</b>에게 준다. 이 값은 생성 응답에서만 내려주고 조회에는 싣지 않는다.
 */
@Entity
@Table(name = "room")
public class Room {

    /** 초대 코드에 쓸 문자. 사람이 옮겨 적을 수 있게 헷갈리는 글자(0/O/1/l/I)를 뺐다. */
    private static final char[] CODE_ALPHABET =
            "23456789abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private static final int CODE_LENGTH = 10;

    // ThreadLocalRandom 이 아니라 SecureRandom 이다.
    // 코드를 추측할 수 있으면 남의 모임을 훑을 수 있다.
    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, length = 16, unique = true)
    private String code;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    // 예상 인원은 진행률 표시용이다. 실제 참여 인원은 participant 행 개수로 계산한다.
    // 예상 인원 3~8명 규칙은 애플리케이션 검증과 DB CHECK 제약에서 함께 지킨다.
    @Column(name = "expected_participant_count", nullable = false)
    private Integer expectedParticipantCount;

    // MVP에서는 결과·공유 화면에 표시만 한다. 경로 계산이나 장소 영업시간 필터에는 사용하지 않는다.
    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;

    @Column(name = "host_token", nullable = false, columnDefinition = "CHAR(36)")
    private String hostToken;

    // STRING 이다. ORDINAL 로 두면 enum 순서만 바꿔도 저장된 데이터의 뜻이 바뀐다.
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RoomStatus status;

    @Column(name = "confirmed_station", length = 50)
    private String confirmedStation;

    @Enumerated(EnumType.STRING)
    @Column(name = "confirmed_place_source", length = 20)
    private ConfirmedPlaceSource confirmedPlaceSource;

    @Column(name = "confirmed_place_source_id", length = 64)
    private String confirmedPlaceSourceId;

    /** V2 호환 컬럼. 후속 정리 마이그레이션 전까지만 함께 기록한다. */
    @Column(name = "confirmed_place_kakao_id", length = 32)
    private String confirmedPlaceKakaoId;

    @Column(name = "confirmed_place_name", length = 100)
    private String confirmedPlaceName;

    @Column(name = "confirmed_place_url", length = 200)
    private String confirmedPlaceUrl;

    @Column(name = "confirmed_place_address", length = 200)
    private String confirmedPlaceAddress;

    @Column(name = "confirmed_place_latitude", precision = 10, scale = 7)
    private BigDecimal confirmedPlaceLatitude;

    @Column(name = "confirmed_place_longitude", precision = 10, scale = 7)
    private BigDecimal confirmedPlaceLongitude;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    // NOT NULL 이다. NULL 을 허용하면 그 방은 정리 배치가 영원히 안 지운다.
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** JPA 전용. 우리 코드에서는 {@link #create} 를 쓴다. */
    protected Room() {
    }

    /**
     * 새 모임을 만든다. 초대 코드와 host_token 은 여기서 생성한다.
     *
     * <b>코드 중복 처리는 서비스 몫이다.</b> UNIQUE 제약에 걸리면 재시도한다 —
     * 55글자 10자리라 충돌 확률이 극히 낮아서, 미리 조회해 확인하는 것보다
     * 부딪히면 다시 만드는 쪽이 싸다.
     */
    public static Room create(
            String title,
            int expectedParticipantCount,
            LocalDateTime scheduledAt,
            Duration ttl
    ) {
        Room room = new Room();
        room.code = randomCode();
        room.title = title;
        room.expectedParticipantCount = expectedParticipantCount;
        room.scheduledAt = scheduledAt;
        room.hostToken = UUID.randomUUID().toString();
        room.status = RoomStatus.OPEN;
        room.createdAt = LocalDateTime.now();
        room.expiresAt = room.createdAt.plus(ttl);
        return room;
    }

    private static String randomCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** V2 호출 방식과의 임시 호환. 새 코드에서는 출처별 확정 메서드를 사용한다. */
    public void confirm(String station, String placeKakaoId, String placeName, String placeUrl) {
        if (placeKakaoId == null) {
            confirmStation(station);
            return;
        }
        confirmKakaoLive(station, placeKakaoId, placeName, placeUrl, null, null, null);
    }

    /** 장소를 고르지 않고 중간역만 확정한다. 기존 장소 스냅샷은 모두 지운다. */
    public void confirmStation(String station) {
        applyConfirmation(station, null, null, null, null, null, null, null);
    }

    /** 자체 장소의 현재 기본정보를 값으로 복사한다. Room과 CuratedPlace 사이에 FK는 생기지 않는다. */
    public void confirmCuratedPlace(String station, CuratedPlace place) {
        if (place == null || place.getId() == null) {
            throw invalidConfirmation("저장된 자체 장소가 필요하다");
        }
        applyConfirmation(
                station,
                ConfirmedPlaceSource.CURATED,
                place.getId().toString(),
                place.getName(),
                place.getKakaoPlaceUrl(),
                place.getRoadAddress(),
                place.getLatitude(),
                place.getLongitude()
        );
        // 레거시 조회 코드가 남아 있는 동안만 함께 채운다.
        this.confirmedPlaceKakaoId = place.getKakaoPlaceId();
    }

    /** 저장하지 않는 Kakao 실시간 결과의 최소 표시값을 방에 복사한다. */
    public void confirmKakaoLive(
            String station,
            String kakaoPlaceId,
            String placeName,
            String placeUrl,
            String roadAddress,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        applyConfirmation(
                station,
                ConfirmedPlaceSource.KAKAO_LIVE,
                kakaoPlaceId,
                placeName,
                placeUrl,
                roadAddress,
                latitude,
                longitude
        );
        // 레거시 조회 코드가 남아 있는 동안만 함께 채운다.
        this.confirmedPlaceKakaoId = kakaoPlaceId;
    }

    private void applyConfirmation(
            String station,
            ConfirmedPlaceSource source,
            String sourceId,
            String placeName,
            String placeUrl,
            String roadAddress,
            BigDecimal latitude,
            BigDecimal longitude
    ) {
        if (station == null || station.isBlank()) {
            throw invalidConfirmation("확정역이 필요하다");
        }
        if ((latitude == null) != (longitude == null)) {
            throw invalidConfirmation("위도와 경도는 함께 입력해야 한다");
        }
        if (source != null && (sourceId == null || sourceId.isBlank()
                || placeName == null || placeName.isBlank())) {
            throw invalidConfirmation("장소 출처가 있으면 출처 ID와 장소명이 필요하다");
        }

        this.confirmedStation = station;
        this.confirmedPlaceSource = source;
        this.confirmedPlaceSourceId = sourceId;
        this.confirmedPlaceKakaoId = null;
        this.confirmedPlaceName = placeName;
        this.confirmedPlaceUrl = placeUrl;
        this.confirmedPlaceAddress = roadAddress;
        this.confirmedPlaceLatitude = latitude;
        this.confirmedPlaceLongitude = longitude;
        this.confirmedAt = LocalDateTime.now();
        this.status = RoomStatus.CONFIRMED;
    }

    private static BusinessException invalidConfirmation(String detail) {
        return new BusinessException(ErrorCode.INVALID_ROOM_CONFIRMATION, detail);
    }

    /** 방장 권한 검증 후 서비스가 호출한다. 이 값은 추천 계산에는 영향을 주지 않는다. */
    public void changeScheduledAt(LocalDateTime scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public boolean isConfirmed() {
        return status == RoomStatus.CONFIRMED;
    }

    public boolean isExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now); // 만료 시각과 정확히 같아도 만료다.
    }

    /**
     * 확정 권한 확인.
     *
     * {@code equals} 가 아니라 상수 시간 비교를 쓴다 — 문자열 비교는 첫 글자가 다르면
     * 바로 끝나므로, 응답 시간 차이로 토큰을 한 글자씩 알아낼 수 있다.
     */
    public boolean matchesHostToken(String token) {
        if (token == null || token.length() != hostToken.length()) return false;
        int diff = 0;
        for (int i = 0; i < token.length(); i++) {
            diff |= token.charAt(i) ^ hostToken.charAt(i);
        }
        return diff == 0;
    }

    public Long getId()                      { return id; }
    public String getCode()                  { return code; }
    public String getTitle()                 { return title; }
    public Integer getExpectedParticipantCount() { return expectedParticipantCount; }
    public LocalDateTime getScheduledAt()       { return scheduledAt; }
    public RoomStatus getStatus()            { return status; }
    public String getConfirmedStation()      { return confirmedStation; }
    public ConfirmedPlaceSource getConfirmedPlaceSource() { return confirmedPlaceSource; }
    public String getConfirmedPlaceSourceId(){ return confirmedPlaceSourceId; }
    public String getConfirmedPlaceKakaoId() { return confirmedPlaceKakaoId; }
    public String getConfirmedPlaceName()    { return confirmedPlaceName; }
    public String getConfirmedPlaceUrl()     { return confirmedPlaceUrl; }
    public String getConfirmedPlaceAddress() { return confirmedPlaceAddress; }
    public BigDecimal getConfirmedPlaceLatitude() { return confirmedPlaceLatitude; }
    public BigDecimal getConfirmedPlaceLongitude(){ return confirmedPlaceLongitude; }
    public LocalDateTime getConfirmedAt()    { return confirmedAt; }
    public LocalDateTime getCreatedAt()      { return createdAt; }
    public LocalDateTime getExpiresAt()      { return expiresAt; }

    /**
     * ⚠ 생성 직후 한 번만 쓴다. 응답 DTO 로 옮기고 나면 다시 노출하지 않는다.
     * getter 이름을 일부러 {@code getHostToken} 으로 두지 않은 것은,
     * 자동 직렬화(Jackson)가 이 값을 실수로 내보내지 못하게 하기 위해서다.
     */
    public String exposeHostTokenOnce() {
        return hostToken;
    }
}
