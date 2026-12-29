package com.dropflow.echangesservice.controller;

import com.dropflow.echangesservice.exception.ExchangeNotFoundException;
import com.dropflow.echangesservice.security.CurrentUser;
import com.dropflow.echangesservice.dto.ApproveRequest;
import com.dropflow.echangesservice.dto.CancelRequest;
import com.dropflow.echangesservice.dto.CreateExchangeRequest;
import com.dropflow.echangesservice.dto.ExchangeResponse;
import com.dropflow.echangesservice.dto.ExchangeStatusResponse;
import com.dropflow.echangesservice.dto.InspectionRequest;
import com.dropflow.echangesservice.dto.RejectRequest;
import com.dropflow.echangesservice.dto.UpdateExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import com.dropflow.echangesservice.service.ExchangeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@Tag(name = "Exchanges", description = "M6 - exchange requests and return inspections")
@RestController
@RequestMapping("/api/exchanges")
@RequiredArgsConstructor
public class ExchangeController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final ExchangeService exchangeService;
    private final CurrentUser currentUser;

    @Operation(summary = "Open an exchange request for a delivered order line")
    @ApiResponse(responseCode = "201", description = "Created (status PENDING_VERIFICATION)")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "An open request already exists for this order and product",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<ExchangeResponse> create(@Valid @RequestBody CreateExchangeRequest request) {
        String merchantId = currentUser.merchantScope().orElse(request.merchantId());
        ExchangeResponse created = exchangeService.create(
                request.withActor(currentUser.actor(request.requestedBy(), "requestedBy"), merchantId));
        return ResponseEntity.created(location(created.id())).body(created);
    }

    @Operation(summary = "List exchange requests, newest first; every filter is optional")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Unknown status value",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public List<ExchangeResponse> list(
            @Parameter(example = "PENDING_VERIFICATION") @RequestParam(required = false) ExchangeStatus status,
            @Parameter(example = "ord_10452") @RequestParam(required = false) String orderId,
            @Parameter(example = "mrc_007") @RequestParam(required = false) String merchantId) {
        return exchangeService.findAll(status, orderId, currentUser.merchantScope().orElse(merchantId));
    }

    @Operation(summary = "Get one exchange request (with its inspection, if any)")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public ExchangeResponse get(@PathVariable Long id) {
        return visible(id);
    }

    @Operation(summary = "Correct a request before the inspection",
            description = "Only while PENDING_VERIFICATION. The order, the returned item and the merchant never change.")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(responseCode = "400", description = "Validation error, or quantity above what was bought",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already inspected, decided or cancelled",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}")
    public ExchangeResponse update(@PathVariable Long id, @Valid @RequestBody UpdateExchangeRequest request) {
        visible(id);
        return exchangeService.update(id, request);
    }

    @Operation(summary = "Delete a request opened by mistake",
            description = "Only while PENDING_VERIFICATION. To keep a trace, cancel it instead.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already inspected, decided or cancelled",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        visible(id);
        exchangeService.delete(id);
    }

    @Operation(summary = "Record the physical inspection of the returned item",
            description = "PENDING_VERIFICATION -> INSPECTED. restockEligible=true requires an INTACT_* condition.")
    @ApiResponse(responseCode = "201", description = "Inspection recorded")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Not in PENDING_VERIFICATION (already inspected, decided or cancelled)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/inspect")
    public ResponseEntity<ExchangeStatusResponse> inspect(@PathVariable Long id,
                                                          @Valid @RequestBody InspectionRequest request) {
        InspectionRequest signed = request.withInspector(currentUser.actor(request.inspectorAgentId(), "inspectorAgentId"));
        return ResponseEntity.created(location(id)).body(exchangeService.inspect(id, signed));
    }

    @Operation(summary = "Approve the exchange and trigger the reshipment", description = "INSPECTED -> APPROVED")
    @ApiResponse(responseCode = "200", description = "Approved")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Not INSPECTED, or modified concurrently",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Order could not be verified: commandes-service unavailable (S6)",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/approve")
    public ExchangeStatusResponse approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest request) {
        return exchangeService.approve(id, request.withDecidedBy(currentUser.actor(request.decidedBy(), "decidedBy")));
    }

    @Operation(summary = "Reject the exchange (e.g. item damaged by the customer)",
            description = "PENDING_VERIFICATION | INSPECTED -> REJECTED; a reason is mandatory")
    @ApiResponse(responseCode = "200", description = "Rejected")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already in a final status",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/reject")
    public ExchangeStatusResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request) {
        return exchangeService.reject(id, request.withDecidedBy(currentUser.actor(request.decidedBy(), "decidedBy")));
    }

    @Operation(summary = "Cancel the request before inspection", description = "PENDING_VERIFICATION -> CANCELLED")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already inspected or decided",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/cancel")
    public ExchangeStatusResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        visible(id);
        return exchangeService.cancel(id, request.withCancelledBy(currentUser.actor(request.cancelledBy(), "cancelledBy")));
    }

    /** A merchant only sees its own exchanges: someone else's is answered 404, as if it did not exist. */
    private ExchangeResponse visible(Long id) {
        ExchangeResponse exchange = exchangeService.findById(id);
        currentUser.merchantScope()
                .filter(own -> !own.equals(exchange.merchantId()))
                .ifPresent(other -> {
                    throw new ExchangeNotFoundException(id);
                });
        return exchange;
    }

    /** Location header points at the public path, valid through the gateway too. */
    private static URI location(Long id) {
        return URI.create("/api/exchanges/" + id);
    }
}
