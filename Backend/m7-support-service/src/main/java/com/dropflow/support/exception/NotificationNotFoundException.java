package com.dropflow.support.exception;

/** 404: no notification with this id, or it is for somebody else. */
public class NotificationNotFoundException extends RuntimeException {

    public NotificationNotFoundException(String id) {
        super("Notification " + id + " not found");
    }
}
