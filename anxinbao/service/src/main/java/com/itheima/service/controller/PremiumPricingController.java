package com.itheima.service.controller;

import com.itheima.service.pojo.PremiumPricing.Quote;
import com.itheima.service.pojo.PremiumPricing.QuoteInput;
import com.itheima.service.pojo.PremiumPricing.Template;
import com.itheima.service.service.AuthService;
import com.itheima.service.service.PremiumPricingService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/products/{id:[0-9]+}")
public class PremiumPricingController {
    private final PremiumPricingService pricing;
    private final AuthService auth;

    public PremiumPricingController(PremiumPricingService pricing, AuthService auth) {
        this.pricing = pricing;
        this.auth = auth;
    }

    @GetMapping("/pricing-template")
    public Template template(@PathVariable("id") long id) {
        return pricing.getTemplate(id);
    }

    @PostMapping("/mock-quote")
    public Quote mockQuote(@PathVariable("id") long id, @RequestBody QuoteInput input,
                           @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Long userId = authorization == null ? null : auth.currentUser(AuthController.bearerToken(authorization)).id();
        return pricing.createMockQuote(id, userId, input);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> pricingError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "试算请求失败" : error.getReason()));
    }
}
