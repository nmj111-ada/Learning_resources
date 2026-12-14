package com.itheima.service.pojo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class CustomerBusiness {
    private CustomerBusiness() {
    }

    public record OrderInput(UUID quoteId, UUID planId, UUID itemId) {
    }

    public record Order(UUID id, String orderNumber, String productName, BigDecimal totalPremium,
                        String status, OffsetDateTime createdAt) {
    }

    public record Policy(UUID id, String policyNumber, String productName, String status,
                         OffsetDateTime effectiveAt, OffsetDateTime expiresAt, boolean lifetimeCoverage) {
    }

    public record Claim(UUID id, UUID policyId, String claimNumber, String productName, String claimType,
                        BigDecimal amount, String description, String status, OffsetDateTime submittedAt,
                        OffsetDateTime updatedAt) {
    }
}
