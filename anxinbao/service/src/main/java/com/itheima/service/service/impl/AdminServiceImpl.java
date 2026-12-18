package com.itheima.service.service.impl;

import com.itheima.service.mapper.AdminMapper;
import com.itheima.service.pojo.AdminData.*;
import com.itheima.service.service.AdminService;
import com.itheima.service.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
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

    /** 校验可编辑字段，商品更新和修改记录由同一条 SQL 完成。 */
    @Override
    public void updateProduct(String token, long productId, ProductEdit edit) {
        long adminId = auth.requireAdmin(token).id();
        if (edit.name() == null || edit.name().isBlank() || edit.name().length() > 200
                || edit.description() != null && edit.description().length() > 10000
                || edit.status() == null || !Set.of("active", "inactive").contains(edit.status())
                || edit.highlights() == null || edit.highlights().size() > 30
                || edit.highlights().stream().anyMatch(value -> value == null || value.isBlank() || value.length() > 500
                        || value.contains("\n") || value.contains("\r"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查商品名称、描述、亮点和状态");
        }
        if (!mapper.update(productId, adminId, new ProductEdit(edit.name().strip(), edit.description(), edit.highlights(), edit.status()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "商品不存在");
        }
    }
}
