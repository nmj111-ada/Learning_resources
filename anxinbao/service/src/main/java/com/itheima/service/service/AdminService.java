package com.itheima.service.service;

import com.itheima.service.pojo.AdminData.*;
import java.util.List;

public interface AdminService {
    /** 校验管理员会话后按用户名或邮箱查询账号，每页最多 50 条。 */
    List<Account> users(String token, String search, long after);

    /** 查询指定用户的保单摘要。 */
    List<Policy> policies(String token, long userId, int offset);

    /** 查询后台商品列表，包含下架商品和最后一次修改信息。 */
    List<Product> products(String token);

    /** 校验后台商品编辑参数并记录操作者。 */
    void updateProduct(String token, long productId, ProductEdit edit);
}
