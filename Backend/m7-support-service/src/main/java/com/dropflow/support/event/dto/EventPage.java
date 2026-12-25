package com.dropflow.support.event.dto;

import java.util.List;

/** One page of events. {@code total} counts every event matching the filters, not only this page. */
public record EventPage(List<EventResponse> items, int page, int size, long total) {
}
