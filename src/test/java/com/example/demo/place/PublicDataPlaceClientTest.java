package com.example.demo.place;

import com.example.demo.common.exception.*;
import com.example.demo.place.client.PublicDataPlaceClient;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.*;
import reactor.core.publisher.Mono;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

/** 실제 네트워크 없이 키 인코딩·페이지 경계·외부 오류 은닉을 검증한다. */
class PublicDataPlaceClientTest {
    private WebClient.Builder response(String json, AtomicReference<ClientRequest> captured) {
        return WebClient.builder().exchangeFunction(request -> {
            captured.set(request);
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json").body(json).build());
        });
    }

    @Test void rawAndEncodedKeysProduceSameRequestAndReadCandidate() {
        String json = """
                {"header":{"resultCode":"00","stdrYm":"202606"},
                 "body":{"pageNo":1,"totalCount":1,"items":[{"bizesId":"p1","bizesNm":"테스트 카페",
                   "rdnmAdr":"서울시 테스트로 1","lat":37.1234567,"lon":127.1234567}]}}
                """;
        for (String key : new String[]{"a+b/c=", "a%2Bb%2Fc%3D"}) {
            var captured = new AtomicReference<ClientRequest>();
            var client = new PublicDataPlaceClient(response(json, captured), "https://example.test", key);
            var result = client.findCafePage("28237", 1);
            assertTrue(captured.get().url().getRawQuery().endsWith("serviceKey=a%2Bb%2Fc%3D"));
            assertEquals("p1", result.places().getFirst().bizesId());
            assertEquals("202606", result.referenceMonth());
            assertFalse(result.hasNext());
        }
    }

    @Test void providerErrorAndMalformedResponseAreNotEmptySuccess() {
        for (String json : new String[]{"{\"header\":{\"resultCode\":\"30\"}}", "not json",
                "{\"header\":{\"resultCode\":\"00\"},\"body\":{\"items\":[],\"totalCount\":0}}"}) {
            var client = new PublicDataPlaceClient(response(json, new AtomicReference<>()), "https://example.test", "test");
            var error = assertThrows(BusinessException.class, () -> client.findCafePage("28237", 1));
            assertEquals(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, error.getErrorCode());
            assertNull(error.getCause());
        }
    }

    @Test void emptyPageIsValidAndInvalidDistrictNeverCallsProvider() {
        var captured = new AtomicReference<ClientRequest>();
        var client = new PublicDataPlaceClient(response("""
                {"header":{"resultCode":"00","stdrYm":"202606"},
                 "body":{"pageNo":1,"items":[],"totalCount":0}}
                """, captured), "https://example.test", "test");
        assertThrows(BusinessException.class, () -> client.findCafePage("28237&x=1", 1));
        assertNull(captured.get());
        assertTrue(client.findCafePage("28237", 1).places().isEmpty());
    }

    @Test void transportErrorDoesNotExposeCredentialUrl() {
        var builder = WebClient.builder().exchangeFunction(request -> Mono.error(
                new IllegalStateException("sensitive serviceKey=secret")));
        var client = new PublicDataPlaceClient(builder, "https://example.test", "test");
        var error = assertThrows(BusinessException.class, () -> client.findCafePage("28237", 1));
        assertFalse(error.getMessage().contains("secret"));
        assertNull(error.getCause());
    }
}
