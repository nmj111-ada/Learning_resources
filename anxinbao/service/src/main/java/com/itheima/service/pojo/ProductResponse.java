package com.itheima.service.pojo;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record ProductResponse(
        long id,
        String name,
        @JsonProperty("clause_name") String clauseName,
        String category,
        String insurer,
        @JsonProperty("image_url") String imageUrl,
        String description,
        @JsonProperty("min_premium") String minPremium,
        @JsonProperty("max_premium") String maxPremium,
        @JsonProperty("target_group") String targetGroup,
        List<String> highlights,
        String status
) {
}
