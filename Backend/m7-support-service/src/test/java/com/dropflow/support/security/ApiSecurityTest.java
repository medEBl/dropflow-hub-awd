package com.dropflow.support.security;

import com.dropflow.support.event.EventController;
import com.dropflow.support.event.EventLogService;
import com.dropflow.support.notification.NotificationController;
import com.dropflow.support.notification.NotificationService;
import com.dropflow.support.notification.NotificationStream;
import com.dropflow.support.ticket.TicketController;
import com.dropflow.support.ticket.TicketService;
import com.dropflow.support.ticket.dto.TicketResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static com.dropflow.support.TestTokens.ADMIN;
import static com.dropflow.support.TestTokens.AGENT;
import static com.dropflow.support.TestTokens.MERCHANT_1;
import static com.dropflow.support.TestTokens.SUPPORT;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may call what, and what a bad request answers. No MongoDB and no RabbitMQ needed. */
@WebMvcTest({TicketController.class, EventController.class, NotificationController.class})
@Import({SecurityConfig.class, ProblemDetailsAuthHandlers.class})
class ApiSecurityTest {

    private static final String TICKETS = "/api/support/tickets";
    private static final String NEW_TICKET = "{\"platform\":\"TIKTOK\",\"subject\":\"Few sales\",\"message\":\"Help\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TicketService ticketService;

    @MockitoBean
    private EventLogService eventLogService;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private NotificationStream notificationStream;

    @MockitoBean
    private CurrentUser currentUser;

    @BeforeEach
    void setUp() {
        when(ticketService.create(any())).thenReturn(
                new TicketResponse("t1", "mrc_007", "merchant1", null, null, null, null, null, null, null, null, null, null));
    }

    private int code(RequestPostProcessor who, String method, String path, String body) throws Exception {
        var request = switch (method) {
            case "POST" -> post(path);
            case "PUT" -> put(path);
            default -> get(path);
        };
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request.with(who)).andReturn().getResponse().getStatus();
    }

    private void expect(String method, String path, String body, int admin, int support, int merchant, int agent) throws Exception {
        String call = method + " " + path;
        org.assertj.core.api.Assertions.assertThat(new int[]{code(ADMIN, method, path, body), code(SUPPORT, method, path, body),
                code(MERCHANT_1, method, path, body), code(AGENT, method, path, body)})
                .as(call + " [admin, support, merchant, agent]").containsExactly(admin, support, merchant, agent);
    }

    @Test
    void eachRoleCanOnlyDoItsOwnActions() throws Exception {
        expect("POST", TICKETS, NEW_TICKET, 201, 403, 201, 403);
        expect("GET", TICKETS, null, 200, 200, 200, 403);
        expect("GET", TICKETS + "/t1", null, 200, 200, 200, 403);
        expect("PUT", TICKETS + "/t1/reply", "{\"message\":\"ok\"}", 200, 200, 403, 403);
        expect("PUT", TICKETS + "/t1/close", null, 200, 200, 200, 403);
        expect("GET", "/api/support/notifications", null, 200, 200, 200, 200);
        expect("PUT", "/api/support/notifications/n1/read", null, 204, 204, 204, 204);
        expect("GET", "/api/events", null, 200, 403, 403, 403);
        expect("GET", "/api/events/stats", null, 200, 403, 403, 403);
    }

    @Test
    void withoutTokenTheAnswerIs401ProblemDetails() throws Exception {
        mvc.perform(get("/api/support/notifications/stream")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/events"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/unauthorized"));
    }

    @Test
    void anInvalidTicketAnswers400WithTheFields() throws Exception {
        mvc.perform(post(TICKETS).with(MERCHANT_1).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\" \",\"message\":\"Help\",\"dailyBudget\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/validation-error"))
                .andExpect(jsonPath("$.errors.platform").exists())
                .andExpect(jsonPath("$.errors.subject").exists())
                .andExpect(jsonPath("$.errors.dailyBudget").exists());

        mvc.perform(post(TICKETS).with(MERCHANT_1).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"MYSPACE\",\"subject\":\"a\",\"message\":\"b\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/malformed-request"));

        mvc.perform(put(TICKETS + "/t1/reply").with(SUPPORT).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.message").exists());
    }

    @Test
    void aWrongFilterAnswers400() throws Exception {
        mvc.perform(get("/api/events?source=M9").with(ADMIN)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/invalid-parameter"));
        mvc.perform(get("/api/events?size=5000").with(ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/events?page=-1").with(ADMIN)).andExpect(status().isBadRequest());
    }
}
