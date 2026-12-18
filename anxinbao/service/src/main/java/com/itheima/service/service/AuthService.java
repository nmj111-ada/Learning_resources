package com.itheima.service.service;

import com.itheima.service.pojo.AuthResponse;
import com.itheima.service.pojo.AuthResponse.User;

import java.time.Duration;

public interface AuthService {

    Duration REFRESH_LIFETIME = Duration.ofDays(7);

    /** 校验注册信息并创建账号，成功后为新用户签发登录会话。 */
    IssuedSession register(String username, String email, String password, String displayName);

    /** 校验启用账号的用户名和密码，通过后签发登录会话。 */
    IssuedSession login(String username, String password, boolean adminLogin);

    /** 校验当前会话是否有管理员权限，并返回管理员信息。 */
    User requireAdmin(String accessToken);

    /** 使用有效的刷新令牌换发访问令牌和刷新令牌，旧令牌随即失效。 */
    IssuedSession refresh(String oldRefreshToken);

    /** 根据有效的访问令牌查询当前登录用户。 */
    User currentUser(String accessToken);

    /** 撤销访问令牌或刷新令牌对应的会话，允许重复调用。 */
    void logout(String accessToken, String refreshToken);

    record IssuedSession(AuthResponse body, String refreshToken) {
    }
}
