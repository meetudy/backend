package com.example.demo;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 전체 컨텍스트 부팅 테스트. <b>M3(Testcontainers) 까지 보류한다.</b>
 *
 * 왜 껐나 — M1 에서 {@code SubwayGraphConfig} 가 들어오면서
 * <b>이 앱은 DB 없이는 뜰 수 없는 앱이 됐다.</b> {@code subwayGraph} 빈이 부팅 시점에
 * {@code findAll()} 로 801 노드 / 1,900 간선을 읽어 그래프를 짓기 때문이다.
 * 버그가 아니라 설계 선택의 귀결이다 — "빈이 만들어졌다 = 표가 다 지어졌다"를 택했고,
 * 그 대가로 부팅에 DB 가 필요해졌다 (CLAUDE.md §3-3).
 *
 * 그래서 {@code application-test.yml} 의 가짜 계정으로는 이 테스트가 통과할 수 없다.
 * 고칠 방법은 셋인데 앞의 둘은 답이 아니다.
 * <ul>
 *   <li><b>가짜 계정을 진짜로 바꾼다</b> → 테스트가 로컬 도커에 의존하게 된다.
 *       "테스트는 DB 없이 돈다"는 M0 결정을 뒤집는 것이다 (question.md Q6)</li>
 *   <li><b>리포지토리를 목으로 바꾼다</b> → 통과는 하지만 아무것도 검증하지 않으면서,
 *       "부팅에 DB 가 필요하다"는 진짜 요구사항만 가린다</li>
 *   <li><b>Testcontainers 로 진짜 MySQL 을 띄운다</b> → 정답. M3 계획에 이미 있다</li>
 * </ul>
 *
 * 엔진 검증은 이 테스트가 아니라 {@code subway.engine} 의 순수 JUnit 테스트가 한다.
 * 그쪽은 Spring 도 DB 도 없이 돈다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Disabled("M1 부터 부팅에 DB 가 필요하다. M3 에서 Testcontainers 로 되살린다.")
class DemoApplicationTests {

	@Test
	void contextLoads() {
	}

}
