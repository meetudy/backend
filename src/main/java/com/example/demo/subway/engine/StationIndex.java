package com.example.demo.subway.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 역명 → 그 역이 가진 노드들의 인덱스.
 *
 * 왜 필요한가 — 그래프는 (역, 노선) 단위로 쪼개져 있지만
 * <b>사용자는 역 단위로 말한다.</b> "상봉에서 만나자"는 7호선 승강장인지 경춘선 승강장인지를
 * 지정하지 않는다.
 *
 * 이 구분을 안 하면 상봉 같은 3중 환승역은 "참가자 전원이 같은 승강장에 도착하라"는
 * 조건이 붙어서 실제보다 14분이나 불리하게 평가된다. 중간지점 후보는 대부분 환승역이므로,
 * 가장 중요한 후보들만 골라서 깎아내리는 셈이 된다.
 *
 * <h3>이름이 같다고 같은 역이 아니다 — 동명이역</h3>
 * <b>양평(5호선, 영등포)과 양평(경의·중앙선, 경기 양평군)은 53km 떨어진 다른 곳이다.</b>
 * 이름으로만 묶으면 둘이 한 역이 되어 <b>순간이동</b>이 생긴다. 실제로 이런 답이 나왔다:
 * <pre>
 *   참가자 [아신, 우장산] → 1위 "양평" 최악 11분   (진짜 답은 왕십리 52분)
 *   아신은 경의·중앙선 양평에, 우장산은 5호선 양평에 도착한다 — 둘은 만날 수 없다.
 * </pre>
 *
 * 그래서 이름이 아니라 <b>환승 간선으로 이어졌는지</b>로 묶는다.
 * ETL 이 두 양평 사이에 환승 간선을 만들지 않았다는 것 자체가 "다른 역"이라는 신호다.
 * 실측 결과 다중 노드 역 121개 중 갈라지는 것은 양평 하나뿐이다.
 *
 * 갈라진 역만 {@code 양평(5호선)} 처럼 노선을 덧붙인다. 나머지 657개는 이름 그대로다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public final class StationIndex {

    /** 순위·목록에 쓰는 대표 이름. 갈라진 역만 노선이 붙는다. */
    private final Map<String, int[]> canonical;
    /** 조회용. 대표 이름 + 별칭(항상 노선을 붙인 형태)을 함께 받는다. */
    private final Map<String, int[]> lookup;
    private final List<String> names;

    private StationIndex(Map<String, int[]> canonical, Map<String, int[]> lookup) {
        this.canonical = canonical;
        this.lookup = lookup;
        this.names = List.copyOf(canonical.keySet());
    }

    public static StationIndex of(SubwayGraph graph) {
        // TreeMap 으로 모아 이름순 고정 → 같은 점수일 때 순위가 실행마다 흔들리지 않는다.
        Map<String, List<Integer>> byName = new TreeMap<>();
        for (int i = 0; i < graph.size(); i++) {
            byName.computeIfAbsent(graph.name(i), k -> new ArrayList<>()).add(i);
        }

        Map<String, int[]> canonical = new TreeMap<>();
        Map<String, int[]> lookup = new HashMap<>();
        byName.forEach((name, nodes) -> {
            List<List<Integer>> groups = splitByTransferConnectivity(graph, nodes);
            boolean ambiguous = groups.size() > 1;
            for (List<Integer> group : groups) {
                int[] arr = toArray(group);
                String suffixed = name + "(" + lineLabel(graph, group) + ")";
                canonical.put(ambiguous ? suffixed : name, arr);
                lookup.put(ambiguous ? suffixed : name, arr);
                // 접미사 형태는 갈라지지 않은 역도 받아준다.
                //
                // 왜 필요한가 — 표시 이름은 "이 그래프 안에서 모호한가"에 따라 달라진다.
                // 경의·중앙선만 뽑은 부분그래프에서는 양평이 하나뿐이라 이름이 그냥 "양평"이지만,
                // 전체 그래프에서는 "양평(경의·중앙선)"이다.
                // 별칭이 없으면 두 인덱스 사이에서 이름을 주고받을 수 없다.
                lookup.putIfAbsent(suffixed, arr);
            }
        });
        return new StationIndex(
                Collections.unmodifiableMap(new LinkedHashMap<>(canonical)),
                Collections.unmodifiableMap(lookup));
    }

    /**
     * 같은 이름의 노드들을 <b>환승 간선으로 이어진 덩어리</b>별로 나눈다.
     *
     * 환승으로 갈아탈 수 있으면 물리적으로 같은 역이고, 못 갈아타면 다른 역이다.
     * 좌표를 쓰지 않는 이유는 "몇 m 안이면 같은 역인가" 하는 임의의 기준을 세워야 하기 때문이다.
     * 환승 간선은 ETL 이 이미 내린 판단이라 기준을 새로 만들 필요가 없다.
     */
    private static List<List<Integer>> splitByTransferConnectivity(SubwayGraph graph, List<Integer> nodes) {
        if (nodes.size() == 1) return List.of(nodes);

        Map<Integer, Integer> parent = new HashMap<>();
        for (int n : nodes) parent.put(n, n);
        for (int n : nodes) {
            for (SubwayGraph.Edge e : graph.edgesFrom(n)) {
                if (e.transfer() && parent.containsKey(e.to())) {
                    parent.put(find(parent, n), find(parent, e.to()));
                }
            }
        }
        Map<Integer, List<Integer>> groups = new TreeMap<>();
        for (int n : nodes) {
            groups.computeIfAbsent(find(parent, n), k -> new ArrayList<>()).add(n);
        }
        return List.copyOf(groups.values());
    }

    private static int find(Map<Integer, Integer> parent, int x) {
        while (parent.get(x) != x) x = parent.get(x);
        return x;
    }

    /** 덩어리가 가진 노선들. 보통 하나다. 숫자 노선은 "5" 가 아니라 "5호선" 으로 읽기 쉽게 만든다. */
    private static String lineLabel(SubwayGraph graph, List<Integer> group) {
        TreeSet<String> lines = new TreeSet<>();
        for (int n : group) lines.add(readable(graph.line(n)));
        return String.join("/", lines);
    }

    private static String readable(String line) {
        return line.chars().allMatch(Character::isDigit) ? line + "호선" : line;
    }

    private static int[] toArray(List<Integer> list) {
        int[] arr = new int[list.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = list.get(i);
        return arr;
    }

    public int size()            { return names.size(); }
    public List<String> names()  { return names; }
    public boolean contains(String stationName) { return lookup.containsKey(stationName); }

    public int[] nodesOf(String stationName) {
        int[] nodes = lookup.get(stationName);
        if (nodes != null) return nodes;

        // 갈라진 역을 맨이름으로 부르면 어느 쪽인지 알 수 없다. 후보를 알려준다.
        List<String> options = names.stream()
                .filter(n -> n.startsWith(stationName + "("))
                .toList();
        if (!options.isEmpty()) {
            throw new IllegalArgumentException(
                    "같은 이름의 역이 여럿이다. 하나를 골라라: " + String.join(", ", options));
        }
        throw new IllegalArgumentException("그런 역이 없다: " + stationName);
    }
}
