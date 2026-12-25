package com.roommates.study;

/** {@code PHASE_CHANGED}: oturum bu evreye geçti. */
public record PhaseChanged(Long sessionId, StudyPhase phase) {
}
