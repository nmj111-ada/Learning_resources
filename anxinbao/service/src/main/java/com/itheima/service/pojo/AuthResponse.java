package com.itheima.service.pojo;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 认证成功时返回的访问令牌和用户信息。 */
public record AuthResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("token_type") String tokenType,
        @JsonProperty("expires_in") long expiresIn,
        User user
) {
    public record User(long id, String username, String email, String displayName, String role) {
    }
}
