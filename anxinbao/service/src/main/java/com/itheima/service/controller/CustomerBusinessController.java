package com.itheima.service.controller;

import com.itheima.service.pojo.CustomerBusiness.Claim;
import com.itheima.service.pojo.CustomerBusiness.Order;
import com.itheima.service.pojo.CustomerBusiness.OrderInput;
import com.itheima.service.pojo.CustomerBusiness.Policy;
import com.itheima.service.service.AuthService;
import com.itheima.service.service.CustomerBusinessService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class CustomerBusinessController {
    private final CustomerBusinessService business;
    private final AuthService auth;

    public CustomerBusinessController(CustomerBusinessService business, AuthService auth) {
        this.business = business;
        this.auth = auth;
    }

    @PostMapping("/orders")
    public Order createOrder(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @RequestBody OrderInput input) {
        return business.createOrder(userId(header), input);
    }

    @GetMapping("/orders")
    public List<Order> listOrders(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header) {
        return business.listOrders(userId(header));
    }

    @GetMapping("/orders/{id}")
    public Order getOrder(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @PathVariable("id") UUID id) {
        return business.getOrder(userId(header), id);
    }

    @PatchMapping("/orders/{id}/cancel")
    public Order cancelOrder(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @PathVariable("id") UUID id) {
        return business.cancelOrder(userId(header), id);
    }

    @PostMapping("/orders/{id}/mock-payment")
    public Policy payOrder(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @PathVariable("id") UUID id) {
        return business.payOrder(userId(header), id);
    }

    @GetMapping("/policies")
    public List<Policy> listPolicies(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header) {
        return business.listPolicies(userId(header));
    }

    @GetMapping("/policies/{id}")
    public Policy getPolicy(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @PathVariable("id") UUID id) {
        return business.getPolicy(userId(header), id);
    }

    @GetMapping("/claims")
    public List<Claim> listClaims(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header) {
        return business.listClaims(userId(header));
    }

    @GetMapping("/claims/application-form")
    public ResponseEntity<byte[]> downloadClaimForm() {
        String form = "\uFEFF" + """
                安心保演示理赔申请表
                本表仅用于演示，请使用虚构资料。

                保单号：
                联系称呼：
                出险日期：
                事件经过：
                申请金额：
                附件清单：
                """;
        return ResponseEntity.ok().contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("安心保演示理赔申请表.txt", StandardCharsets.UTF_8).build().toString())
                .body(form.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/claims/{id}")
    public Claim getClaim(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String header, @PathVariable("id") UUID id) {
        return business.getClaim(userId(header), id);
    }

    private long userId(String header) {
        return auth.currentUser(AuthController.bearerToken(header)).id();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> businessError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "业务请求失败" : error.getReason()));
    }
}
