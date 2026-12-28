package com.dropflow.support.event;

import com.dropflow.support.event.dto.EventPage;
import com.dropflow.support.event.dto.EventStats;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Events", description = "M7 - audit log of every event sent by M1 to M6 (role ADMIN)")
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventLogService eventLogService;

    @Operation(summary = "Global audit log, newest first; every filter is optional")
    @GetMapping
    public EventPage list(
            @RequestParam(required = false) EventSource source,
            @Parameter(example = "ORDER_CONFIRMED") @RequestParam(required = false) String type,
            @RequestParam(required = false) EventLevel level,
            @Parameter(example = "99") @RequestParam(required = false) String orderId,
            @Parameter(example = "mrc_007") @RequestParam(required = false) String merchantId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return eventLogService.search(source, type, level, orderId, merchantId, page, size);
    }

    @Operation(summary = "Figures per microservice: number of events, warnings, last event, types")
    @GetMapping("/stats")
    public EventStats stats() {
        return eventLogService.stats();
    }
}
