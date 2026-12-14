package com.itheima.service.mapper;

import com.itheima.service.pojo.CustomerBusiness.Claim;
import com.itheima.service.pojo.CustomerBusiness.Order;
import com.itheima.service.pojo.CustomerBusiness.Policy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class CustomerBusinessMapper {
    private final JdbcClient jdbc;

    public CustomerBusinessMapper(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insertOrder(long userId, UUID id, UUID quoteId, String key, UUID planId, UUID itemId) {
        jdbc.sql("""
                INSERT INTO orders (id, user_id, order_number, idempotency_key, items, quote_ids, total_premium)
                SELECT :id, q.user_id, :number, :key,
                       jsonb_build_array(jsonb_build_object('product_id', p.id, 'product_name', p.name, 'plan_id', CAST(:planId AS uuid), 'item_id', CAST(:itemId AS uuid))),
                       ARRAY[q.id], q.total_premium
                FROM premium_quotes q JOIN products p ON p.id = q.product_id
                WHERE q.id = :quoteId AND q.user_id = :userId AND q.expires_at > CURRENT_TIMESTAMP
                  AND (CAST(:planId AS uuid) IS NULL OR EXISTS (
                      SELECT 1 FROM insurance_plan_items i JOIN insurance_plans ip ON ip.id = i.plan_id
                      WHERE ip.user_id = :userId AND ip.id = :planId AND i.id = :itemId
                        AND i.product_id = q.product_id AND i.status = 'uninsured'
                  ))
                  AND q.pricing_mode = 'mock_adapter' AND p.status = 'active'
                ON CONFLICT (idempotency_key) DO NOTHING
                """).param("id", id).param("number", "ORD-" + id).param("key", key)
                .param("planId", planId, java.sql.Types.OTHER).param("itemId", itemId, java.sql.Types.OTHER)
                .param("quoteId", quoteId).param("userId", userId).update();
    }

    public List<Order> findOrders(long userId, UUID id, String key) {
        return jdbc.sql("""
                SELECT id, order_number, items -> 0 ->> 'product_name' AS product_name, total_premium,
                       status, created_at
                FROM orders WHERE user_id = :userId AND (CAST(:id AS uuid) IS NULL OR id = :id)
                  AND (CAST(:key AS text) IS NULL OR idempotency_key = :key)
                ORDER BY created_at DESC, id
                """).param("userId", userId).param("id", id, java.sql.Types.OTHER)
                .param("key", key, java.sql.Types.VARCHAR)
                .query((row, index) -> new Order(row.getObject("id", UUID.class), row.getString("order_number"),
                        row.getString("product_name"), row.getBigDecimal("total_premium"), row.getString("status"),
                        row.getObject("created_at", OffsetDateTime.class))).list();
    }

    public record PlanLink(UUID planId, UUID itemId) {
    }

    public PlanLink findPlanLink(long userId, UUID id) {
        return jdbc.sql("""
                SELECT CAST(items -> 0 ->> 'plan_id' AS uuid) AS plan_id,
                       CAST(items -> 0 ->> 'item_id' AS uuid) AS item_id
                FROM orders WHERE user_id = :userId AND id = :id AND starts_with(idempotency_key, 'demo-quote:')
                """).param("userId", userId).param("id", id).query((row, index) -> new PlanLink(
                row.getObject("plan_id", UUID.class), row.getObject("item_id", UUID.class))).optional().orElse(null);
    }

    public int updatePendingOrder(long userId, UUID id, String status, String requiredKeyPrefix) {
        return jdbc.sql("""
                UPDATE orders SET status = :status, updated_at = CURRENT_TIMESTAMP
                WHERE user_id = :userId AND id = :id AND status = 'pending_payment'
                  AND (CAST(:prefix AS text) IS NULL OR starts_with(idempotency_key, :prefix))
                """).param("userId", userId).param("id", id).param("status", status)
                .param("prefix", requiredKeyPrefix, java.sql.Types.VARCHAR).update();
    }

    // 终身保障没有固定到期日。未提供保障期限选项的演示产品沿用一年。
    public int insertDemoPolicy(long userId, UUID orderId) {
        return jdbc.sql("""
                INSERT INTO policies (id, user_id, product_id, policy_number, status, effective_at, expires_at)
                SELECT o.id, o.user_id, q.product_id, :number, 'active', CURRENT_TIMESTAMP,
                       CASE WHEN q.answers ->> 'coverage.coverage_period' = 'lifetime' THEN NULL
                            ELSE CURRENT_TIMESTAMP + INTERVAL '1 year' END
                FROM orders o JOIN premium_quotes q ON q.id = o.quote_ids[1] AND q.user_id = o.user_id
                WHERE o.id = :id AND o.user_id = :userId AND o.status = 'completed'
                """).param("userId", userId).param("id", orderId).param("number", "POL-DEMO-" + orderId).update();
    }

    public List<Policy> findPolicies(long userId, UUID id) {
        return jdbc.sql("""
                SELECT po.id, po.policy_number, p.name, po.status, po.effective_at, po.expires_at,
                       COALESCE(q.answers ->> 'coverage.coverage_period' = 'lifetime', FALSE) AS lifetime_coverage
                FROM policies po JOIN products p ON p.id = po.product_id
                LEFT JOIN orders o ON o.id = po.id AND o.user_id = po.user_id
                    AND starts_with(o.idempotency_key, 'demo-quote:') AND po.policy_number = 'POL-DEMO-' || o.id
                LEFT JOIN premium_quotes q ON q.id = o.quote_ids[1] AND q.user_id = po.user_id
                WHERE po.user_id = :userId AND (CAST(:id AS uuid) IS NULL OR po.id = :id)
                ORDER BY po.effective_at DESC, po.id
                """).param("userId", userId).param("id", id, java.sql.Types.OTHER)
                .query((row, index) -> new Policy(row.getObject("id", UUID.class), row.getString("policy_number"),
                        row.getString("name"), row.getString("status"), row.getObject("effective_at", OffsetDateTime.class),
                        row.getObject("expires_at", OffsetDateTime.class), row.getBoolean("lifetime_coverage"))).list();
    }

    public List<Claim> findClaims(long userId, UUID id) {
        return jdbc.sql("""
                SELECT c.id, c.policy_id, c.claim_number, p.name, c.claim_type, c.amount, c.description,
                       c.status, c.submitted_at, c.updated_at
                FROM claims c LEFT JOIN products p ON p.id = c.product_id
                WHERE c.user_id = :userId AND (CAST(:id AS uuid) IS NULL OR c.id = :id)
                ORDER BY c.updated_at DESC, c.id
                """).param("userId", userId).param("id", id, java.sql.Types.OTHER)
                .query((row, index) -> new Claim(row.getObject("id", UUID.class), row.getObject("policy_id", UUID.class),
                        row.getString("claim_number"), row.getString("name"), row.getString("claim_type"),
                        row.getBigDecimal("amount"), row.getString("description"), row.getString("status"),
                        row.getObject("submitted_at", OffsetDateTime.class), row.getObject("updated_at", OffsetDateTime.class))).list();
    }
}
