package com.company.report.access.domain;

/** authz.user_role_assignment.scope_mode: how far below its scope node a grant reaches. */
public enum ScopeMode {
    /** Exactly the scope node, not its children ({@code scope_path = node}). */
    SELF_ONLY,
    /** The scope node and everything under it ({@code scope_path <@ node}). */
    SELF_AND_CHILDREN,
    /** Every scope; the request still has to name one. */
    GLOBAL
}
