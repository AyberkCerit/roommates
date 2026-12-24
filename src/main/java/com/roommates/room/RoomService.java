package com.roommates.room;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.room.dto.RoomCreateRequest;
import com.roommates.room.dto.RoomPatchRequest;
import com.roommates.room.dto.RoomResponse;
import com.roommates.room.dto.RoomUpdateRequest;

public interface RoomService {
    PageResponse<RoomResponse> findAll(RoomSearch filter, PageQuery page);

    RoomResponse findById(Long id);

    RoomResponse create(RoomCreateRequest request, Long userId);

    RoomResponse update(Long id, RoomUpdateRequest request);

    RoomResponse patch(Long id, RoomPatchRequest request);

    void delete(Long id);
}
