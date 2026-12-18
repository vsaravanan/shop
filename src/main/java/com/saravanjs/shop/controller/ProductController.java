package com.saravanjs.shop.controller;

import com.saravanjs.shop.service.ShopService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static com.saravanjs.shop.dto.ShopDtos.*;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {
    private final ShopService service;

    @GetMapping
    public List<ProductResponse> list() { return service.products(); }

    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable Long id) { return service.product(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(@Valid @RequestBody ProductRequest body) {
        return service.createProduct(body);
    }

    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest body) {
        return service.updateProduct(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) { service.deleteProduct(id); }
    @PostMapping("/{id}/approve")
    public ProductResponse approve(@PathVariable Long id) {
        return service.approveProduct(id);
    }
}

