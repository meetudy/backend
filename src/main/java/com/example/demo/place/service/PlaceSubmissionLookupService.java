package com.example.demo.place.service;

import com.example.demo.place.client.PublicDataPlaceClient;
import com.example.demo.place.entity.PlaceLookupStatus;
import com.example.demo.place.entity.ReviewStatus;
import com.example.demo.place.repository.PlaceSubmissionLookupRepository;
import com.example.demo.place.repository.PlaceSubmissionRepository;
import com.example.demo.place.search.PublicDataPlaceMatcher;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.*;

/** 요청 안에서만 공공 후보와 비교한다. DB 트랜잭션은 시작/결과 저장 때만 짧게 연다. */
@Service
public class PlaceSubmissionLookupService {
    private final PublicDataPlaceClient client;
    private final PlaceSubmissionLookupRepository lookups;
    private final PlaceSubmissionRepository submissions;
    private final TransactionTemplate write;
    private final List<String> districts;
    private final Duration timeout;

    public PlaceSubmissionLookupService(PublicDataPlaceClient client, PlaceSubmissionLookupRepository lookups,
            PlaceSubmissionRepository submissions, PlatformTransactionManager transactions,
            @Value("${sbiz.lookup.district-codes:}") String districtCodes,
            @Value("${sbiz.lookup.timeout:8s}") Duration timeout) {
        this.client = client;
        this.lookups = lookups;
        this.submissions = submissions;
        this.write = new TransactionTemplate(transactions);
        write.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.districts = Arrays.stream(districtCodes.split(",")).map(String::strip)
                .filter(s -> !s.isEmpty()).distinct().toList();
        if (districts.size() > 100 || districts.stream().anyMatch(s -> !s.matches("[0-9]{5}"))
                || timeout == null || timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(30)) > 0) {
            throw new IllegalArgumentException("Invalid public lookup configuration");
        }
        this.timeout = timeout;
    }

    public void process(Long id, Comparison comparison) {
        boolean started = Boolean.TRUE.equals(write.execute(tx -> {
            var lookup = lookups.findForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
            if (lookup.getStatus() != PlaceLookupStatus.WAITING) return false;
            lookup.start();
            return true;
        }));
        if (!started) return;
        Outcome outcome;
        try {
            outcome = compare(comparison);
        } catch (RuntimeException error) {
            outcome = new Outcome(PlaceLookupStatus.FAILED, null, null);
        }
        Outcome result = outcome;
        write.executeWithoutResult(tx -> {
            // 반려와 동일한 순서로 제안부터 잠근다. 처리 중 반려됐다면 후보를 반영하지 않는다.
            var submission = submissions.findForReview(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
            var lookup = lookups.findForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_SUBMISSION_NOT_FOUND));
            if (lookup.getStatus() != PlaceLookupStatus.PROCESSING) return;
            if (submission.getStatus() != ReviewStatus.PENDING || result.status() == PlaceLookupStatus.NEEDS_REVIEW) {
                lookup.needsReview();
            } else if (result.status() == PlaceLookupStatus.FAILED) {
                lookup.fail();
            } else {
                var p = result.place();
                lookup.match(p.bizesId(), p.bizesNm(), p.rdnmAdr(), p.lat().setScale(7, RoundingMode.HALF_UP),
                        p.lon().setScale(7, RoundingMode.HALF_UP), result.month());
            }
        });
    }

    private Outcome compare(Comparison comparison) {
        if (comparison == null || !validText(comparison.name(), 200) || !validText(comparison.roadAddress(), 300)
                || districts.isEmpty()) return new Outcome(PlaceLookupStatus.NEEDS_REVIEW, null, null);
        long deadline = System.nanoTime() + timeout.toNanos();
        List<PublicDataPlaceClient.Place> candidates = new ArrayList<>();
        String month = null;
        for (String district : districts) {
            int expectedTotal = -1;
            int collected = 0;
            for (int page = 1; page <= 100; page++) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
                var response = client.findCafePage(district, page, Duration.ofNanos(remaining));
                if (response.referenceMonth() == null || !response.referenceMonth().matches("[0-9]{4}(0[1-9]|1[0-2])"))
                    throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
                if (month == null) month = response.referenceMonth();
                if (!month.equals(response.referenceMonth()) || (expectedTotal >= 0 && expectedTotal != response.totalCount()))
                    throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
                expectedTotal = response.totalCount();
                candidates.addAll(response.places());
                collected += response.places().size();
                if (candidates.size() > 100000) throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
                if (!response.hasNext()) {
                    if (collected != expectedTotal) throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
                    break;
                }
                if (page == 100) throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
            }
        }
        if (System.nanoTime() >= deadline) throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        var match = PublicDataPlaceMatcher.match(comparison.name(), comparison.roadAddress(), candidates, true);
        if (match.isPresent()) {
            var p = match.get();
            if (!validText(p.bizesId(), 50) || !validText(p.bizesNm(), 200) || !validText(p.rdnmAdr(), 300)
                    || p.lat().abs().compareTo(java.math.BigDecimal.valueOf(90)) > 0
                    || p.lon().abs().compareTo(java.math.BigDecimal.valueOf(180)) > 0) {
                throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
            }
        }
        return match.isPresent() ? new Outcome(PlaceLookupStatus.MATCHED, match.get(), month)
                : new Outcome(PlaceLookupStatus.NEEDS_REVIEW, null, null);
    }

    private static boolean validText(String text, int limit) { return text != null && !text.isBlank() && text.length() <= limit; }
    /** 프론트 선택값은 미검증 힌트다. 저장하지 않으며 카카오 ID와의 실제 일치까지 인증하지 않는다. */
    public record Comparison(String name, String roadAddress) {
        @Override public String toString() { return "Comparison[redacted]"; }
    }
    private record Outcome(PlaceLookupStatus status, PublicDataPlaceClient.Place place, String month) {}
}
