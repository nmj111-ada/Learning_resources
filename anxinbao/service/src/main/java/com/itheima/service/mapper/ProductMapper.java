package com.itheima.service.mapper;

import com.itheima.service.pojo.ProductResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
public class ProductMapper {
    private final JdbcClient jdbcClient;

    public ProductMapper(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<ProductResponse> listProducts(String category) {
        // 只查上架商品，分类为空时查询全部。
        return jdbcClient.sql("""
                SELECT id, name, clause_name, category, insurer, image_url, description,
                       min_premium, max_premium, target_group, highlights, status
                FROM public.products
                WHERE status = 'active'
                  AND (:category = '' OR category = :category)
                ORDER BY id
                """)
                .param("category", category == null ? "" : category)
                .query((row, rowNumber) -> readProduct(row))
                .list();
    }

    public Optional<ProductResponse> findActiveById(long id) {
        // 详情与列表都只对外展示上架商品。
        return jdbcClient.sql("""
                SELECT id, name, clause_name, category, insurer, image_url, description,
                       min_premium, max_premium, target_group, highlights, status
                FROM public.products
                WHERE id = :id AND status = 'active'
                """)
                .param("id", id)
                .query((row, rowNumber) -> readProduct(row))
                .optional();
    }

    private static ProductResponse readProduct(ResultSet row) throws SQLException {
        return new ProductResponse(
                row.getLong("id"),
                row.getString("name"),
                row.getString("clause_name"),
                row.getString("category"),
                row.getString("insurer"),
                row.getString("image_url"),
                row.getString("description"),
                row.getString("min_premium"),
                row.getString("max_premium"),
                row.getString("target_group"),
                readHighlights(row),
                row.getString("status")
        );
    }

    private static List<String> readHighlights(ResultSet row) throws SQLException {
        // 数据库里的 NULL 转成空列表，前端可以直接遍历。
        Array highlights = row.getArray("highlights");
        if (highlights == null) {
            return List.of();
        }
        try {
            return Arrays.asList((String[]) highlights.getArray());
        } finally {
            highlights.free();
        }
    }
}
