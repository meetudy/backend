package com.example.demo.place.client;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** 검증된 공공데이터 시군구별 카페 조회를 한 페이지씩 수행한다. 매칭·저장은 호출자의 책임이다. */
@Component
public class PublicDataPlaceClient {
    private final WebClient client;
    private final String baseUrl;
    private final String encodedKey;

    public PublicDataPlaceClient(WebClient.Builder builder,
            @Value("${sbiz.base-url:https://apis.data.go.kr}") String baseUrl,
            @Value("${sbiz.api-key:${SBIZ_API_KEY:}}") String key) {
        // 공공 응답은 1000건 단위라 기본 256KB보다 크다. 공유 builder는 변경하지 않고 상한을 둔다.
        this.client = builder.clone().codecs(config -> config.defaultCodecs().maxInMemorySize(8 * 1024 * 1024)).build();
        this.baseUrl = baseUrl;
        // 이미 인코딩된 키와 원문 키를 모두 지원한다. 원문의 +를 공백으로 바꾸지 않는다.
        try {
            String decoded = URLDecoder.decode(key.strip().replace("+", "%2B"), StandardCharsets.UTF_8);
            this.encodedKey = URLEncoder.encode(decoded, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Invalid public-data key encoding");
        }
    }

    /**
     * 외부 응답 대기는 10초로 제한한다. 반복 페이지 조회와 재시도는 자동으로 하지 않는다.
     * districtCode는 호출자가 독립적으로 정한 공공 행정구역 코드다. 카카오 상호/주소를 전송하지 않는다.
     * 한 페이지 결과는 전체 후보를 뜻하지 않는다. hasNext가 true인데 일치 후보를 확정하지 않는다.
     */
    public Page findCafePage(String districtCode, int page) {
        return findCafePage(districtCode, page, Duration.ofSeconds(10));
    }

    /** 전체 비교 작업에 남은 시간만 사용한다. 페이지마다 제한 시간을 다시 늘리지 않는다. */
    public Page findCafePage(String districtCode, int page, Duration remaining) {
        if (districtCode == null || !districtCode.matches("[0-9]{5}") || page < 1 || page > 100) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        if (remaining == null || remaining.isNegative() || remaining.isZero() || encodedKey.isBlank()) throw unavailable();
        try {
            // URI를 직접 넘겨 serviceKey가 WebClient에서 다시 인코딩되지 않게 한다.
            URI uri = URI.create(baseUrl + "/B553077/api/open/sdsc2/storeListInDong"
                    + "?divId=signguCd&key=" + districtCode
                    + "&indsSclsCd=I21201&numOfRows=1000&pageNo=" + page
                    + "&type=json&serviceKey=" + encodedKey);
            Response response = client.get().uri(uri).retrieve().bodyToMono(Response.class)
                    .timeout(remaining.compareTo(Duration.ofSeconds(10)) < 0 ? remaining : Duration.ofSeconds(10)).block();
            if (response == null || response.header() == null || !"00".equals(response.header().resultCode())
                    || response.body() == null || response.body().items() == null
                    || response.body().totalCount() == null || response.body().totalCount() < 0
                    || response.body().pageNo() == null || response.body().pageNo() != page
                    || response.body().items().size() > 1000
                    || response.body().items().stream().anyMatch(p -> p == null || p.bizesId() == null
                        || p.bizesId().isBlank() || p.bizesNm() == null || p.bizesNm().isBlank())) {
                throw unavailable();
            }
            return new Page(response.header().stdrYm(), page, response.body().totalCount(),
                    (long) page * 1000 < response.body().totalCount(), List.copyOf(response.body().items()));
        } catch (RuntimeException exception) {
            // 원인 예외에 인증 URL이 포함될 수 있어 메시지·cause를 전달하거나 기록하지 않는다.
            throw unavailable();
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
    }

    public record Page(String referenceMonth, int page, int totalCount, boolean hasNext, List<Place> places) {}
    public record Place(String bizesId, String bizesNm, String brchNm, String rdnmAdr,
                        BigDecimal lat, BigDecimal lon) {}
    public record Header(String resultCode, String stdrYm) {}
    public record Body(List<Place> items, Integer totalCount, Integer pageNo) {}
    public record Response(Header header, Body body) {}
}
