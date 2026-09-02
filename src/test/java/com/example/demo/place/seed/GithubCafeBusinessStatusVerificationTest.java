package com.example.demo.place.seed;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GitHub 카페 45곳의 2026-08-31 영업 상태 조사 결과와 정규화 입력이 1:1인지 검증한다.
 *
 * <p>{@code KAKAO_LISTED}는 지도 등록이지 영업 보증이 아니다. 최근 근거나 공식 자료가 있는
 * {@code ACTIVE_EVIDENCE}와 분리해 과도한 확정을 막는다.</p>
 */
class GithubCafeBusinessStatusVerificationTest {

    private static final String NORMALIZED = "/place/github-cafe-seed-normalized.tsv";
    private static final String VERIFICATION = "/place/github-cafe-business-status-verification.tsv";

    @Test
    @DisplayName("정규화 입력 45행마다 영업 상태 조사 결과가 정확히 하나씩 있다")
    void coversEveryNormalizedSourceRowOnce() throws IOException {
        List<Row> normalized = load(NORMALIZED);
        List<Row> verification = load(VERIFICATION);

        assertEquals(45, normalized.size());
        assertEquals(45, verification.size());
        assertEquals(sourceKeys(normalized), sourceKeys(verification));
    }

    @Test
    @DisplayName("근거 강도를 구분하고 모든 영업 상태 판정을 마친다")
    void keepsEvidenceStrengthAndResolvedStatusExplicit() throws IOException {
        List<Row> rows = load(VERIFICATION);

        assertEquals(24, count(rows, "business_status", "ACTIVE_EVIDENCE"));
        assertEquals(15, count(rows, "business_status", "KAKAO_LISTED"));
        assertEquals(6, count(rows, "business_status", "CLOSED_USER_CONFIRMED"));
        assertEquals(0, count(rows, "business_status", "UNRESOLVED"));

        Row segula = rows.stream()
                .filter(row -> row.is("original_name", "카페 세굴라"))
                .findFirst()
                .orElseThrow();
        assertEquals("CLOSED_USER_CONFIRMED", segula.value("business_status"));
        assertEquals("USER_CONFIRMATION", segula.value("evidence_type"));
    }

    @Test
    @DisplayName("Cafe & Cowork 14곳은 저장소 플래그가 아니라 현재 외부 근거로 판정한다")
    void verifiesCafeAndCoworkWithCurrentEvidence() throws IOException {
        List<Row> rows = load(VERIFICATION).stream()
                .filter(row -> row.is("source_dataset", "cafeandcowork"))
                .toList();

        assertEquals(14, rows.size());
        assertTrue(rows.stream().allMatch(row -> row.is("business_status", "ACTIVE_EVIDENCE")));
        assertTrue(rows.stream().allMatch(row -> row.is("verified_at", "2026-08-31")));
        assertTrue(rows.stream().allMatch(row -> row.value("evidence_reference").startsWith("https://")));
    }

    private long count(List<Row> rows, String column, String expected) {
        return rows.stream().filter(row -> row.is(column, expected)).count();
    }

    private Set<String> sourceKeys(List<Row> rows) {
        return rows.stream()
                .map(row -> row.value("source_dataset") + "\t" + row.value("source_record"))
                .collect(Collectors.toSet());
    }

    private List<Row> load(String resource) throws IOException {
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input, "파일을 찾을 수 없다: " + resource);
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .filter(line -> !line.startsWith("#"))
                    .toList();

            assertFalse(lines.isEmpty());
            String[] headers = lines.getFirst().split("\t", -1);
            return lines.stream().skip(1).map(line -> Row.from(headers, line)).toList();
        }
    }

    private record Row(Map<String, String> values) {

        private static Row from(String[] headers, String line) {
            String[] cells = line.split("\t", -1);
            assertEquals(headers.length, cells.length, "TSV 열 개수가 다르다: " + line);

            Map<String, String> values = new LinkedHashMap<>();
            for (int i = 0; i < headers.length; i++) {
                values.put(headers[i], cells[i]);
            }
            assertEquals(headers.length, values.size(),
                    "중복된 TSV 헤더가 있다: " + Arrays.toString(headers));
            return new Row(values);
        }

        private String value(String column) {
            String value = values.get(column);
            assertNotNull(value, "필요한 열이 없다: " + column);
            return value;
        }

        private boolean is(String column, String expected) {
            return value(column).equals(expected);
        }
    }
}
