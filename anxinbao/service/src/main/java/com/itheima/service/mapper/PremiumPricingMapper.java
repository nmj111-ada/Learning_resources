package com.itheima.service.mapper;

import com.itheima.service.pojo.PremiumPricing.Quote;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

@Repository
public class PremiumPricingMapper {
    private final JdbcClient jdbc;
    private final JsonMapper json;

    public PremiumPricingMapper(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public Optional<PricingConfig> findActiveConfig(long productId) {
        return jdbc.sql("""
                SELECT s.id AS schema_id, s.schema_version, s.schema_json, a.id AS adapter_id, b.mock_config
                FROM product_pricing_schemas s
                JOIN products p ON p.id = s.product_id AND p.status = 'active'
                JOIN product_pricing_bindings b ON b.pricing_schema_id = s.id AND b.product_id = p.id
                JOIN insurer_api_adapters a ON a.id = b.adapter_id
                WHERE p.id = :productId AND s.scenario = 'premium_by_coverage'
                    AND s.status = 'active' AND b.status = 'active'
                    AND a.status = 'active' AND a.adapter_type = 'mock'
                ORDER BY s.activated_at DESC NULLS LAST, b.updated_at DESC, s.id, b.id
                LIMIT 1
                """).param("productId", productId).query((row, rowNum) -> new PricingConfig(
                row.getObject("schema_id", UUID.class), row.getString("schema_version"),
                json.readTree(row.getString("schema_json")), row.getObject("adapter_id", UUID.class),
                json.readTree(row.getString("mock_config")))).optional();
    }

    public void insertQuote(long productId, Long userId, PricingConfig config, JsonNode answers, Quote quote) {
        jdbc.sql("""
                INSERT INTO premium_quotes (id, user_id, product_id, request_params, result, total_premium,
                    pricing_mode, expires_at, pricing_schema_id, schema_version, adapter_id, answers)
                VALUES (:id, :userId, :productId, CAST(:answers AS jsonb), CAST(:result AS jsonb), :total,
                    :mode, :expiresAt, :schemaId, :version, :adapterId, CAST(:answers AS jsonb))
                """).param("id", quote.quoteId()).param("userId", userId, java.sql.Types.BIGINT)
                .param("productId", productId).param("answers", answers.toString())
                .param("result", json.writeValueAsString(quote)).param("total", quote.totalPremium())
                .param("mode", quote.pricingMode()).param("expiresAt", quote.expiresAt())
                .param("schemaId", config.schemaId()).param("version", config.schemaVersion())
                .param("adapterId", config.adapterId()).update();
    }

    public record PricingConfig(UUID schemaId, String schemaVersion, JsonNode schema, UUID adapterId,
                                JsonNode mockConfig) {
    }
}
