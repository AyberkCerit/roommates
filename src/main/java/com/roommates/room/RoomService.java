package com.roommates.room;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.room.dto.RoomCreateRequest;
import com.roommates.room.dto.RoomPatchRequest;
import com.roommates.room.dto.RoomResponse;
import com.roommates.room.dto.RoomUpdateRequest;

public interface RoomService {
    PageResponse<RoomResponse> findAll(RoomSearch filter, PageQuery page);

    RoomResponse findById(Long id, Long userId);

    RoomResponse create(RoomCreateRequest request, Long userId);

    RoomResponse update(Long id, RoomUpdateRequest request, Long userId);

    RoomResponse patch(Long id, RoomPatchRequest request, Long userId);

    /** {@code admin}, isteği yapanın platform yöneticisi olduğunu söyler; yönetici her odayı silebilir. */
    void delete(Long id, Long userId, boolean admin);
}
