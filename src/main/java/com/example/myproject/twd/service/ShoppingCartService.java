package com.example.myproject.twd.service;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.entity.ShoppingCart;
import com.example.myproject.twd.entity.ShoppingCartItem;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.repository.ShoppingCartItemRepository;
import com.example.myproject.twd.repository.ShoppingCartRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ShoppingCartService {

    private static final String SESSION_CART_ATTR = "cart";

    private final ShoppingCartRepository cartRepository;
    private final ShoppingCartItemRepository itemRepository;
    private final ProductRepository productRepository;
    private final AuctionWinnerRepository auctionWinnerRepository;

    public ShoppingCartService(
            ShoppingCartRepository cartRepository,
            ShoppingCartItemRepository itemRepository,
            ProductRepository productRepository,
            AuctionWinnerRepository auctionWinnerRepository) {
        this.cartRepository = cartRepository;
        this.itemRepository = itemRepository;
        this.productRepository = productRepository;
        this.auctionWinnerRepository = auctionWinnerRepository;
    }

    @Transactional(readOnly = true)
    public CartView getCart(Long userId) {
        return cartRepository.findByUserId(userId)
                .map(this::toView)
                .orElseGet(() -> new CartView(null, List.of(), 0, BigDecimal.ZERO));
    }

    @Transactional
    public CartView add(Long userId, Long productId, int quantity) {
        validateQuantity(quantity);
        ShoppingCart cart = getOrCreateCart(userId);
        Product product = findAvailableProduct(productId);
        ShoppingCartItem item = itemRepository.findByCartIdAndProductId(cart.getId(), productId)
                .orElseGet(() -> {
                    ShoppingCartItem newItem = new ShoppingCartItem();
                    newItem.setCartId(cart.getId());
                    newItem.setProductId(productId);
                    newItem.setQuantity(0);
                    return newItem;
                });
        if (item.getAuctionId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This product is already in your cart as an auction win");
        }
        int updatedQuantity = item.getQuantity() + quantity;
        if (updatedQuantity > 99) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Maximum quantity per product is 99");
        }
        ensureStock(product, updatedQuantity);
        item.setQuantity(updatedQuantity);
        itemRepository.save(item);
        touch(cart);
        return toView(cart);
    }

    @Transactional
    public CartView update(Long userId, Long productId, int quantity) {
        validateQuantity(quantity);
        ShoppingCart cart = getOrCreateCart(userId);
        Product product = findAvailableProduct(productId);
        ensureStock(product, quantity);
        ShoppingCartItem item = itemRepository.findByCartIdAndProductId(cart.getId(), productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart item not found"));
        if (item.getAuctionId() != null && quantity != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Auction winner items have fixed quantity 1");
        }
        item.setQuantity(quantity);
        itemRepository.save(item);
        touch(cart);
        return toView(cart);
    }

    @Transactional
    public CartDto addWonAuctionItem(HttpSession session, Long userId, Long productId, Long auctionId) {
        AuctionWinner winner = auctionWinnerRepository != null
                ? auctionWinnerRepository.findByAuctionId(auctionId).orElse(null)
                : null;
        if (winner == null || !userId.equals(winner.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the winning bidder can claim this auction item");
        }
        Product product = findAvailableProduct(productId);
        ensureStock(product, 1);

        ShoppingCart cart = getOrCreateCart(userId);
        ShoppingCartItem item = itemRepository.findByCartIdAndProductId(cart.getId(), productId)
                .orElseGet(() -> {
                    ShoppingCartItem newItem = new ShoppingCartItem();
                    newItem.setCartId(cart.getId());
                    newItem.setProductId(productId);
                    return newItem;
                });
        item.setQuantity(1);
        item.setAuctionId(auctionId);
        itemRepository.save(item);
        touch(cart);
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public CartView remove(Long userId, Long productId) {
        cartRepository.findByUserId(userId).ifPresent(cart -> {
            itemRepository.findByCartIdAndProductId(cart.getId(), productId)
                    .ifPresent(itemRepository::delete);
            touch(cart);
        });
        return getCart(userId);
    }

    @Transactional
    public CartView clear(Long userId) {
        cartRepository.findByUserId(userId).ifPresent(cart -> {
            itemRepository.deleteByCartId(cart.getId());
            touch(cart);
        });
        return getCart(userId);
    }

    @Transactional
    public CartDto resolveWebCart(HttpSession session) {
        if (session == null) {
            return new CartDto();
        }
        session.removeAttribute(SESSION_CART_ATTR);
        Object rawUserId = session.getAttribute("userId");
        Long userId = null;
        if (rawUserId instanceof Long id) {
            userId = id;
        } else if (rawUserId instanceof Number num) {
            userId = num.longValue();
        }
        if (userId == null) {
            return new CartDto();
        }
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public CartDto addWebItem(HttpSession session, Long productId, Integer quantity, String color) {
        Long userId = requireSessionUserId(session);
        int qty = quantity == null ? 1 : quantity;
        add(userId, productId, qty);
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public CartDto updateWebItem(HttpSession session, Long productId, Integer quantity) {
        Long userId = requireSessionUserId(session);
        int qty = quantity == null ? 0 : quantity;
        update(userId, productId, qty);
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public CartDto removeWebItem(HttpSession session, Long productId) {
        Long userId = requireSessionUserId(session);
        remove(userId, productId);
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public CartDto decreaseWebItem(HttpSession session, Long productId, int quantity) {
        Long userId = requireSessionUserId(session);
        if (quantity > 0) {
            CartView view = getCart(userId);
            view.items().stream()
                    .filter(line -> line.productId().equals(productId))
                    .findFirst()
                    .ifPresent(line -> {
                        int remaining = line.quantity() - quantity;
                        if (remaining <= 0) {
                            remove(userId, productId);
                        } else {
                            update(userId, productId, remaining);
                        }
                    });
        }
        return resolveWebCartForUser(session, userId);
    }

    @Transactional
    public void clearWebCart(HttpSession session) {
        if (session == null) {
            return;
        }
        session.removeAttribute(SESSION_CART_ATTR);
        session.removeAttribute("cartSyncedUserId");
        Object rawUserId = session.getAttribute("userId");
        if (rawUserId instanceof Long userId) {
            clear(userId);
        }
    }

    private Long requireSessionUserId(HttpSession session) {
        if (session != null) {
            session.removeAttribute(SESSION_CART_ATTR);
            Object rawUserId = session.getAttribute("userId");
            if (rawUserId instanceof Long userId) {
                return userId;
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
    }

    private CartDto resolveWebCartForUser(HttpSession session, Long userId) {
        CartDto hydrated = toCartDto(getCart(userId));
        if (session != null) {
            session.setAttribute(SESSION_CART_ATTR, hydrated);
        }
        return hydrated;
    }

    private CartDto toCartDto(CartView view) {
        CartDto dto = new CartDto();
        for (CartLine line : view.items()) {
            CartItemDto item = new CartItemDto();
            item.setProductId(line.productId());
            item.setProductName(line.productName());
            item.setImageUrl(line.imageUrl());
            item.setPrice(line.price());
            item.setQuantity(line.quantity());
            item.setStock(line.stock());
            item.setAuctionId(line.auctionId());
            item.setColor(line.auctionId() != null ? "Auction Winner" : "Default");
            dto.getItems().add(item);
        }
        return dto;
    }

    private ShoppingCart getOrCreateCart(Long userId) {
        return cartRepository.findByUserId(userId).orElseGet(() -> {
            ShoppingCart cart = new ShoppingCart();
            cart.setUserId(userId);
            return cartRepository.save(cart);
        });
    }

    private Product findAvailableProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
        if (Boolean.FALSE.equals(product.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Product is unavailable");
        }
        return product;
    }

    private void ensureStock(Product product, int quantity) {
        if (product.getStock() == null || quantity > product.getStock()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Requested quantity exceeds available stock");
        }
    }

    private void validateQuantity(int quantity) {
        if (quantity < 1 || quantity > 99) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be between 1 and 99");
        }
    }

    private void touch(ShoppingCart cart) {
        cart.setUpdatedAt(LocalDateTime.now());
        cartRepository.save(cart);
    }

    private CartView toView(ShoppingCart cart) {
        List<CartLine> lines = itemRepository.findByCartId(cart.getId()).stream().map(item -> {
            Product product = productRepository.findById(item.getProductId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.CONFLICT, "A cart product is no longer available"));
            BigDecimal unitPrice = product.getPrice();
            if (item.getAuctionId() != null && auctionWinnerRepository != null) {
                unitPrice = auctionWinnerRepository.findByAuctionId(item.getAuctionId())
                        .filter(winner -> winner.getUserId().equals(cart.getUserId()))
                        .map(AuctionWinner::getAmount)
                        .orElse(product.getPrice());
            }
            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()));
            return new CartLine(product.getId(), product.getName(), product.getImageUrl(), unitPrice,
                    item.getQuantity(), product.getStock(), subtotal, item.getAuctionId());
        }).toList();
        int count = lines.stream().mapToInt(CartLine::quantity).sum();
        BigDecimal total = lines.stream().map(CartLine::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartView(cart.getId(), lines, count, total);
    }

    public record CartLine(
            Long productId, String productName, String imageUrl, BigDecimal price,
            Integer quantity, Integer stock, BigDecimal subtotal, Long auctionId) {
        public CartLine(
                Long productId, String productName, String imageUrl, BigDecimal price,
                Integer quantity, Integer stock, BigDecimal subtotal) {
            this(productId, productName, imageUrl, price, quantity, stock, subtotal, null);
        }
    }

    public record CartView(Long id, List<CartLine> items, Integer itemCount, BigDecimal total) {
    }
}