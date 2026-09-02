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
 * 두 GitHub 출처에서 고른 수도권 카페 45개의 정규화 결과가 수집 정책을 지키는지 검증한다.
 *
 * <p>이 테스트는 DB 적재 테스트가 아니다. 팀 회의 전에도 원본 수, 폐업 제외, 상호 보정,
 * 출처 고정 URL을 반복 검증할 수 있도록 정규화 파일 자체를 계약으로 둔다.</p>
 */
class GithubCafeSeedNormalizationTest {

    private static final String RESOURCE = "/place/github-cafe-seed-normalized.tsv";
    private static final String BUSINESS_VERIFICATION =
            "/place/github-cafe-business-status-verification.tsv";
    private static final String SEOUL_PERMIT_COORDINATES =
            "/place/awesome-cafe-seoul-permit-coordinates.tsv";
    private static final Set<String> CLOSED_AWESOME_CAFES = Set.of(
            "카페 캠프통",
            "공그로트",
            "자유인들",
            "트립티 뚝섬유원지자벌레점",
            "카페 동네",
            "카페 세굴라"
    );

    @Test
    @DisplayName("원본 45행을 보존하고 폐업 6행만 추천 후보에서 제외한다")
    void preservesFortyFiveRowsAndHidesSixClosedCafes() throws IOException {
        List<SeedRow> rows = loadRows();

        assertEquals(45, rows.size());
        assertEquals(31, count(rows, "source_dataset", "awesome-cafe"));
        assertEquals(14, count(rows, "source_dataset", "cafeandcowork"));
        assertEquals(39, count(rows, "visibility_status", "REVIEW_REQUIRED"));
        assertEquals(6, count(rows, "visibility_status", "HIDDEN"));

        Set<String> hiddenNames = rows.stream()
                .filter(row -> row.is("visibility_status", "HIDDEN"))
                .map(row -> row.value("normalized_name"))
                .collect(Collectors.toSet());

        assertEquals(CLOSED_AWESOME_CAFES, hiddenNames);
        assertTrue(rows.stream()
                .filter(row -> row.is("visibility_status", "HIDDEN"))
                .allMatch(row -> row.is("exclusion_reason", "USER_CONFIRMED_CLOSED")
                        && row.is("observed_at", "2026-08-31")
                        && row.value("report_status").isBlank()));
    }

    @Test
    @DisplayName("검수 후보 39곳의 표시 상호를 현재성 검증 결과와 일치시킨다")
    void mergesCurrentNamesFromBusinessVerification() throws IOException {
        List<SeedRow> rows = loadRows(RESOURCE);
        Map<String, String> currentNames = loadRows(BUSINESS_VERIFICATION).stream()
                .filter(row -> !row.is("business_status", "CLOSED_USER_CONFIRMED"))
                .collect(Collectors.toMap(
                        row -> row.value("source_record"),
                        row -> row.value("current_name")
                ));

        List<SeedRow> candidates = rows.stream()
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .toList();

        assertEquals(39, candidates.size());
        assertTrue(candidates.stream().allMatch(row -> row.value("normalized_name")
                .equals(currentNames.get(row.value("source_record")))));
        assertTrue(candidates.stream().anyMatch(row -> row.is("original_name", "엘피스")
                && row.is("normalized_name", "엘피스카페 신촌점")));
    }

    @Test
    @DisplayName("모든 추천 후보는 SYSTEM/GITHUB PENDING이며 승인값을 만들지 않는다")
    void keepsCandidatesPendingWithTraceableSources() throws IOException {
        List<SeedRow> rows = loadRows();

        List<SeedRow> candidates = rows.stream()
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .toList();

        assertTrue(candidates.stream().allMatch(row -> row.is("reporter_type", "SYSTEM")));
        assertTrue(candidates.stream().allMatch(row -> row.is("source_type", "GITHUB")));
        assertTrue(candidates.stream().allMatch(row -> row.is("report_status", "PENDING")));
        assertTrue(rows.stream().noneMatch(row -> row.is("report_status", "APPROVED")));
        assertTrue(rows.stream().allMatch(row -> row.value("evidence_reference").contains("/blob/")));

        Set<String> sourceKeys = rows.stream()
                .map(row -> row.value("source_dataset") + "\t" + row.value("source_record"))
                .collect(Collectors.toSet());
        assertEquals(rows.size(), sourceKeys.size());
    }

