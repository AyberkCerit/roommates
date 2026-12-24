package com.roommates.coach;

public interface CoachModel {
    /** @throws CoachUnavailableException modele ulaşılamadıysa */
    CoachModelResult generate(CoachPrompt prompt);
}
