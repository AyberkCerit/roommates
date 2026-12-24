package com.roommates.auth;

import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.TokenResponse;

public interface AuthService {
    TokenResponse login(LoginRequest request);
}
