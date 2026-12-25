package com.itheima.service.controller;

import com.itheima.service.pojo.AdminData.*;
import com.itheima.service.service.AdminService;
import com.itheima.service.service.AuthService;
import com.itheima.service.service.KnowledgeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final AdminService admin;

    private final AuthService auth;
    private final KnowledgeService knowledge;

    public AdminController(AdminService admin, AuthService auth, KnowledgeService knowledge) {
        this.admin = admin;
        this.auth = auth;
        this.knowledge = knowledge;
    }

    @GetMapping("/session")
    public ResponseEntity<Void> checkSession(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        auth.requireAdmin(AuthController.bearerToken(authorization));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping(value = {"/knowledge/jobs", "/knowledge/jobs/{id}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> knowledgeJobs(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                                 @PathVariable(required = false) UUID id) {
        return knowledgeResponse(knowledge.request(AuthController.bearerToken(authorization), "GET",
                "/internal/knowledge/jobs" + (id == null ? "" : "/" + id)));
    }

    @PostMapping(value = "/knowledge/jobs", consumes = MediaType.APPLICATION_PDF_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> upload(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                         @RequestParam long productId, @RequestParam String filename, HttpServletRequest request) throws IOException {
        return knowledgeResponse(knowledge.upload(AuthController.bearerToken(authorization), productId, filename, request.getInputStream()));
    }

    @PostMapping(value = "/knowledge/jobs/{id}/{action}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> runKnowledgeJob(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                                   @PathVariable UUID id, @PathVariable String action) {
        if (!"parse".equals(action) && !"publish".equals(action)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "操作不存在");
        return knowledgeResponse(knowledge.request(AuthController.bearerToken(authorization), "POST",
                "/internal/knowledge/jobs/" + id + "/" + action));
    }

    private ResponseEntity<String> knowledgeResponse(String body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    @GetMapping("/users")
    public ResponseEntity<List<Account>> users(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                               @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "0") long after) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(admin.users(AuthController.bearerToken(authorization), search, after));
    }

    @GetMapping("/users/{id}/policies")
    public ResponseEntity<List<Policy>> policies(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                                  @PathVariable long id, @RequestParam(defaultValue = "0") int offset) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(admin.policies(AuthController.bearerToken(authorization), id, offset));
    }

    @GetMapping("/products")
    public ResponseEntity<List<Product>> products(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(admin.products(AuthController.bearerToken(authorization)));
    }

    @PostMapping("/products")
    public ResponseEntity<Map<String, Long>> create(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                                  @RequestBody ProductCreate input) {
        long id = admin.createProduct(AuthController.bearerToken(authorization), input);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", id));
    }

    @PatchMapping("/products/{id}/status")
    public ResponseEntity<Void> changeStatus(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                             @PathVariable long id, @RequestBody ProductStatus input) {
        admin.changeProductStatus(AuthController.bearerToken(authorization), id, input.status());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/products/{id}")
    public ResponseEntity<Void> delete(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                       @PathVariable long id) {
        admin.deleteProduct(AuthController.bearerToken(authorization), id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/products/{id}")
    public ResponseEntity<Void> update(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                       @PathVariable long id, @RequestBody ProductEdit edit) {
        admin.updateProduct(AuthController.bearerToken(authorization), id, edit);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> failure(ResponseStatusException failure) {
        return ResponseEntity.status(failure.getStatusCode()).cacheControl(CacheControl.noStore()).body(Map.of("message", failure.getReason()));
    }
}
