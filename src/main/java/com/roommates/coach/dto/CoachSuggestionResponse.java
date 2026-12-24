package com.roommates.coach.dto;

import java.util.List;

/** {@code sources} modelin yazdığı metin değildir; sunucu onu verdiği not bölümlerinden doldurur. */
public record CoachSuggestionResponse(
        String question,
        List<String> expectedPoints,
        String followUp,
        List<Source> sources,
        String notice
) {
    public record Source(String docId, String title, String section) {
    }
}
