package com.upi.payment.model.enums;

public enum IdempotencyState {
    CLAIMED,
    SETTLED,
    REJECTED,
    FAILED
}
