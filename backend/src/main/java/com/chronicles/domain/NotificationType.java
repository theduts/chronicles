package com.chronicles.domain;

public enum NotificationType {
    INVITE_RECEIVED,
    INVITE_DECLINED,
    PLAYER_JOINED,
    PLAYER_LEFT,
    PLAYER_REMOVED,
    REVIEW_REQUESTED,
    REVIEW_APPROVED,
    REVIEW_REJECTED,
    PORTRAIT_REMOVED;

    public boolean isActionable() {
        return this == INVITE_RECEIVED || this == REVIEW_REQUESTED;
    }
}
