package com.roommates.auth;

import com.roommates.account.dto.MeResponse;
import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.RegisterRequest;
import com.roommates.auth.dto.TokenResponse;

public interface AuthService {
    MeResponse register(RegisterRequest request);

    TokenResponse login(LoginRequest request);
}
