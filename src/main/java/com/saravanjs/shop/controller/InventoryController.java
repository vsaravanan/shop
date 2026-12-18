package com.saravanjs.shop.controller;

import com.saravanjs.shop.service.ShopService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static com.saravanjs.shop.dto.ShopDtos.*;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private final ShopService service;

    @GetMapping
    public List<InventoryResponse> list() { return service.inventory(); }

    @GetMapping("/{id}")
    public InventoryResponse get(@PathVariable Long id) { return service.inventory(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryResponse create(@Valid @RequestBody InventoryRequest body) {
        return service.createInventory(body);
    }

    @PutMapping("/{id}")
    public InventoryResponse update(@PathVariable Long id, @Valid @RequestBody InventoryUpdate body) {
        return service.updateInventory(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) { service.deleteInventory(id); }

    @PostMapping("/{id}/approve")
    public InventoryResponse approve(@PathVariable Long id) {
        return service.approveInventory(id);
    }
}

