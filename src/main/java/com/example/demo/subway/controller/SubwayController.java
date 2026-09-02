package com.example.demo.subway.controller;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.common.response.ApiResponse;
import com.example.demo.subway.dto.DistanceResponse;
import com.example.demo.subway.engine.ShortestPathTable;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 엔진을 눈으로 확인하기 위한 조회 API.
 *
 * 부팅 때 만들어둔 {@link ShortestPathTable} 을 <b>그냥 읽기만 한다</b> —
 * 요청마다 다익스트라를 돌리지 않는다 (CLAUDE.md §5). 그래서 조회는 배열 접근 한 번이다.
 *
 * <b>생성자 주입</b>을 쓴다. 생성자가 하나뿐이면 {@code @Autowired} 를 안 붙여도 스프링이 주입한다.
 * 필드 주입(@Autowired 를 필드에 직접)을 안 쓰는 이유는, 생성자 주입이어야
 * 필드를 {@code final} 로 둘 수 있고 <b>이 클래스가 무엇 없이는 못 만들어지는지</b>가 드러나기 때문이다.
 */
@RestController
@RequestMapping("/api/subway")
@Tag(name = "지하철 엔진", description = "부팅 시 만들어진 최단경로 표 조회 (M3 실측 대조용)")
public class SubwayController {

    private final ShortestPathTable table;

    public SubwayController(ShortestPathTable table) {
        this.table = table;
    }

    @GetMapping("/distance")
    @Operation(summary = "두 역 사이 최단경로",
               description = "seconds 는 실제 소요시간, cost 는 환승 페널티가 얹힌 경로 선택용 값이다.")
    public ApiResponse<DistanceResponse> distance(
            @RequestParam String from,
            @RequestParam String to) {

        int a = indexOrThrow(from);
        int b = indexOrThrow(to);

        return ApiResponse.ok(DistanceResponse.of(
                from, to,
                table.seconds(a, b),
                table.transfers(a, b),
                table.transferSeconds(a, b),
                table.cost(a, b)));
    }

    @GetMapping("/stations")
    @Operation(summary = "역 이름 검색",
               description = "q 를 포함하는 역 이름을 찾는다. q 가 없으면 전체 658개를 준다.")
    public ApiResponse<List<String>> stations(
            @RequestParam(required = false, defaultValue = "") String q) {

        List<String> found = table.stationNames().stream()
                .filter(name -> name.contains(q))
                .toList();
        return ApiResponse.ok(found);
    }

    /**
     * 역 이름 → 표의 인덱스. 없으면 404.
     *
     * 엔진의 {@code indexOf} 는 -1 을 돌려준다 (순수 Java 라 우리 예외를 모른다).
     * <b>-1 을 의미 있는 예외로 바꾸는 게 이 층의 일이다.</b>
     */
    private int indexOrThrow(String stationName) {
        int index = table.indexOf(stationName);
        if (index < 0) {
            throw new BusinessException(ErrorCode.STATION_NOT_FOUND, stationName);
        }
        return index;
    }
}
