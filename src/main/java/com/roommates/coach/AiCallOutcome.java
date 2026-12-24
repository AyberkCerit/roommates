package com.roommates.coach;

public enum AiCallOutcome {
    /** Model çağrısından önce yazılır; sınırı eşzamanlı isteklere karşı bu satır korur. */
    PENDING,
    OK,
    /** Konu notlarda yok; model çağrılmadı. */
    NO_SOURCE,
    FAILED
}
