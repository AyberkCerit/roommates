package com.roommates.study;

import static com.roommates.study.StudySessionStatus.FINISHED;
import static com.roommates.study.StudySessionStatus.PLANNED;
import static com.roommates.study.StudySessionStatus.RUNNING;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StudySessionStatusTest {
    @Test
    void forwardTransitions_areAllowed() {
        assertThat(PLANNED.canTransitionTo(RUNNING)).isTrue();
        assertThat(RUNNING.canTransitionTo(FINISHED)).isTrue();
    }

    @Test
    void skippingOrReopening_isRejected() {
        assertThat(PLANNED.canTransitionTo(FINISHED)).isFalse();
        assertThat(FINISHED.canTransitionTo(RUNNING)).isFalse();
    }
}
