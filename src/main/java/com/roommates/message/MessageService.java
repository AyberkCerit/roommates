package com.roommates.message;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.message.dto.MessageCreateRequest;
import com.roommates.message.dto.MessagePatchRequest;
import com.roommates.message.dto.MessageResponse;

public interface MessageService {
    PageResponse<MessageResponse> findAll(Long roomId, Long userId, PageQuery page);

    MessageResponse findById(Long roomId, Long messageId, Long userId);

    MessageResponse create(Long roomId, MessageCreateRequest request, Long userId);

    MessageResponse patch(Long roomId, Long messageId, MessagePatchRequest request, Long userId);

    void delete(Long roomId, Long messageId, Long userId);
}
