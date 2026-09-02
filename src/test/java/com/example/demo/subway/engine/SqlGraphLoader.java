package com.example.demo.subway.engine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V1__init_subway.sql 을 직접 읽어 SubwayGraph 를 만든다. <b>테스트 전용 유틸.</b>
 *
 * 왜 DB 를 안 쓰나 — 엔진 테스트는 Spring 도 DB 도 없이 돌아야 한다 (CLAUDE.md §4).
 * SQL 파일은 src/main/resources 에 있으므로 테스트 클래스패스에도 그대로 올라온다.
 *
 * 운영 경로는 이게 아니다. M1 에서 EdgeRepository → SubwayGraphConfig 가 DB 에서 읽어 만든다.
 * 즉 이 클래스는 "같은 그래프를 만드는 두 번째 방법"이고,
 * 나중에 둘이 같은 결과를 내는지 대조하는 데도 쓸 수 있다.
 */
public final class SqlGraphLoader {

    private static final String RESOURCE = "/db/migration/V1__init_subway.sql";

    /** (id, '역명', '노선', ... — 2번째 필드가 따옴표 문자열인 행만 노드다. */
    private static final Pattern NODE = Pattern.compile(
            "^\\s*\\((\\d+),\\s*'([^']*)',\\s*'([^']*)',",
            Pattern.MULTILINE);

    /** (from, to, seconds, 'TYPE', 'SOURCE') — 2번째 필드가 숫자인 행만 간선이다. */
    private static final Pattern EDGE = Pattern.compile(
            "^\\s*\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*'([^']*)',\\s*'([^']*)'\\)",
            Pattern.MULTILINE);

    private SqlGraphLoader() {
    }

    public static SubwayGraph load() {
        String sql = readResource();
        SubwayGraph.Builder builder = SubwayGraph.builder();

        Matcher node = NODE.matcher(sql);
        while (node.find()) {
            builder.addNode(Integer.parseInt(node.group(1)), node.group(2), node.group(3));
        }
        Matcher edge = EDGE.matcher(sql);
        while (edge.find()) {
            builder.addEdge(
                    Integer.parseInt(edge.group(1)),
                    Integer.parseInt(edge.group(2)),
                    Integer.parseInt(edge.group(3)),
                    "TRANSFER".equals(edge.group(4)));
        }
        return builder.build();
    }

    private static String readResource() {
        try (InputStream in = SqlGraphLoader.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("클래스패스에 없다: " + RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("SQL 읽기 실패: " + RESOURCE, ex);
        }
    }
}
