package com.example.demo.subway.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 지하철 노드-분리 그래프. 불변(immutable).
 *
 * 노드 = (역, 노선) 쌍. 환승은 "같은 역의 다른 노선 노드"를 잇는 간선이다.
 * 방향 그래프다 — 상·하행 소요시간이 다른 간선이 950개 중 159개 있다.
 *
 * DB id 가 연속이 아니므로(150, 151, ..., 9031, 9234) 0..N-1 인덱스로 매핑한다.
 * 그래야 거리 배열을 int[N] 으로 잡을 수 있다. Map 을 쓰면 APSP 에서 느려진다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public final class SubwayGraph {

    /** to: 도착 노드 인덱스, seconds: 실제 소요 초, transfer: 환승 간선인가 */
    public record Edge(int to, int seconds, boolean transfer) {}

    private final int[] dbIds;
    private final String[] names;
    private final String[] lines;
    private final List<List<Edge>> adjacency;
    private final Map<String, Integer> keyToIndex;
    private final int edgeCount;

    private SubwayGraph(int[] dbIds, String[] names, String[] lines,
                        List<List<Edge>> adjacency, Map<String, Integer> keyToIndex) {
        this.dbIds = dbIds;
        this.names = names;
        this.lines = lines;
        this.adjacency = adjacency;
        this.keyToIndex = keyToIndex;
        int c = 0;
        for (List<Edge> es : adjacency) c += es.size();
        this.edgeCount = c;
    }

    public int size()                 { return dbIds.length; }
    public int edgeCount()            { return edgeCount; }
    public int dbId(int i)            { return dbIds[i]; }
    public String name(int i)         { return names[i]; }
    public String line(int i)         { return lines[i]; }
    public String key(int i)          { return nodeKey(names[i], lines[i]); }
    public List<Edge> edgesFrom(int i){ return adjacency.get(i); }

    /** CLAUDE.md §3-5 의 노드 키 규칙. 실측 결과 801개 전부 유일하다. */
    public static String nodeKey(String name, String line) {
        return name + ":" + line;
    }

    /** 없으면 -1. 호출부에서 의미 있는 예외로 바꿔 던지라고 예외 대신 -1 을 준다. */
    public int indexOf(String name, String line) {
        return keyToIndex.getOrDefault(nodeKey(name, line), -1);
    }

    /**
     * 모든 간선의 방향을 뒤집은 그래프.
     * 속성 테스트용이다 — d_G(a,b) 와 d_G^T(b,a) 가 같아야 한다.
     * 방향 그래프라 "대칭성" 테스트를 못 쓰는 대신 이걸 쓴다.
     */
    public SubwayGraph transpose() {
        List<List<Edge>> rev = new ArrayList<>(size());
        for (int i = 0; i < size(); i++) rev.add(new ArrayList<>());
        for (int from = 0; from < size(); from++) {
            for (Edge e : adjacency.get(from)) {
                rev.get(e.to()).add(new Edge(from, e.seconds(), e.transfer()));
            }
        }
        List<List<Edge>> frozen = new ArrayList<>(rev.size());
        for (List<Edge> es : rev) frozen.add(Collections.unmodifiableList(es));
        return new SubwayGraph(dbIds, names, lines,
                Collections.unmodifiableList(frozen), keyToIndex);
    }

    /**
     * 한 노선만 남긴 부분그래프. 그 노선의 노드와, 그 노드끼리 잇는 간선만 남는다.
     *
     * "모두 같은 노선이면 그 노선 안에서 고르자"는 기준을 검증하는 데 쓴다.
     * 환승 간선은 서로 다른 노선을 잇는 것이므로 여기서는 전부 떨어져 나간다
     * — 즉 <b>이 그래프 위의 경로는 환승이 0회임이 보장된다.</b>
     */
    public SubwayGraph inducedByLine(String line) {
        Builder b = builder();
        for (int i = 0; i < size(); i++) {
            if (lines[i].equals(line)) b.addNode(dbIds[i], names[i], lines[i]);
        }
        for (int from = 0; from < size(); from++) {
            if (!lines[from].equals(line)) continue;
            for (Edge e : adjacency.get(from)) {
                if (!lines[e.to()].equals(line)) continue;
                b.addEdge(dbIds[from], dbIds[e.to()], e.seconds(), e.transfer());
            }
        }
        return b.build();
    }

    /** 이 역이 속한 노선들. 역명이 같은 노드가 여러 개일 수 있다. */
    public boolean hasLine(int nodeIndex, String line) {
        return lines[nodeIndex].equals(line);
    }

    public static Builder builder() { return new Builder(); }

    /**
     * 노드를 먼저 전부 넣고 간선을 넣어야 한다.
     * 간선이 참조하는 노드를 즉시 인덱스로 바꾸기 때문이다 —
     * 나중에 조용히 틀리느니 넣는 순간 터지는 편이 낫다.
     */
    public static final class Builder {
        private final List<Integer> dbIds = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<String> lines = new ArrayList<>();
        private final Map<Integer, Integer> dbIdToIndex = new HashMap<>();
        private final Map<String, Integer> keyToIndex = new HashMap<>();
        private final List<List<Edge>> adjacency = new ArrayList<>();

        public Builder addNode(int dbId, String name, String line) {
            if (dbIdToIndex.containsKey(dbId)) {
                throw new IllegalArgumentException("중복 db id: " + dbId);
            }
            String key = nodeKey(name, line);
            if (keyToIndex.containsKey(key)) {
                // nodeKey 규칙이 깨지면 여기서 잡힌다. ETL 이 바뀌면 제일 먼저 터질 자리.
                throw new IllegalArgumentException("중복 nodeKey: " + key);
            }
            int index = dbIds.size();
            dbIds.add(dbId);
            names.add(name);
            lines.add(line);
            dbIdToIndex.put(dbId, index);
            keyToIndex.put(key, index);
            adjacency.add(new ArrayList<>());
            return this;
        }

        public Builder addEdge(int fromDbId, int toDbId, int seconds, boolean transfer) {
            Integer from = dbIdToIndex.get(fromDbId);
            Integer to = dbIdToIndex.get(toDbId);
            if (from == null || to == null) {
                throw new IllegalArgumentException(
                        "간선이 존재하지 않는 노드를 참조한다: " + fromDbId + " -> " + toDbId);
            }
            if (seconds < 0) {
                // 음수 간선이 있으면 다익스트라 자체가 성립하지 않는다.
                throw new IllegalArgumentException("음수 가중치: " + seconds);
            }
            adjacency.get(from).add(new Edge(to, seconds, transfer));
            return this;
        }

        public SubwayGraph build() {
            int n = dbIds.size();
            int[] ids = new int[n];
            String[] nm = new String[n];
            String[] ln = new String[n];
            for (int i = 0; i < n; i++) {
                ids[i] = dbIds.get(i);
                nm[i] = names.get(i);
                ln[i] = lines.get(i);
            }
            List<List<Edge>> frozen = new ArrayList<>(n);
            for (List<Edge> es : adjacency) frozen.add(Collections.unmodifiableList(es));
            return new SubwayGraph(ids, nm, ln,
                    Collections.unmodifiableList(frozen),
                    Collections.unmodifiableMap(new HashMap<>(keyToIndex)));
        }
    }
}
