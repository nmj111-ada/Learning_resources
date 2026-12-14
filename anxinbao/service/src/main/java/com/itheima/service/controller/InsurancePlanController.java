package com.itheima.service.controller;

import com.itheima.service.pojo.InsurancePlan;
import com.itheima.service.service.AuthService;
import com.itheima.service.service.InsurancePlanService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/insurance-plans")
public class InsurancePlanController {
    private final InsurancePlanService plans;
    private final AuthService auth;

    public InsurancePlanController(InsurancePlanService plans, AuthService auth) {
        this.plans = plans;
        this.auth = auth;
    }

    @PostMapping
    public InsurancePlan savePlan(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header,
                                  @RequestBody InsurancePlan.Input input) {
        return plans.savePlan(userId(header), input);
    }

    @GetMapping
    public List<InsurancePlan> listPlans(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header) {
        return plans.listPlans(userId(header));
    }

    @GetMapping("/{planId}")
    public InsurancePlan getPlan(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header,
                                 @PathVariable("planId") UUID planId) {
        return plans.getPlan(userId(header), planId);
    }

    private long userId(String header) {
        return auth.currentUser(AuthController.bearerToken(header)).id();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> planError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "方案请求失败" : error.getReason()));
    }
}
