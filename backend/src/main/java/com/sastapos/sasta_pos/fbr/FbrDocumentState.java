package com.sastapos.sasta_pos.fbr;

public enum FbrDocumentState {
    READY,
    NEEDS_ATTENTION,
    REPORTING_OFF,
    NOT_REGISTERED,
    EVIDENCE_ONLY,
    LEGACY_NOT_EVALUATED,
    SENDING,
    ACCEPTED,
    FAILED_NOT_SENT,
    REJECTED,
    OUTCOME_UNKNOWN,
    CANCELLED_BEFORE_SEND
}

