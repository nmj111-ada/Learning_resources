package com.itheima.service.service;

import com.itheima.service.pojo.ProductResponse;

import java.util.List;

public interface ProductService {

    /** 查询上架商品，分类为空时返回全部上架商品。 */
    List<ProductResponse> listProducts(String category);

    /** 根据 ID 查询上架商品。商品不存在或已下架时返回 404。 */
    ProductResponse getProduct(long id);
}
