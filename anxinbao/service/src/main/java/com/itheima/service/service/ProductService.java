package com.itheima.service.service;

import com.itheima.service.mapper.ProductMapper;
import com.itheima.service.pojo.ProductResponse;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProductService {
    private final ProductMapper productMapper;

    // 构造器注入 ProductMapper
    public ProductService(ProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    public List<ProductResponse> listProducts(String category) {
        return productMapper.listProducts(category);
    }
}
