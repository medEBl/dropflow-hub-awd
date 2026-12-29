package com.dropflow.support.notification;

import com.dropflow.support.notification.dto.NotificationList;
import com.dropflow.support.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "Notifications", description = "M7 - short messages for each user, made from the events of M1 to M6 (every role)")
@RestController
@RequestMapping("/api/support/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationStream stream;
    private final CurrentUser currentUser;

    @Operation(summary = "My 30 latest notifications, newest first, and how many are unread")
    @GetMapping
    public NotificationList latest() {
        return notificationService.latest();
    }

    @Operation(summary = "Live notifications (Server-Sent Events)", description = """
            The connection stays open: M7 sends an event "notification" as soon as something happens, and closes it
            when the token expires. Swagger cannot display it; use the site, or curl -N.""")
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        return stream.open(currentUser.username(), currentUser.recipients(), currentUser.sessionLeft());
    }

    @Operation(summary = "Mark all my notifications as read")
    @ApiResponse(responseCode = "204", description = "Read")
    @PutMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        notificationService.markAllRead();
    }

    @Operation(summary = "Mark one notification as read")
    @ApiResponse(responseCode = "204", description = "Read")
    @ApiResponse(responseCode = "404", description = "Not found, or not yours", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable String id) {
        notificationService.markRead(id);
    }
}
