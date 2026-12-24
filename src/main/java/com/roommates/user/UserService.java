package com.roommates.user;

import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.user.dto.UserCreateRequest;
import com.roommates.user.dto.UserPatchRequest;
import com.roommates.user.dto.UserResponse;
import com.roommates.user.dto.UserUpdateRequest;

public interface UserService {
    void seedDefaultUsers(String adminPassword,
                          String aysePassword,
                          String mehmetPassword,
                          String inactivePassword);

    PageResponse<UserResponse> findAll(Boolean enabled, PageQuery page);

    UserResponse findById(Long id);

    UserResponse create(UserCreateRequest request);

    UserResponse update(Long id, UserUpdateRequest request);

    UserResponse patch(Long id, UserPatchRequest request);

    void delete(Long id);
}
