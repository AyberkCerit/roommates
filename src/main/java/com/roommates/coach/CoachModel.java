package com.roommates.coach;

import com.roommates.common.error.CoachUnavailableException;

public interface CoachModel {
    /** @throws CoachUnavailableException modele ulaşılamadıysa */
    CoachModelResult generate(CoachPrompt prompt);
}
