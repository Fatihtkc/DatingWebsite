package com.datingapp.backend.enums;

public enum StaffActionType {
    HIRED,
    UPDATED,
    /** The login address changed (recorded instead of UPDATED). */
    EMAIL_CHANGED,
    REMOVED,
    TWO_FACTOR_RESET
}
