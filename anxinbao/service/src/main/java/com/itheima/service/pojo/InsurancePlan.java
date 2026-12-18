package com.itheima.service.pojo;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record InsurancePlan(UUID id, @JsonProperty("plan_name") String planName, String summary,
                            String status, @JsonProperty("annual_premium_budget") BigDecimal annualPremiumBudget,
                            List<Item> items) {
    public record Input(String name, List<Long> productIds, String summary, Map<Long, String> reasons) {
    }

    public record Item(UUID id, @JsonProperty("plan_id") UUID planId, @JsonProperty("product_id") long productId,
                       int priority, @JsonProperty("recommendation_reason") String recommendationReason,
                       @JsonProperty("annual_premium_budget") BigDecimal annualPremiumBudget, String status) {
    }
}
