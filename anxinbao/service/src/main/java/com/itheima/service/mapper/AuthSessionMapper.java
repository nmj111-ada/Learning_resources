package com.itheima.service.mapper;

import com.itheima.service.pojo.AuthResponse.User;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class AuthSessionMapper {

    private static final RowMapper<User> USER_ROW = (row, number) -> new User(
            row.getLong("id"), row.getString("username"),
            row.getString("email"), row.getString("display_name"), row.getString("role"));

    private final JdbcClient jdbc;

    public AuthSessionMapper(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(long userId, String accessHash, String refreshHash) {
        jdbc.sql("""
                INSERT INTO auth_sessions (user_id, access_hash, refresh_hash, access_until, refresh_until)
                VALUES (:userId, :accessHash, :refreshHash,
                        CURRENT_TIMESTAMP + INTERVAL '15 minutes', CURRENT_TIMESTAMP + INTERVAL '7 days')
                """)
                .param("userId", userId)
                .param("accessHash", accessHash)
                .param("refreshHash", refreshHash)
                .update();
    }

    public Optional<User> rotate(String oldRefreshHash, String accessHash, String refreshHash) {
        // 更新条件包含旧令牌。并发刷新时，只有一个请求能用它更新这一行。
        return jdbc.sql("""
                UPDATE auth_sessions AS session
                SET access_hash = :accessHash, refresh_hash = :refreshHash,
                    access_until = CURRENT_TIMESTAMP + INTERVAL '15 minutes',
                    refresh_until = CURRENT_TIMESTAMP + INTERVAL '7 days'
                FROM users AS account
                WHERE session.user_id = account.id AND account.status = 'active'
                  AND session.refresh_hash = :oldRefreshHash AND session.refresh_until > CURRENT_TIMESTAMP
                RETURNING account.id, account.username, account.email, account.display_name, account.role
                """)
                .param("accessHash", accessHash)
                .param("refreshHash", refreshHash)
                .param("oldRefreshHash", oldRefreshHash)
                .query(USER_ROW)
                .optional();
    }

    public Optional<User> findByAccessHash(String accessHash) {
        return jdbc.sql("""
                SELECT account.id, account.username, account.email, account.display_name, account.role
                FROM auth_sessions AS session JOIN users AS account ON account.id = session.user_id
                WHERE session.access_hash = :accessHash AND session.access_until > CURRENT_TIMESTAMP
                  AND account.status = 'active'
                """)
                .param("accessHash", accessHash)
                .query(USER_ROW)
                .optional();
    }

    public void delete(String accessHash, String refreshHash) {
        jdbc.sql("DELETE FROM auth_sessions WHERE access_hash = :accessHash OR refresh_hash = :refreshHash")
                .param("accessHash", accessHash)
                .param("refreshHash", refreshHash)
                .update();
    }
}
