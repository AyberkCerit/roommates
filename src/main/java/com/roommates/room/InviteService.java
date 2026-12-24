package com.roommates.room;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.room.dto.InviteCreateRequest;
import com.roommates.room.dto.InviteResponse;

/** Davet kodları (SRS §3.3). Bütün işlemler yalnız oda sahibi ve moderatörler içindir. */
public interface InviteService {
    /** @param request {@code null} olabilir: süresiz kod. */
    InviteResponse create(Long roomId, Long userId, InviteCreateRequest request);

    PageResponse<InviteResponse> findAll(Long roomId, Long userId, PageQuery page);

    InviteResponse findById(Long roomId, Long inviteId, Long userId);

    /** Kayıt kalır; iptal edilmiş kodu yeniden iptal etmek hata değildir. */
    void revoke(Long roomId, Long inviteId, Long userId);
}
