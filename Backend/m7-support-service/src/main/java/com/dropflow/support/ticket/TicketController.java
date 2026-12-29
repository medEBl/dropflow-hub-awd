package com.dropflow.support.ticket;

import com.dropflow.support.ticket.dto.CreateTicketRequest;
import com.dropflow.support.ticket.dto.ReplyRequest;
import com.dropflow.support.ticket.dto.TicketResponse;
import com.dropflow.support.ticket.dto.UpdateTicketRequest;
import io.swagger.v3.oas.annotations.Operation;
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

@Tag(name = "Tickets", description = "M7 - advice on ad campaigns (Facebook, Instagram, TikTok...)")
@RestController
@RequestMapping("/api/support/tickets")
@RequiredArgsConstructor
public class TicketController {

    private static final String PROBLEM_JSON = "application/problem+json";

    private final TicketService ticketService;

    @Operation(summary = "Ask for advice on an ad campaign (roles MERCHANT, ADMIN)")
    @ApiResponse(responseCode = "201", description = "Created (status OPEN)")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        TicketResponse created = ticketService.create(request);
        return ResponseEntity.created(URI.create("/api/support/tickets/" + created.id())).body(created);
    }

    @Operation(summary = "List tickets, newest first (a merchant only gets its own)")
    @GetMapping
    public List<TicketResponse> list(@RequestParam(required = false) TicketStatus status,
                                     @RequestParam(required = false) String merchantId) {
        return ticketService.list(status, merchantId);
    }

    @Operation(summary = "Get one ticket with its replies")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public TicketResponse get(@PathVariable String id) {
        return ticketService.get(id);
    }

    @Operation(summary = "Correct a question nobody answered yet (its merchant or ADMIN)")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already answered or closed",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}")
    public TicketResponse update(@PathVariable String id, @Valid @RequestBody UpdateTicketRequest request) {
        return ticketService.update(id, request);
    }

    @Operation(summary = "Delete a question nobody answered yet (its merchant or ADMIN)")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already answered or closed",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        ticketService.delete(id);
    }

    @Operation(summary = "Answer a ticket (roles SUPPORT, ADMIN)", description = "OPEN | ANSWERED -> ANSWERED")
    @ApiResponse(responseCode = "200", description = "Reply added")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The ticket is closed",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/reply")
    public TicketResponse reply(@PathVariable String id, @Valid @RequestBody ReplyRequest request) {
        return ticketService.reply(id, request.message());
    }

    @Operation(summary = "Close a ticket (its merchant, SUPPORT or ADMIN)", description = "OPEN | ANSWERED -> CLOSED")
    @ApiResponse(responseCode = "200", description = "Closed")
    @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Already closed",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/close")
    public TicketResponse close(@PathVariable String id) {
        return ticketService.close(id);
    }
}
