package com.roommates.account;

import com.roommates.account.dto.AccountDeletionRequest;
import com.roommates.account.dto.MePatchRequest;
import com.roommates.account.dto.MeResponse;
import com.roommates.account.dto.PasswordChangeRequest;

public interface AccountService {
    MeResponse find(Long userId);

    MeResponse patch(Long userId, MePatchRequest request);

    void changePassword(Long userId, PasswordChangeRequest request);

    void delete(Long userId, AccountDeletionRequest request);
}
