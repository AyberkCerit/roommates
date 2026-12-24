package com.roommates.coach;

import com.roommates.interview.InterviewCategory;

/** Bir bilgi notunun aranabilir parçası: bir {@code ##} bölümü ya da uzun bölümün bir dilimi. */
public record KnowledgeSection(String docId, String docTitle, String section, InterviewCategory category,
                               String text) {
}
