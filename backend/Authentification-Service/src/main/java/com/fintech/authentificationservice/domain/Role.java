package com.fintech.authentificationservice.domain;

public enum Role {
    CLIENT,
    ANALYST,
    ADMIN;

    /** Vrai pour ANALYST et ADMIN. Sert à la règle ROLE_CHANGE_FORBIDDEN (pas de passage CLIENT <-> personnel). */
    public boolean isStaff() {
        return this == ANALYST || this == ADMIN;
    }
}