package com.itheima.service.service.impl;

import com.itheima.service.mapper.ProductMapper;
import com.itheima.service.pojo.ProductResponse;
import com.itheima.service.service.ProductService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class ProductServiceImpl implements ProductService {

    private final ProductMapper productMapper;

    /** 注入商品查询使用的 Mapper。 */
    public ProductServiceImpl(ProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    @Override
    public List<ProductResponse> listProducts(String category) {
        return productMapper.listProducts(category);
    }

    /** 查询可公开展示的商品详情，统一处理商品不可访问的情况。 */
    @Override
    public ProductResponse getProduct(long id) {
        return productMapper.findActiveById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "该产品不存在或已下架"));
    }
}
