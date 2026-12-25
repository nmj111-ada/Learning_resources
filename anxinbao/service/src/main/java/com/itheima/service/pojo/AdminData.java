package com.itheima.service.pojo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class AdminData {
    private AdminData() {}

    public record Account(long id, String username, String email, String displayName, String role, String status) {}
    public record Policy(UUID id, String number, String product, String status, OffsetDateTime effectiveAt, OffsetDateTime expiresAt) {}
    public record Product(long id, String name, String description, List<String> highlights, String status,
                          OffsetDateTime updatedAt, String updatedBy) {}
    public record ProductCreate(String name, String category, String insurer, String clauseName,
                                BigDecimal minPremium, String description, List<String> highlights) {}
    public record ProductStatus(String status) {}
    public record ProductEdit(String name, String description, List<String> highlights, String status) {}
}
