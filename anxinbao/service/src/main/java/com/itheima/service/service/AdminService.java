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

    /** 新建默认下架的商品并记录创建人，预留检查商品信息的机会。 */
    long createProduct(String token, ProductCreate input);

    /** 单独修改商品上下架状态，保留其他商品字段。 */
    void changeProductStatus(String token, long productId, String status);

    /** 从可用商品列表移除商品，保留订单和保单所引用的记录。 */
    void deleteProduct(String token, long productId);

    /** 校验后台商品编辑参数并记录操作者。 */
    void updateProduct(String token, long productId, ProductEdit edit);
}
