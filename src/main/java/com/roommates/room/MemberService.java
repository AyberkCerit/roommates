package com.roommates.room;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.room.dto.BanResponse;
import com.roommates.room.dto.MemberPatchRequest;
import com.roommates.room.dto.MemberResponse;

public interface MemberService {
    /** {@code created} yanlışsa kullanıcı zaten üyeydi ve kayıt değişmedi. */
    record JoinResult(MemberResponse member, boolean created) {
    }

    /** @param inviteCode gönderilmediyse {@code null} */
    JoinResult join(Long roomId, Long userId, String inviteCode);

    PageResponse<MemberResponse> findMembers(Long roomId, Long userId, PageQuery page);

    MemberResponse findMember(Long roomId, Long targetId, Long userId);

    MemberResponse changeRole(Long roomId, Long targetId, Long userId, MemberPatchRequest request);

    /** {@code targetId} isteği yapansa ayrılır; başkasıysa onu çıkarır ve engeller. */
    void remove(Long roomId, Long targetId, Long userId);

    PageResponse<BanResponse> findBans(Long roomId, Long userId, PageQuery page);

    void unban(Long roomId, Long targetId, Long userId);
}
