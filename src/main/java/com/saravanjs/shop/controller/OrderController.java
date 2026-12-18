package com.saravanjs.shop.controller;

import com.saravanjs.shop.service.ShopService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static com.saravanjs.shop.dto.ShopDtos.*;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {
    private final ShopService service;

    @GetMapping
    public List<OrderResponse> list() { return service.orders(); }

    @GetMapping("/{orderId}")
    public OrderResponse get(@PathVariable Long orderId) { return service.order(orderId); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(@Valid @RequestBody OrderRequest body) {
        return service.createOrder(body);
    }

    @PutMapping("/{orderId}")
    public OrderResponse update(@PathVariable Long orderId, @Valid @RequestBody OrderUpdate body) {
        return service.updateOrder(orderId, body);
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long orderId) { service.deleteOrder(orderId); }

    @GetMapping("/{orderId}/items")
    public List<ItemResponse> items(@PathVariable Long orderId) {
        return service.items(orderId);
    }

    @GetMapping("/{orderId}/items/{itemId}")
    public ItemResponse item(@PathVariable Long orderId, @PathVariable Long itemId) {
        return service.item(orderId, itemId);
    }

    @PostMapping("/{orderId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemResponse addItem(@PathVariable Long orderId, @Valid @RequestBody ItemRequest body) {
        return service.createItem(orderId, body);
    }

    @PutMapping("/{orderId}/items/{itemId}")
    public ItemResponse updateItem(@PathVariable Long orderId, @PathVariable Long itemId,
                                   @Valid @RequestBody ItemUpdate body) {
        return service.updateItem(orderId, itemId, body);
    }

    @DeleteMapping("/{orderId}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteItem(@PathVariable Long orderId, @PathVariable Long itemId) {
        service.deleteItem(orderId, itemId);
    }

    @PatchMapping("/{orderId}/status")
    public OrderResponse updateStatus(@PathVariable Long orderId, @Valid @RequestBody OrderStatusUpdate body) {
        return service.updateOrderStatus(orderId, body);
    }

    @PostMapping("/{orderId}/checkout")
    public OrderResponse checkout(@PathVariable Long orderId) {
        return service.checkout(orderId);
    }
    @PostMapping("/{orderId}/approve")
    public OrderResponse approve(@PathVariable Long orderId) {
        return service.approveOrder(orderId);
    }
}

