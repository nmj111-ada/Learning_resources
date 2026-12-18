package com.itheima.service.service.impl;

import com.itheima.service.mapper.AuthSessionMapper;
import com.itheima.service.mapper.UserMapper;
import com.itheima.service.mapper.UserMapper.Credentials;
import com.itheima.service.pojo.AuthResponse;
import com.itheima.service.pojo.AuthResponse.User;
import com.itheima.service.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(15);
    private static final Pattern USERNAME = Pattern.compile("[\\p{L}\\p{N}_.-]{3,80}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+");
    private static final Pattern BCRYPT = Pattern.compile("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final UserMapper users;
    private final AuthSessionMapper sessions;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummyHash = passwords.encode("unused-login-password");

    /** 注入用户和会话的数据访问对象。 */
    public AuthServiceImpl(UserMapper users, AuthSessionMapper sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    @Override
    @Transactional
    public IssuedSession register(String username, String email, String password, String displayName) {
        String name = trim(username);
        String address = trim(email).toLowerCase(Locale.ROOT);
        String display = trim(displayName);
        if (!USERNAME.matcher(name).matches()) {
            throw badRequest("用户名须为 3 到 80 位字母、数字、下划线、短横线或点");
        }
        if (address.length() > 160 || !EMAIL.matcher(address).matches()) {
            throw badRequest("请输入有效邮箱");
        }
        if (password == null || password.codePointCount(0, password.length()) < 6 || exceedsBcryptLimit(password)) {
            throw badRequest("密码至少需要 6 位，且最多 72 个 UTF-8 字节");
        }
        if (display.codePointCount(0, display.length()) > 10) {
            throw badRequest("昵称最多 10 个字符");
        }
        // 注册和首次签发会话在同一事务内，签发失败时一起回滚。
        User user = users.insert(name, address, display.isEmpty() ? null : display, passwords.encode(password))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "用户名或邮箱已被使用"));
        return issue(user);
    }

    @Override
    public IssuedSession login(String username, String password, boolean adminLogin) {
        String name = trim(username);
        if (name.isEmpty() || name.length() > 80 || password == null || password.isEmpty() || exceedsBcryptLimit(password)) {
            throw invalidCredentials();
        }
        Credentials account = users.findActiveByUsername(name).orElse(null);
        // 未知账号与课程占位哈希也走一次 BCrypt，减少通过响应时间区分账号的机会。
        boolean hasHash = account != null && BCRYPT.matcher(account.passwordHash()).matches();
        if (!passwords.matches(password, hasHash ? account.passwordHash() : dummyHash) || !hasHash) {
            throw invalidCredentials();
        }
        if (adminLogin && !"admin".equals(account.user().role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "该账号没有管理员权限");
        }
        return issue(account.user());
    }

    @Override
    public IssuedSession refresh(String oldRefreshToken) {
        String oldHash = hash(oldRefreshToken);
        if (oldHash == null) {
            throw unauthorized();
        }
        String accessToken = newToken();
        String refreshToken = newToken();
        // Mapper 在一条 SQL 中校验并替换旧令牌，同一枚刷新令牌只能成功使用一次。
        User user = sessions.rotate(oldHash, hash(accessToken), hash(refreshToken)).orElseThrow(AuthServiceImpl::unauthorized);
        return response(user, accessToken, refreshToken);
    }

    @Override
    public User currentUser(String accessToken) {
        String accessHash = hash(accessToken);
        if (accessHash == null) {
            throw unauthorized();
        }
        return sessions.findByAccessHash(accessHash).orElseThrow(AuthServiceImpl::unauthorized);
    }

    /** 每次管理请求重新校验角色，取消管理员权限后现有会话也会失去管理权限。 */
    @Override
    public User requireAdmin(String accessToken) {
        User user = currentUser(accessToken);
        if (!"admin".equals(user.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要管理员权限");
        }
        return user;
    }

    @Override
    public void logout(String accessToken, String refreshToken) {
        String accessHash = hash(accessToken);
        String refreshHash = hash(refreshToken);
        // 访问令牌过期后，仍可凭刷新令牌撤销会话。重复退出也可成功。
        if (accessHash != null || refreshHash != null) {
            sessions.delete(accessHash, refreshHash);
        }
    }

    /** 签发访问令牌和刷新令牌，并把它们的摘要写入数据库。 */
    private IssuedSession issue(User user) {
        String accessToken = newToken();
        String refreshToken = newToken();
        sessions.insert(user.id(), hash(accessToken), hash(refreshToken));
        return response(user, accessToken, refreshToken);
    }

    /** 组装签发结果，刷新令牌单独交给 Controller 写入 Cookie。 */
    private IssuedSession response(User user, String accessToken, String refreshToken) {
        return new IssuedSession(new AuthResponse(accessToken, "Bearer", ACCESS_LIFETIME.toSeconds(), user), refreshToken);
    }

    /** 生成 32 字节随机值，再编码成可放进请求头和 Cookie 的令牌。 */
    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 校验令牌格式，合法时计算 SHA-256 摘要供数据库匹配。 */
    private static String hash(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            return null;
        }
        // 数据库只保存令牌摘要，浏览器持有原始令牌。
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    /** 检查 BCrypt 的 72 字节限制。中文等字符在 UTF-8 下可能占多个字节。 */
    private static boolean exceedsBcryptLimit(String password) {
        return password.length() > 72 || password.getBytes(StandardCharsets.UTF_8).length > 72;
    }

    /** 统一清理可选字段两端的空白，空值按空字符串处理。 */
    private static String trim(String value) {
        return value == null ? "" : value.strip();
    }

    /** 构造注册参数不合法时的 400 错误。 */
    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /** 统一构造登录失败的 401 响应，避免暴露账号是否存在。 */
    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
    }

    /** 构造令牌无效或过期时的 401 错误。 */
    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "会话已失效，请重新登录");
    }
}
