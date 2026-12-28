package com.dropflow.support.ticket;

import java.time.Instant;

/** One answer of the support agent, stored inside its ticket. */
public record TicketReply(String author, String message, Instant repliedAt) {
}
