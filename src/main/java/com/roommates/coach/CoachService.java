package com.roommates.coach;

import com.roommates.coach.dto.CoachRequest;
import com.roommates.coach.dto.CoachSuggestionResponse;

public interface CoachService {
    /** Yalnız oturumun o anki mülakatçısına açıktır. */
    CoachSuggestionResponse suggest(Long interviewId, CoachRequest request, Long userId);
}
