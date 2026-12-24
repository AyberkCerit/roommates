package com.roommates.coach;

import java.util.List;

import com.roommates.interview.InterviewCategory;

/**
 * Modele giden her şey. {@code topic} ve {@code focus} kullanıcı metnidir ve {@link UserText#clean}'den geçmiş
 * olmalıdır; {@code focus} verilmediyse boştur.
 */
public record CoachPrompt(String topic, InterviewCategory category, CoachLevel level, String focus,
                          List<KnowledgeSection> sections) {
}
