package com.itheima.service.mapper;

import com.itheima.service.pojo.InsurancePlan;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class InsurancePlanMapper {
    private final JdbcClient jdbc;

    public InsurancePlanMapper(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insertPlan(long userId, UUID id, String name, String summary) {
        jdbc.sql("INSERT INTO insurance_plans(id, user_id, plan_name, summary) VALUES (:id, :userId, :name, :summary)")
                .param("id", id).param("userId", userId).param("name", name)
                .param("summary", summary, java.sql.Types.VARCHAR).update();
    }

    public int insertActiveItem(UUID planId, long productId, int priority, String reason) {
        return jdbc.sql("""
                INSERT INTO insurance_plan_items(id, plan_id, product_id, priority, recommendation_reason)
                SELECT :id, :planId, id, :priority, :reason FROM products WHERE id = :productId AND status = 'active'
                """).param("id", UUID.randomUUID()).param("planId", planId).param("productId", productId)
                .param("priority", priority).param("reason", reason, java.sql.Types.VARCHAR).update();
    }

    public List<InsurancePlan> findOwnedPlans(long userId, UUID planId) {
        return jdbc.sql("""
                SELECT id, plan_name, summary, status, annual_premium_budget
                FROM insurance_plans WHERE user_id = :userId AND (CAST(:planId AS uuid) IS NULL OR id = :planId)
                ORDER BY updated_at DESC, id
                """).param("userId", userId).param("planId", planId, java.sql.Types.OTHER)
                .query((row, rowNum) -> new InsurancePlan(row.getObject("id", UUID.class), row.getString("plan_name"),
                        row.getString("summary"), row.getString("status"), row.getBigDecimal("annual_premium_budget"),
                        List.of())).list();
    }

    public List<InsurancePlan.Item> findItems(UUID planId) {
        return jdbc.sql("""
                SELECT id, plan_id, product_id, priority, recommendation_reason, annual_premium_budget, status
                FROM insurance_plan_items WHERE plan_id = :planId ORDER BY priority, id
                """).param("planId", planId).query((row, rowNum) -> new InsurancePlan.Item(row.getObject("id", UUID.class),
                row.getObject("plan_id", UUID.class), row.getLong("product_id"), row.getInt("priority"),
                row.getString("recommendation_reason"), row.getBigDecimal("annual_premium_budget"),
                row.getString("status"))).list();
    }

    public Optional<UUID> lockOwnedPlan(long userId, UUID planId) {
        return jdbc.sql("SELECT id FROM insurance_plans WHERE id = :id AND user_id = :userId FOR UPDATE")
                .param("id", planId).param("userId", userId).query(UUID.class).optional();
    }

    public int markInsured(UUID planId, UUID itemId) {
        return jdbc.sql("""
                UPDATE insurance_plan_items SET status = 'insured', updated_at = CURRENT_TIMESTAMP
                WHERE plan_id = :planId AND id = :itemId AND status = 'uninsured'
                """).param("planId", planId).param("itemId", itemId).update();
    }

    public void refreshStatus(UUID planId) {
        jdbc.sql("""
                UPDATE insurance_plans SET status = CASE WHEN EXISTS (
                    SELECT 1 FROM insurance_plan_items WHERE plan_id = :planId AND status = 'uninsured'
                ) THEN 'applying' ELSE 'insured' END, updated_at = CURRENT_TIMESTAMP
                WHERE id = :planId
                """).param("planId", planId).update();
    }
}
