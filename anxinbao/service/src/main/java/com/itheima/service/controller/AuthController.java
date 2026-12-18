package com.itheima.service.controller;

import com.itheima.service.pojo.AuthResponse;
import com.itheima.service.pojo.AuthResponse.User;
import com.itheima.service.service.AuthService;
import com.itheima.service.service.AuthService.IssuedSession;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final String REFRESH_COOKIE = "anxinbao_refresh";
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@RequestBody Registration input, HttpServletRequest request) {
        return sessionResponse(auth.register(input.username(), input.email(), input.password(), input.displayName()), request);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@RequestBody Login input, HttpServletRequest request) {
        return sessionResponse(auth.login(input.username(), input.password(), false), request);
    }

    @PostMapping("/admin-login")
    public ResponseEntity<AuthResponse> adminLogin(@RequestBody Login input, HttpServletRequest request) {
        return sessionResponse(auth.login(input.username(), input.password(), true), request);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String token, HttpServletRequest request) {
        return sessionResponse(auth.refresh(token), request);
    }

    @GetMapping("/me")
    public ResponseEntity<User> currentUser(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.currentUser(bearerToken(authorization)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @CookieValue(name = REFRESH_COOKIE, required = false) String token,
            HttpServletRequest request) {
        auth.logout(bearerToken(authorization), token);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO, request).toString()).build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> authError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(Map.of("message", error.getReason() == null ? "请求失败" : error.getReason()));
    }

    private ResponseEntity<AuthResponse> sessionResponse(IssuedSession issued, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.OK).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, refreshCookie(issued.refreshToken(), AuthService.REFRESH_LIFETIME, request).toString())
                .body(issued.body());
    }

    private static ResponseCookie refreshCookie(String value, Duration lifetime, HttpServletRequest request) {
        return ResponseCookie.from(REFRESH_COOKIE, value).httpOnly(true).secure(request.isSecure())
                .sameSite("Strict").path("/api/v1/auth").maxAge(lifetime).build();
    }

    static String bearerToken(String header) {
        return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7) ? header.substring(7) : null;
    }

    public record Registration(String username, String email, String password, String displayName) {
    }

    public record Login(String username, String password) {
    }
}
