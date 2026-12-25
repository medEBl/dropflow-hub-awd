package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.ProduitsClient;
import com.dropflow.echangesservice.client.dto.StockDeduction;
import com.dropflow.echangesservice.client.dto.StockRestock;
import com.dropflow.echangesservice.integration.StockMover.Result;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What M6 sends to M1, and how it reads M1's refusals. */
class StockMoverTest {

    private final ProduitsClient m1 = mock(ProduitsClient.class);
    private StockMover mover;

    /** Runs the call, and the fallback on any exception, like the real breaker. */
    private static final CircuitBreaker BREAKER = new CircuitBreaker() {
        @Override
        public <T> T run(Supplier<T> call, Function<Throwable, T> fallback) {
            try {
                return call.get();
            } catch (RuntimeException e) {
                return fallback.apply(e);
            }
        }
    };

    @BeforeEach
    void setUp() {
        CircuitBreakerFactory<?, ?> factory = mock(CircuitBreakerFactory.class);
        when(factory.create(anyString())).thenReturn(BREAKER);
        mover = new StockMover(m1, factory);
    }

    private static FeignException m1Answers(int status, String body) {
        Request request = Request.create(Request.HttpMethod.PUT, "/api/products/prd_1/deduct", Map.of(), null,
                StandardCharsets.UTF_8, null);
        return FeignException.errorStatus("deduct", Response.builder().status(status).request(request)
                .headers(Map.of()).body(body, StandardCharsets.UTF_8).build());
    }

    @Test
    void sendsTheReferenceThatMakesBothCallsSafeToRepeat() {
        assertThat(mover.deduct("prd_1", "TEE-L", 2, "exchange-19-1")).isEqualTo(Result.DONE);
        assertThat(mover.restock("prd_1", "TEE-M", 2, "exchange-19-1")).isEqualTo(Result.DONE);

        verify(m1).deduct("prd_1", new StockDeduction("exchange-19-1", "TEE-L", 2));
        verify(m1).restock("prd_1", new StockRestock("TEE-M", 2, "exchange-19-1"));
    }

    @Test
    void notEnoughStockIsAnAnswerNotAFailure() {
        doThrow(m1Answers(409, "{\"code\":\"INSUFFICIENT_STOCK\"}")).when(m1).deduct(anyString(), any());
        assertThat(mover.deduct("prd_1", "TEE-L", 1, "ref")).isEqualTo(Result.INSUFFICIENT_STOCK);
    }

    @Test
    void anyOtherRefusalOrFailureIsUnavailable() {
        doThrow(m1Answers(409, "{\"code\":\"DEDUCTION_IN_PROGRESS\"}")).when(m1).deduct(anyString(), any());
        assertThat(mover.deduct("prd_1", "TEE-L", 1, "ref")).isEqualTo(Result.UNAVAILABLE);

        doThrow(m1Answers(503, "")).when(m1).restock(anyString(), any());
        assertThat(mover.restock("prd_1", "TEE-M", 1, "ref")).isEqualTo(Result.UNAVAILABLE);
    }

    @Test
    void returnedItemUnknownToM1DoesNotBlockTheApproval() {
        doThrow(m1Answers(404, "")).when(m1).restock(anyString(), any());
        assertThat(mover.restock("prd_1", "TEE-M", 1, "ref")).isEqualTo(Result.DONE);
    }
}
