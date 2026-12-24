package com.roommates.study;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.study.dto.StudySessionCreateRequest;
import com.roommates.study.dto.StudySessionPatchRequest;
import com.roommates.study.dto.StudySessionResponse;
import com.roommates.study.dto.StudySessionUpdateRequest;

public interface StudySessionService {
    PageResponse<StudySessionResponse> findAll(Long roomId, StudySessionStatus status, Long userId, PageQuery page);

    StudySessionResponse findById(Long id, Long userId);

    StudySessionResponse create(StudySessionCreateRequest request, Long userId);

    StudySessionResponse update(Long id, StudySessionUpdateRequest request, Long userId);

    StudySessionResponse patch(Long id, StudySessionPatchRequest request, Long userId);

    void delete(Long id, Long userId);
}
