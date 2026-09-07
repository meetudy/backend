package com.example.demo.place.controller;

import com.example.demo.common.exception.*;
import com.example.demo.place.dto.PlaceResponse;
import com.example.demo.place.service.PlaceService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** DB 없이 실제 MVC 매핑·응답 봉투·실패 상태 코드를 확인한다. */
class PlaceControllerTest {
    @Test void successAndBusinessErrorsUseApiEnvelope() throws Exception {
        var service = mock(PlaceService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new PlaceController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(service.find("왕십리")).thenReturn(new PlaceResponse("왕십리",800,List.of()));
        mvc.perform(get("/api/stations/{stationName}/places","왕십리"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.radiusMeters").value(800))
                .andExpect(jsonPath("$.data.places").isArray()).andExpect(jsonPath("$.error").doesNotExist());
        when(service.find("없는역")).thenThrow(new BusinessException(ErrorCode.STATION_NOT_FOUND));
        mvc.perform(get("/api/stations/{stationName}/places","없는역"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("STATION_NOT_FOUND"));
        when(service.find("왕십리")).thenThrow(new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE));
        mvc.perform(get("/api/stations/{stationName}/places","왕십리"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("PLACE_PROVIDER_UNAVAILABLE"));
    }
}
