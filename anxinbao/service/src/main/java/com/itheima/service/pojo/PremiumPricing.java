package com.itheima.service.pojo;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class PremiumPricing {
    private PremiumPricing() {
    }

    public record Template(@JsonProperty("schema_version") String schemaVersion, JsonNode schema) {
    }

    public record QuoteInput(@JsonProperty("schema_version") String schemaVersion, JsonNode answers) {
    }

    public record Quote(@JsonProperty("quote_id") UUID quoteId,
                        @JsonProperty("total_premium") BigDecimal totalPremium,
                        @JsonProperty("pricing_mode") String pricingMode,
                        @JsonProperty("expires_at") OffsetDateTime expiresAt,
                        String currency) {
    }
}
