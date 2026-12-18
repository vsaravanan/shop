package com.saravanjs.shop.repo;

import com.saravanjs.shop.entity.Product;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {}