    @Test
    @DisplayName("출처가 뒷받침하지 않는 좌석·예약·규모 값은 추정하지 않는다")
    void doesNotInferUnsupportedFacilityValues() throws IOException {
        List<SeedRow> rows = loadRows();

        assertTrue(rows.stream().allMatch(row -> row.value("seat_level").isBlank()));
        assertTrue(rows.stream().allMatch(row -> row.value("reservation_status").isBlank()));
        assertTrue(rows.stream().allMatch(row -> row.value("size_level").isBlank()));

        Set<String> allowedPowerValues = Set.of("", "NONE", "FEW", "MANY");
        Set<String> allowedWifiValues = Set.of("", "AVAILABLE", "UNAVAILABLE");
        assertTrue(rows.stream().allMatch(row -> allowedPowerValues.contains(row.value("power_level"))));
        assertTrue(rows.stream().allMatch(row -> allowedWifiValues.contains(row.value("wifi_status"))));
    }

    @Test
    @DisplayName("Cafe & Cowork 14곳과 awesome-cafe 서울 16곳은 좌표가 있다")
    void preservesCoordinatesWithPublicSourceBoundary() throws IOException {
        List<SeedRow> rows = loadRows();

        assertTrue(rows.stream()
                .filter(row -> row.is("source_dataset", "cafeandcowork"))
                .allMatch(row -> !row.value("latitude").isBlank()
                        && !row.value("longitude").isBlank()));
        assertTrue(rows.stream()
                .filter(row -> row.is("source_dataset", "awesome-cafe"))
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .filter(row -> row.is("region", "서울"))
                .allMatch(row -> !row.value("latitude").isBlank()
                        && !row.value("longitude").isBlank()));
        assertEquals(16, rows.stream()
                .filter(row -> row.is("source_dataset", "awesome-cafe"))
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .filter(row -> !row.value("latitude").isBlank())
                .count());
        assertEquals(9, rows.stream()
                .filter(row -> row.is("source_dataset", "awesome-cafe"))
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .filter(row -> row.value("latitude").isBlank())
                .count());
    }

    @Test
    @DisplayName("awesome-cafe 서울 좌표 16곳은 공공 인허가 근거와 1:1로 연결된다")
    void tracesSeoulCoordinatesToPermitRows() throws IOException {
        List<SeedRow> rows = loadRows();
        List<SeedRow> coordinates = loadRows(SEOUL_PERMIT_COORDINATES);

        Set<String> seoulCandidateNames = rows.stream()
                .filter(row -> row.is("source_dataset", "awesome-cafe"))
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .filter(row -> row.is("region", "서울"))
                .map(row -> row.value("original_name"))
                .collect(Collectors.toSet());
        Set<String> coordinateNames = coordinates.stream()
                .map(row -> row.value("source_name"))
                .collect(Collectors.toSet());

        assertEquals(16, coordinates.size());
        assertEquals(seoulCandidateNames, coordinateNames);
        assertTrue(coordinates.stream().allMatch(row -> row.is("source_crs", "EPSG:5174")));
        assertTrue(coordinates.stream().allMatch(row -> !row.value("permit_id").isBlank()
                && !row.value("latitude").isBlank()
                && !row.value("longitude").isBlank()));
    }

    private long count(List<SeedRow> rows, String column, String value) {
        return rows.stream().filter(row -> row.is(column, value)).count();
    }

    private List<SeedRow> loadRows() throws IOException {
        return loadRows(RESOURCE);
    }

    private List<SeedRow> loadRows(String resource) throws IOException {
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input, "TSV 파일을 찾을 수 없다: " + resource);
            List<String> lines = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .filter(line -> !line.startsWith("#"))
                    .toList();

            assertFalse(lines.isEmpty());
            String[] headers = lines.getFirst().split("\t", -1);

            return lines.stream()
                    .skip(1)
                    .map(line -> SeedRow.from(headers, line))
                    .toList();
        }
    }

    private record SeedRow(Map<String, String> values) {

        private static SeedRow from(String[] headers, String line) {
            String[] cells = line.split("\t", -1);
            assertEquals(headers.length, cells.length, "TSV 열 개수가 다르다: " + line);

            Map<String, String> values = new LinkedHashMap<>();
            for (int i = 0; i < headers.length; i++) {
                values.put(headers[i], cells[i]);
            }
            assertEquals(headers.length, values.size(),
                    "중복된 TSV 헤더가 있다: " + Arrays.toString(headers));
            return new SeedRow(values);
        }

        private String value(String column) {
            String value = values.get(column);
            assertNotNull(value, "TSV에 필요한 열이 없다: " + column);
            return value;
        }

        private boolean is(String column, String expected) {
            return value(column).equals(expected);
        }
    }
}
