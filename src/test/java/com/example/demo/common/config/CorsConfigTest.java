package com.example.demo.common.config;

import com.example.demo.AppController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD;
import static org.springframework.http.HttpHeaders.ORIGIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 실제 브라우저의 CORS 사전 요청을 흉내 내 개발 주소 허용과 외부 주소 거부를 검증한다. */
@WebMvcTest(controllers = AppController.class)
@Import(CorsConfig.class)
@TestPropertySource(properties =
        "app.cors.allowed-origin-patterns=http://localhost:[*],http://172.20.*:[*],http://192.168.*:[*]")
class CorsConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void allowsExpoWebFromLocalNetwork() throws Exception {
        mockMvc.perform(options("/ping")
                        .header(ORIGIN, "http://192.168.0.23:8081")
                        .header(ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN,
                        "http://192.168.0.23:8081"))
                .andExpect(header().string(ACCESS_CONTROL_ALLOW_METHODS,
                        "GET,POST,PUT,PATCH,DELETE,OPTIONS"));
    }

    @Test
    void rejectsUnlistedWebOrigin() throws Exception {
        mockMvc.perform(options("/ping")
                        .header(ORIGIN, "https://untrusted.example")
                        .header(ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void rejectsAddressOutsideConfiguredPrivateRange() throws Exception {
        mockMvc.perform(options("/ping")
                        .header(ORIGIN, "http://172.15.0.10:8081")
                        .header(ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
