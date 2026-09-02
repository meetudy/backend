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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 정규화 계약의 검수 후보 39곳과 Flyway V6 적재 행이 서로 어긋나지 않는지 검증한다. */
class GithubCafeSeedMigrationTest {

    private static final String NORMALIZED = "/place/github-cafe-seed-normalized.tsv";
    private static final String MIGRATION =
            "/db/migration/V6__seed_github_place_submissions.sql";
    private static final Pattern SEED_KEY = Pattern.compile("(?m)^-- seed-key: (.+)$");

    @Test
    @DisplayName("V6는 폐업 6곳을 빼고 검수 후보 39곳만 정확히 적재한다")
    void seedsOnlyReviewRequiredRows() throws IOException {
        List<Row> rows = loadRows();
        String sql = loadResource(MIGRATION);

        Set<String> expectedKeys = rows.stream()
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .map(Row::sourceKey)
                .collect(Collectors.toSet());
        Set<String> hiddenKeys = rows.stream()
                .filter(row -> row.is("visibility_status", "HIDDEN"))
                .map(Row::sourceKey)
                .collect(Collectors.toSet());
        Set<String> migrationKeys = seedKeys(sql);

        assertEquals(39, expectedKeys.size());
        assertEquals(expectedKeys, migrationKeys);
        assertTrue(hiddenKeys.stream().noneMatch(migrationKeys::contains));
    }

    @Test
    @DisplayName("각 V6 행은 정규화된 상호·주소·시설값·고정 출처를 그대로 보존한다")
    void preservesNormalizedCandidateValues() throws IOException {
        List<Row> candidates = loadRows().stream()
                .filter(row -> row.is("visibility_status", "REVIEW_REQUIRED"))
                .toList();
        String sql = loadResource(MIGRATION);

        for (Row row : candidates) {
            String segment = seedSegment(sql, row.sourceKey());

            assertTrue(segment.contains(sqlString(row.value("normalized_name"))), row.sourceKey());
            assertTrue(segment.contains(sqlString(row.value("address"))), row.sourceKey());
            assertTrue(segment.contains(sqlString(row.value("power_level"))), row.sourceKey());
            assertTrue(segment.contains(sqlString(row.value("wifi_status"))), row.sourceKey());
            assertTrue(segment.contains(sqlString(row.value("evidence_reference"))), row.sourceKey());
            assertTrue(segment.contains("'SYSTEM', 'GITHUB', 'PENDING'"), row.sourceKey());
            assertTrue(segment.contains(sqlString(row.value("power_level"))
                    + ", NULL, " + sqlString(row.value("wifi_status")) + ", NULL, NULL"),
                    row.sourceKey());
        }
    }

    private Set<String> seedKeys(String sql) {
        return SEED_KEY.matcher(sql).results()
                .map(result -> result.group(1).strip())
                .collect(Collectors.toSet());
    }

    private String seedSegment(String sql, String sourceKey) {
        String marker = "-- seed-key: " + sourceKey;
        int start = sql.indexOf(marker);
        assertTrue(start >= 0, "V6에 원본 키가 없다: " + sourceKey);

        int end = sql.indexOf("\n-- seed-key: ", start + marker.length());
        return end < 0 ? sql.substring(start) : sql.substring(start, end);
    }

    private String sqlString(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    private List<Row> loadRows() throws IOException {
        String content = loadResource(NORMALIZED);
        List<String> lines = content.lines()
                .filter(line -> !line.isBlank())
                .filter(line -> !line.startsWith("#"))
                .toList();

        assertFalse(lines.isEmpty());
        String[] headers = lines.getFirst().split("\t", -1);
        return lines.stream().skip(1).map(line -> Row.from(headers, line)).toList();
    }

    private String loadResource(String resource) throws IOException {
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input, "파일을 찾을 수 없다: " + resource);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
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

        private String sourceKey() {
            return value("source_dataset") + "|" + value("source_record");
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
