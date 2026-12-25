package com.itheima.service.service.impl;

import com.itheima.service.mapper.AdminMapper;
import com.itheima.service.pojo.AdminData.*;
import com.itheima.service.service.AdminService;
import com.itheima.service.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AdminServiceImpl implements AdminService {
    private final AuthService auth;
    private final AdminMapper mapper;

    public AdminServiceImpl(AuthService auth, AdminMapper mapper) {
        this.auth = auth;
        this.mapper = mapper;
    }

    /** 校验管理员身份后查询账号，搜索按字面匹配。 */
    @Override
    public List<Account> users(String token, String search, long after) {
        auth.requireAdmin(token);
        if (search.length() > 160 || after < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "搜索参数有误");
        return mapper.users(search.strip(), after);
    }

    /** 查询单个用户的保单摘要，列表不包含投保人证件等明细。 */
    @Override
    public List<Policy> policies(String token, long userId, int offset) {
        auth.requireAdmin(token);
        if (userId <= 0 || offset < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "查询参数有误");
        return mapper.policies(userId, offset);
    }

    /** 读取后台商品列表，保留历史下架商品。 */
    @Override
    public List<Product> products(String token) {
        auth.requireAdmin(token);
        return mapper.products();
    }

    /** 检查商城展示所需字段，新商品统一下架，后续可手动上架。 */
    @Override
    public long createProduct(String token, ProductCreate input) {
        long adminId = auth.requireAdmin(token).id();
        String clause = input.clauseName();
        BigDecimal premium = input.minPremium();
        if (!validText(input.insurer(), 120) || !validText(clause, 300)
                || !clause.strip().toLowerCase(Locale.ROOT).endsWith(".pdf")
                || clause.contains("/") || clause.contains("\\") || clause.contains(":")
                || clause.codePoints().anyMatch(Character::isISOControl)
                || input.category() == null || !Set.of("medical", "critical_illness", "accident", "life").contains(input.category())
                || premium == null || premium.signum() < 0 || premium.compareTo(new BigDecimal("999999999999.99")) > 0
                || premium.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查保险公司、商品分类、PDF 文件名和参考保费");
        }
        validateDetails(input.name(), input.description(), input.highlights());
        return mapper.insert(adminId, new ProductCreate(input.name().strip(), input.category(), input.insurer().strip(),
                clause.strip(), premium, input.description(), input.highlights()));
    }

    /** 在列表直接上下架商品，只更新状态及修改信息。 */
    @Override
    public void changeProductStatus(String token, long productId, String status) {
        long adminId = auth.requireAdmin(token).id();
        validateStatus(status);
        requireUpdated(mapper.changeStatus(productId, adminId, status));
    }

    /** 将商品标记为删除，保留被订单、保单和知识库历史引用的数据。 */
    @Override
    public void deleteProduct(String token, long productId) {
        long adminId = auth.requireAdmin(token).id();
        mapper.changeStatus(productId, adminId, "deleted");
    }

    /** 校验可编辑字段，商品更新和修改记录由同一条 SQL 完成。 */
    @Override
    public void updateProduct(String token, long productId, ProductEdit edit) {
        long adminId = auth.requireAdmin(token).id();
        validateStatus(edit.status());
        validateDetails(edit.name(), edit.description(), edit.highlights());
        requireUpdated(mapper.update(productId, adminId,
                new ProductEdit(edit.name().strip(), edit.description(), edit.highlights(), edit.status())));
    }

    /** 新增和编辑共用商品展示字段的校验规则。 */
    private static void validateDetails(String name, String description, List<String> highlights) {
        if (!validText(name, 200) || description != null && description.length() > 10000
                || highlights == null || highlights.size() > 30
                || highlights.stream().anyMatch(value -> !validText(value, 500) || value.contains("\n") || value.contains("\r"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查商品名称、描述和亮点");
        }
    }

    /** 对需要展示的必填文本检查空白与长度。 */
    private static boolean validText(String value, int maxLength) {
        return value != null && !value.isBlank() && value.strip().length() <= maxLength;
    }

    /** 编辑和快捷操作只允许切换上下架，删除由独立接口处理。 */
    private static void validateStatus(String status) {
        if (!"active".equals(status) && !"inactive".equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "商品状态无效");
        }
    }

    /** 商品不存在或已删除时，提示管理人员刷新列表。 */
    private static void requireUpdated(boolean updated) {
        if (!updated) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "商品不存在或已删除");
    }
}
