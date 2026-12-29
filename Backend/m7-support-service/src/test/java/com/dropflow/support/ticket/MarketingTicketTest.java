package com.dropflow.support.ticket;

import com.dropflow.support.exception.TicketAnsweredException;
import com.dropflow.support.exception.TicketClosedException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Life of a ticket: OPEN → ANSWERED → CLOSED. */
class MarketingTicketTest {

    private static final Instant T0 = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);

    private final MarketingTicket ticket =
            new MarketingTicket("mrc_007", "merchant1", AdPlatform.TIKTOK, "Few sales", "Help", null, T0);

    @Test
    void startsOpenWithoutReply() {
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.getReplies()).isEmpty();
    }

    @Test
    void theQuestionIsEditableUntilTheFirstAnswer() {
        ticket.edit(AdPlatform.FACEBOOK, "No sales", "Help me", null, T1);
        assertThat(ticket.getSubject()).isEqualTo("No sales");
        assertThat(ticket.getUpdatedAt()).isEqualTo(T1);

        ticket.reply("support1", "Change the video", T1);

        assertThatThrownBy(() -> ticket.edit(AdPlatform.TIKTOK, "x", "y", null, T1)).isInstanceOf(TicketAnsweredException.class);
        assertThatThrownBy(ticket::requireUnanswered).isInstanceOf(TicketAnsweredException.class);
        assertThat(ticket.getSubject()).isEqualTo("No sales");
    }

    @Test
    void severalRepliesAreKeptInOrder() {
        ticket.reply("support1", "Change the video", T1);
        ticket.reply("support1", "And the price", T1.plusSeconds(5));

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ANSWERED);
        assertThat(ticket.getReplies()).extracting(TicketReply::message).containsExactly("Change the video", "And the price");
        assertThat(ticket.getUpdatedAt()).isEqualTo(T1.plusSeconds(5));
    }

    @Test
    void aClosedTicketCannotChangeAnymore() {
        ticket.close("merchant1", T1);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(ticket.getClosedBy()).isEqualTo("merchant1");
        assertThatThrownBy(() -> ticket.reply("support1", "Too late", T1)).isInstanceOf(TicketClosedException.class);
        assertThatThrownBy(() -> ticket.close("support1", T1)).isInstanceOf(TicketClosedException.class);
        assertThat(ticket.getReplies()).isEmpty();
    }
}
