package com.dropflow.support.notification.dto;

import java.util.List;

/** The latest notifications. {@code unread} counts all of them, not only those in {@code items}. */
public record NotificationList(List<NotificationResponse> items, long unread) {
}
