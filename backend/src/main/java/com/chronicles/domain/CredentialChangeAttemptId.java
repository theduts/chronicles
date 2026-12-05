package com.chronicles.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class CredentialChangeAttemptId implements Serializable {

    private UUID userId;
    private String kind;

    public CredentialChangeAttemptId() {
    }

    public CredentialChangeAttemptId(UUID userId, String kind) {
        this.userId = userId;
        this.kind = kind;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CredentialChangeAttemptId that)) return false;
        return Objects.equals(userId, that.userId) && Objects.equals(kind, that.kind);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, kind);
    }
}
