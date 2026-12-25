package com.itheima.service.mapper;

import com.itheima.service.pojo.AdminData.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Repository
public class AdminMapper {
    private static final RowMapper<Product> PRODUCT = (row, number) -> {
        var highlights = row.getArray("highlights");
        List<String> values = List.of();
        if (highlights != null) {
            try {
                values = Arrays.asList((String[]) highlights.getArray());
            } finally {
                highlights.free();
            }
        }
        return new Product(row.getLong("id"), row.getString("name"), row.getString("description"), values,
                row.getString("status"), row.getObject("updated_at", OffsetDateTime.class), row.getString("updated_by"));
    };
    private final JdbcClient jdbc;

    public AdminMapper(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Account> users(String search, long after) {
        return jdbc.sql("""
                SELECT id, username, email, display_name, role, status FROM users
                WHERE id > :after AND (strpos(lower(username), lower(:search)) > 0
                  OR strpos(lower(email), lower(:search)) > 0 OR strpos(lower(display_name), lower(:search)) > 0)
                ORDER BY id LIMIT 50
                """).param("search", search).param("after", after).query((row, number) -> new Account(row.getLong("id"),
                row.getString("username"), row.getString("email"), row.getString("display_name"),
                row.getString("role"), row.getString("status"))).list();
    }

    public List<Policy> policies(long userId, int offset) {
        return jdbc.sql("""
                SELECT p.id, p.policy_number, product.name, p.status, p.effective_at, p.expires_at
                FROM policies p JOIN products product ON product.id = p.product_id
                WHERE p.user_id = :userId ORDER BY p.created_at DESC, p.id LIMIT 50 OFFSET :offset
                """).param("userId", userId).param("offset", offset).query((row, number) -> new Policy(row.getObject("id", UUID.class),
                row.getString("policy_number"), row.getString("name"), row.getString("status"),
                row.getObject("effective_at", OffsetDateTime.class), row.getObject("expires_at", OffsetDateTime.class))).list();
    }

    public List<Product> products() {
        return jdbc.sql("""
                SELECT p.id, p.name, p.description, p.highlights, p.status, p.updated_at, u.username AS updated_by
                FROM products p LEFT JOIN users u ON u.id = p.updated_by
                WHERE p.status <> 'deleted' ORDER BY p.id
                """).query(PRODUCT).list();
    }

    public long insert(long adminId, ProductCreate input) {
        return jdbc.sql("""
                INSERT INTO products (name, category, insurer, clause_name, min_premium, description,
                                      highlights, status, updated_by)
                VALUES (:name, :category, :insurer, :clause, :premium, :description,
                        string_to_array(:highlights, chr(10)), 'inactive', :adminId)
                RETURNING id
                """).param("name", input.name()).param("category", input.category())
                .param("insurer", input.insurer()).param("clause", input.clauseName())
                .param("premium", input.minPremium()).param("description", input.description())
                .param("highlights", String.join("\n", input.highlights())).param("adminId", adminId)
                .query(Long.class).single();
    }

    public boolean changeStatus(long productId, long adminId, String status) {
        // 已删除商品不能被旧页面重新上架；历史保单仍通过原商品 ID 查到名称。
        return jdbc.sql("""
                UPDATE products SET status = :status, updated_at = CURRENT_TIMESTAMP, updated_by = :adminId
                WHERE id = :id AND status <> 'deleted'
                """).param("status", status).param("adminId", adminId).param("id", productId).update() == 1;
    }

    public boolean update(long productId, long adminId, ProductEdit edit) {
        return jdbc.sql("""
                UPDATE products SET name = :name, description = :description,
                    highlights = string_to_array(:highlights, chr(10)), status = :status,
                    updated_at = CURRENT_TIMESTAMP, updated_by = :adminId WHERE id = :id AND status <> 'deleted'
                """).param("name", edit.name()).param("description", edit.description())
                .param("highlights", String.join("\n", edit.highlights())).param("status", edit.status())
                .param("adminId", adminId).param("id", productId).update() == 1;
    }
}
