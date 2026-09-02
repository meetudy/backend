package com.example.demo.midpoint.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.midpoint.dto.MidpointResponse;
import com.example.demo.midpoint.service.MidpointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 중간지점 추천 API.
 *
 * <h3>왜 POST 가 아니라 GET 인가</h3>
 * 서버 상태를 바꾸지 않는 <b>순수 조회</b>다. 그리고 지금 이 API 의 첫 번째 목적은
 * 킥오프에서 팀원들이 <b>주소창에 자기 집 역을 넣어보는 것</b>이라
 * 브라우저로 바로 열리는 편이 훨씬 낫다. 참가자가 20명이어도 URL 길이는 문제없다.
 * 나중에 방 생성 플로우(M7)가 붙으면 그때 POST 가 따로 생긴다.
 *
 * <h3>limit / minGapSeconds 를 파라미터로 연 이유</h3>
 * <b>§9-4 가 아직 팀 미확정이다.</b> "후보 3개를 어떻게 고를 것인가 — 간격 8분은 잠정".
 * 회의에서 값을 바꿔가며 바로 비교할 수 있어야 논의가 된다.
 *
 * <b>반면 환승 배수(§9-2)는 파라미터로 못 연다.</b> 환승 페널티는 채점이 아니라 경로 선택을
 * 바꾸므로, 값이 달라지면 APSP 표를 통째로 다시 지어야 한다 (question.md Q11).
 * 그래서 그쪽은 {@code application.yml} 에 있고 재시작이 필요하다.
 */
@RestController
@RequestMapping("/api/midpoints")
@Tag(name = "중간지점", description = "참가자들의 출발역을 받아 minimax 기준 중간지점을 찾는다")
public class MidpointController {

    private final MidpointService midpointService;

    public MidpointController(MidpointService midpointService) {
        this.midpointService = midpointService;
    }

    @GetMapping
    @Operation(summary = "중간지점 찾기",
               description = """
                       "가장 오래 걸리는 사람의 시간"이 최소인 역을 찾는다 (minimax).
                       stations 는 콤마로 구분하거나 여러 번 반복해서 넘긴다.
                       예: ?stations=강남,홍대입구,노원
                       minGapSeconds 는 후보끼리 최소 간격 — 안 두면 걸어서 갈 만한 역들이 나란히 나온다 (§9-4).
                       """)
    public ApiResponse<MidpointResponse> find(
            @RequestParam List<String> stations,
            @RequestParam(defaultValue = "3") int limit,
            @RequestParam(defaultValue = "480") int minGapSeconds) {

        return ApiResponse.ok(midpointService.find(stations, limit, minGapSeconds));
    }
}
