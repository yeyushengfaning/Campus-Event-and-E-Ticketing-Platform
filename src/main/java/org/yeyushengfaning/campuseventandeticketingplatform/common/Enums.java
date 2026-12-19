package org.yeyushengfaning.campuseventandeticketingplatform.common;

public final class Enums {

    private Enums() {
    }

    public enum Role {
        PARTICIPANT, ORGANIZER, VERIFIER, ADMIN
    }

    public enum EventStatus {
        PENDING_REVIEW, PUBLISHED, REJECTED, OFFLINE, FINISHED
    }

    public enum TicketKind {
        FREE, PAID
    }

    public enum RegistrationStatus {
        PENDING_PAYMENT, CONFIRMED, CANCELLED, WAITLISTED, EXPIRED, REFUNDED
    }

    public enum TicketStatus {
        VALID, USED, VOID
    }

    public enum OrderStatus {
        PENDING_PAYMENT, PAID, CANCELLED, REFUNDED
    }

    public enum WaitlistStatus {
        WAITING, NOTIFIED, FULFILLED, CANCELLED
    }

    public enum PendingActionStatus {
        PENDING, CONFIRMED, CANCELLED, EXPIRED
    }

    public enum NotificationType {
        REGISTRATION_SUCCESS,
        REGISTRATION_CANCELLED,
        WAITLIST_JOINED,
        WAITLIST_AVAILABLE,
        PAYMENT_SUCCESS,
        REFUND_SUCCESS,
        EVENT_CHANGED,
        EVENT_REMINDER
    }

    public enum UserStatus {
        ACTIVE, DISABLED
    }
}
