package com.roommates.interview;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.interview.dto.InterviewSessionCreateRequest;
import com.roommates.interview.dto.InterviewSessionPatchRequest;
import com.roommates.interview.dto.InterviewSessionResponse;
import com.roommates.interview.dto.InterviewSessionUpdateRequest;

public interface InterviewSessionService {
    PageResponse<InterviewSessionResponse> findAll(Long roomId, InterviewStatus status, Long userId, PageQuery page);

    InterviewSessionResponse findById(Long id, Long userId);

    InterviewSessionResponse create(InterviewSessionCreateRequest request, Long userId);

    InterviewSessionResponse update(Long id, InterviewSessionUpdateRequest request, Long userId);

    InterviewSessionResponse patch(Long id, InterviewSessionPatchRequest request, Long userId);

    void delete(Long id, Long userId);
}
