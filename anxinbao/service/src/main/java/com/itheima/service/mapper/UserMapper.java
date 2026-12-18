package com.itheima.service.mapper;

import com.itheima.service.pojo.AuthResponse.User;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class UserMapper {

    private static final RowMapper<User> USER_ROW = (row, number) -> new User(
            row.getLong("id"), row.getString("username"),
            row.getString("email"), row.getString("display_name"), row.getString("role"));

    private final JdbcClient jdbc;

    public UserMapper(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Credentials> findActiveByUsername(String username) {
        return jdbc.sql("""
                SELECT id, username, email, display_name, role, password_hash
                FROM users WHERE username = :username AND status = 'active'
                """)
                .param("username", username)
                .query((row, number) -> new Credentials(
                        USER_ROW.mapRow(row, number), row.getString("password_hash")))
                .optional();
    }

    public Optional<User> insert(String username, String email, String displayName, String passwordHash) {
        return jdbc.sql("""
                INSERT INTO users (username, email, display_name, password_hash)
                VALUES (:username, :email, :displayName, :passwordHash)
                ON CONFLICT DO NOTHING
                RETURNING id, username, email, display_name, role
                """)
                .param("username", username)
                .param("email", email)
                .param("displayName", displayName)
                .param("passwordHash", passwordHash)
                .query(USER_ROW)
                .optional();
    }

    public record Credentials(User user, String passwordHash) {
    }
}
