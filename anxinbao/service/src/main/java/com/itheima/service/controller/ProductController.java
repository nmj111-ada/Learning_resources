package com.itheima.service.controller;

import com.itheima.service.pojo.ProductResponse;
import com.itheima.service.service.ProductService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class ProductController {
    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/api/v1/products")
    public List<ProductResponse> getProducts(@RequestParam(name = "category", required = false) String category) {
        return productService.listProducts(category);
    }

    @GetMapping("/api/v1/products/{id:[0-9]+}")
    public ProductResponse getProduct(@PathVariable("id") long id) {
        return productService.getProduct(id);
    }
}
