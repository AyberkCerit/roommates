package com.roommates.interview;

/** Sıra anlamlıdır: durum yalnız bildirim sırasındaki bir sonrakine geçer (MUL-06). */
public enum InterviewStatus {
    SCHEDULED,
    ROUND_1,
    ROUND_2,
    COMPLETED;

    public boolean canTransitionTo(InterviewStatus next) {
        return next.ordinal() == ordinal() + 1;
    }
}
