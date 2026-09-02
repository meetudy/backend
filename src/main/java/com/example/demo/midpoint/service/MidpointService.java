package com.example.demo.midpoint.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.midpoint.dto.MidpointResponse;
import com.example.demo.subway.engine.MidpointScorer;
import com.example.demo.subway.engine.ShortestPathTable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 중간지점 계산. <b>입력 검증과 예외 변환이 이 층의 일이다.</b>
 *
 * 엔진({@code subway.engine})은 순수 Java 라 우리 {@link BusinessException} 을 모른다 (§3-2).
 * {@code IllegalArgumentException} 이나 -1 을 돌려줄 뿐이고,
 * 그걸 <b>의미 있는 에러 코드로 바꾸는 게 여기</b>다.
 *
 * DB 는 건드리지 않는다. 부팅 때 만들어둔 표를 읽는 게 전부다 (§3-1, §5).
 */
@Service
public class MidpointService {

    /** 참가자 상한. 없으면 한 요청이 658 × N 계산을 무한정 하게 된다. */
    private static final int MAX_PARTICIPANTS = 20;

    private final ShortestPathTable table;

    public MidpointService(ShortestPathTable table) {
        this.table = table;
    }

    public MidpointResponse find(List<String> stations, int limit, int minGapSeconds) {
        validate(stations, limit, minGapSeconds);

        List<MidpointScorer.Candidate> ranked = MidpointScorer.rank(table, stations);
        List<MidpointScorer.Candidate> picked =
                MidpointScorer.topDistinct(table, ranked, limit, minGapSeconds);

        return MidpointResponse.of(stations, table.size(), minGapSeconds, picked);
    }

    private void validate(List<String> stations, int limit, int minGapSeconds) {
        if (stations == null || stations.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "참가자 출발역이 없다");
        }
        if (stations.size() > MAX_PARTICIPANTS) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER,
                    "참가자는 최대 " + MAX_PARTICIPANTS + "명이다 (요청: " + stations.size() + ")");
        }
        if (limit < 1 || limit > 20) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "limit 은 1~20 이다: " + limit);
        }
        if (minGapSeconds < 0) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER,
                    "minGapSeconds 는 0 이상이다: " + minGapSeconds);
        }
        // 엔진이 던지기 전에 여기서 먼저 잡는다 — 어느 역이 문제인지 정확히 알려주려고.
        for (String station : stations) {
            if (table.indexOf(station) < 0) {
                throw new BusinessException(ErrorCode.STATION_NOT_FOUND, station);
            }
        }
    }
}
