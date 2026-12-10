package com.example.myproject.twd.controller;

import com.example.myproject.twd.dto.CartDto;
import com.example.myproject.twd.dto.CartItemDto;
import com.example.myproject.twd.entity.Order;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.OrderRepository;
import com.example.myproject.twd.repository.ProductRepository;
import com.example.myproject.twd.service.HostedPaymentService;
import com.example.myproject.twd.service.OrderLifecycleService;
import com.example.myproject.twd.service.PaymentStart;
import com.example.myproject.twd.service.ShoppingCartService;
import com.example.myproject.twd.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Controller
public class CartController {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final OrderLifecycleService orderLifecycleService;
    private final HostedPaymentService paymentService;
    private final ShoppingCartService shoppingCartService;
    private final UserService userService;

    public CartController(ProductRepository productRepository,
                          OrderRepository orderRepository,
                          OrderLifecycleService orderLifecycleService,
                          HostedPaymentService paymentService,
                          ShoppingCartService shoppingCartService,
                          UserService userService) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.orderLifecycleService = orderLifecycleService;
        this.paymentService = paymentService;
        this.shoppingCartService = shoppingCartService;
        this.userService = userService;
    }

    private boolean isAjax(String requestedWith) {
        return "XMLHttpRequest".equalsIgnoreCase(requestedWith);
    }

    private ResponseEntity<Map<String, Object>> unauthorizedJson(String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                "success", false,
                "requiresLogin", true,
                "loginUrl", "/login",
                "message", message
        ));
    }

    private CartDto getCart(HttpSession session) {
        return shoppingCartService.resolveWebCart(session);
    }

    @PostMapping("/cart/add")
    public Object addToCart(
            @RequestParam Long productId,
            @RequestParam(defaultValue = "1") Integer quantity,
            @RequestParam(required = false, defaultValue = "Default") String color,
            @RequestParam(required = false, defaultValue = "shop") String redirect,
            @RequestHeader(value = "X-Requested-With", required = false) String requestedWith,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            if (isAjax(requestedWith)) {
                return unauthorizedJson("Please log in first to add items to your cart.");
            }
            return AuthSessionSupport.redirectToLogin(session, "/shop");
        }

        try {
            CartDto cart = shoppingCartService.addWebItem(session, productId, quantity, color);
            if (isAjax(requestedWith)) {
                String productName = cart.getItems().stream()
                        .filter(item -> item.getProductId().equals(productId))
                        .map(CartItemDto::getProductName)
                        .findFirst()
                        .orElse("Product");
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "cartCount", cart.getTotalQuantity(),
                        "productName", productName
                ));
            }
        } catch (ResponseStatusException e) {
            if (isAjax(requestedWith)) {
                HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
                if (status == HttpStatus.NOT_FOUND) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "success", false,
                            "message", "Product not found"
                    ));
                }
                return cartError(requestedWith, status != null ? status : HttpStatus.BAD_REQUEST,
                        e.getReason() != null ? e.getReason() : "Unable to add item");
            }
            throw e;
        }

        if ("checkout".equalsIgnoreCase(redirect)) {
            return "redirect:/checkout";
        }
        if ("cart".equalsIgnoreCase(redirect)) {
            return "redirect:/cart";
        }
        return "redirect:/shop?added=" + productId;
    }

    @PostMapping("/cart/update")
    public String updateQuantity(
            @RequestParam Long productId,
            @RequestParam Integer quantity,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/cart");
        }
        shoppingCartService.updateWebItem(session, productId, quantity);
        return "redirect:/checkout";
    }

    @PostMapping(value = "/cart/update", headers = "X-Requested-With=XMLHttpRequest")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateQuantityAjax(
            @RequestParam Long productId,
            @RequestParam Integer quantity,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return unauthorizedJson("Please log in first to update cart items.");
        }
        try {
            CartDto cart = shoppingCartService.updateWebItem(session, productId, quantity);
            CartItemDto updatedItem = cart.getItems().stream()
                    .filter(item -> item.getProductId().equals(productId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Updated cart item was not found"));

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "quantity", updatedItem.getQuantity(),
                    "stock", updatedItem.getStock() != null ? updatedItem.getStock() : 0,
                    "itemSubtotal", updatedItem.getSubtotal(),
                    "cartCount", cart.getTotalQuantity(),
                    "subtotal", cart.getSubtotal(),
                    "total", cart.getTotal()
            ));
        } catch (ResponseStatusException e) {
            HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
            if (status == HttpStatus.NOT_FOUND) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                        "success", false,
                        "message", e.getReason() != null ? e.getReason() : "Product not found"
                ));
            }
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", e.getReason() != null ? e.getReason() : "Requested quantity exceeds available stock"
            ));
        }
    }

    private ResponseEntity<Map<String, Object>> cartError(
            String requestedWith, HttpStatus status, String message) {
        if (isAjax(requestedWith)) {
            return ResponseEntity.status(status).body(Map.of("success", false, "message", message));
        }
        throw new ResponseStatusException(status, message);
    }

    @PostMapping("/cart/remove/{productId}")
    public String removeFromCart(@PathVariable Long productId, HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/cart");
        }
        shoppingCartService.removeWebItem(session, productId);
        return "redirect:/checkout";
    }

    @PostMapping("/cart/undo-add/{productId}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> undoAddToCart(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "1") Integer quantity,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return unauthorizedJson("Please log in first to modify your cart.");
        }
        CartDto cart = shoppingCartService.decreaseWebItem(session, productId, quantity);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "cartCount", cart.getTotalQuantity()
        ));
    }

    @PostMapping(value = "/cart/clear", headers = "X-Requested-With=XMLHttpRequest")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearCart(HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return unauthorizedJson("Please log in first to clear your cart.");
        }
        shoppingCartService.clearWebCart(session);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "cartCount", 0,
                "subtotal", BigDecimal.ZERO,
                "total", BigDecimal.ZERO
        ));
    }

    @PostMapping(value = "/cart/remove/{productId}", headers = "X-Requested-With=XMLHttpRequest")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> removeFromCartAjax(
            @PathVariable Long productId,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return unauthorizedJson("Please log in first to remove cart items.");
        }
        CartDto cart = shoppingCartService.removeWebItem(session, productId);
        return ResponseEntity.ok(Map.of(
                "success", true,
                "cartCount", cart.getTotalQuantity(),
                "subtotal", cart.getSubtotal(),
                "total", cart.getTotal(),
                "empty", cart.getItems().isEmpty()
        ));
    }

    @GetMapping("/cart")
    public String viewCart(HttpSession session, Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/cart");
        }
        CartDto cart = getCart(session);
        refreshCart(cart);
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("username", session.getAttribute("username"));
        addAdminFlag(session, model);
        return "cart";
    }

    @GetMapping("/checkout")
    public String checkout(HttpSession session, Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }
        CartDto cart = getCart(session);
        synchronizePendingPayment(session);
        refreshCart(cart);
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("username", session.getAttribute("username"));
        Long userId = AuthSessionSupport.extractUserId(session);
        if (userId != null) {
            userService.findById(userId).ifPresent(user -> {
                String fullName = user.getFullName() != null && !user.getFullName().isBlank()
                        ? user.getFullName()
                        : user.getUsername();
                model.addAttribute("customerName", fullName);
                model.addAttribute("email", user.getEmail());
                model.addAttribute("phoneNumber", user.getPhoneNumber());
            });
        }
        addAdminFlag(session, model);
        addPaymentOptions(model);
        return "checkout";
    }

    @PostMapping("/checkout/place-order")
    public String placeOrder(
            @RequestParam String customerName,
            @RequestParam String email,
            @RequestParam String phoneNumber,
            @RequestParam String address,
            @RequestParam String city,
            @RequestParam String zipCode,
            @RequestParam(defaultValue = "COD") String paymentMethod,
            HttpSession session,
            Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }

        CartDto cart = getCart(session);
        Order pendingOrder = synchronizePendingPayment(session);
        if (cart.getItems().isEmpty()) {
            return "redirect:/shop";
        }
        if (pendingOrder != null) {
            prepareCheckoutModel(session, model, cart, customerName, email, phoneNumber, address, city, zipCode);
            model.addAttribute("checkoutError", "A payment is already pending. Cancel it or wait for confirmation before placing another order.");
            return "checkout";
        }
        if (!List.of("COD", "PAYWAY", "STRIPE", "PAYPAL").contains(paymentMethod)) {
            prepareCheckoutModel(session, model, cart, customerName, email, phoneNumber, address, city, zipCode);
            model.addAttribute("checkoutError", "Please choose a valid payment method.");
            return "checkout";
        }
        if (!"COD".equals(paymentMethod) && !paymentService.isConfigured(paymentMethod)) {
            prepareCheckoutModel(session, model, cart, customerName, email, phoneNumber, address, city, zipCode);
            model.addAttribute("checkoutError", "This payment method is not configured yet. Please choose another method.");
            return "checkout";
        }

        Order order;
        try {
            Long sessionUserId = AuthSessionSupport.extractUserId(session);
            order = orderLifecycleService.createOrder(
                    cart, customerName, email, phoneNumber, address, city, zipCode, paymentMethod, sessionUserId);
        } catch (ResponseStatusException e) {
            prepareCheckoutModel(session, model, cart, customerName, email, phoneNumber, address, city, zipCode);
            model.addAttribute("checkoutError", e.getReason());
            return "checkout";
        }

        if ("COD".equals(paymentMethod)) {
            shoppingCartService.clearWebCart(session);
            session.removeAttribute("pendingOrderId");
            session.setAttribute("lastOrderId", order.getId());
            return "redirect:/checkout/success/" + order.getId();
        }

        try {
            PaymentStart paymentStart = paymentService.startPayment(order);
            order.setPaymentReference(paymentStart.reference());
            orderLifecycleService.recordPaymentReference(order.getId(), paymentStart.reference());
            orderRepository.save(order);
            session.setAttribute("pendingOrderId", order.getId());
            session.setAttribute("lastOrderId", order.getId());
            if (paymentStart.redirectUrl() != null) {
                return "redirect:" + paymentStart.redirectUrl();
            }
            model.addAttribute("paymentAction", paymentStart.formAction());
            model.addAttribute("paymentFields", paymentStart.formFields());
            return "payway-redirect";
        } catch (RuntimeException e) {
            orderLifecycleService.cancelPendingPayment(order.getId());
            if (order.getId().equals(session.getAttribute("lastOrderId"))) {
                session.removeAttribute("lastOrderId");
            }
            throw e;
        }
    }

    @GetMapping("/checkout/success/{id}")
    public String orderSuccess(@PathVariable Long id, HttpSession session, Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout/success/" + id);
        }
        Order order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return "redirect:/shop";
        }
        requireSessionOrderAccess(order, session);
        model.addAttribute("order", order);
        addAdminFlag(session, model);
        return "order-success";
    }

    @GetMapping("/checkout/payment/stripe/success")
    public String stripePaymentSuccess(
            @RequestParam Long orderId,
            @RequestParam("session_id") String sessionId,
            HttpSession session,
            Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }
        Order order = findPaymentOrder(orderId, "STRIPE");
        requireSessionOrderAccess(order, session);
        if ("COMPLETED".equals(order.getStatus())) {
            if (!sessionId.equals(order.getPaymentReference())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment reference does not match the order");
            }
            clearCartForCompletedOrder(order, session);
            model.addAttribute("order", order);
            addAdminFlag(session, model);
            return "order-success";
        }
        paymentService.verifyStripePayment(order, sessionId);
        order = orderLifecycleService.markPaid(orderId, sessionId);
        shoppingCartService.clearWebCart(session);
        session.removeAttribute("pendingOrderId");
        session.setAttribute("lastOrderId", order.getId());
        model.addAttribute("order", order);
        addAdminFlag(session, model);
        return "order-success";
    }

    @PostMapping(value = "/checkout/payment/stripe/webhook", consumes = "application/json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> stripePaymentWebhook(
            @RequestBody String payload,
            @RequestHeader("Stripe-Signature") String signature) {
        HostedPaymentService.StripeWebhookEvent event =
                paymentService.verifyStripeWebhook(payload, signature);
        if (!"checkout.session.completed".equals(event.type())
                && !"checkout.session.async_payment_succeeded".equals(event.type())) {
            return ResponseEntity.ok(Map.of("received", true));
        }

        Long orderId;
        try {
            orderId = Long.valueOf(event.orderId());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order reference", e);
        }
        Order order = findPaymentOrder(orderId, "STRIPE");
        paymentService.verifyStripePayment(order, event.sessionId());
        orderLifecycleService.markPaid(orderId, event.sessionId());
        return ResponseEntity.ok(Map.of("received", true));
    }

    @GetMapping("/checkout/payment/paypal/success")
    public String paypalPaymentSuccess(
            @RequestParam Long orderId,
            @RequestParam("token") String paypalOrderId,
            HttpSession session,
            Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }
        Order order = findPaymentOrder(orderId, "PAYPAL");
        requireSessionOrderAccess(order, session);
        if ("COMPLETED".equals(order.getStatus())) {
            if (!paypalOrderId.equals(order.getPaymentReference())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment reference does not match the order");
            }
            clearCartForCompletedOrder(order, session);
            model.addAttribute("order", order);
            addAdminFlag(session, model);
            return "order-success";
        }
        paymentService.captureAndVerifyPayPal(order, paypalOrderId);
        order = orderLifecycleService.markPaid(orderId, paypalOrderId);
        shoppingCartService.clearWebCart(session);
        session.removeAttribute("pendingOrderId");
        session.setAttribute("lastOrderId", order.getId());
        model.addAttribute("order", order);
        addAdminFlag(session, model);
        return "order-success";
    }

    @GetMapping("/checkout/payment/payway/success")
    public String payWayPaymentSuccess(
            @RequestParam Long orderId,
            HttpSession session,
            Model model) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }
        Order order = findPaymentOrder(orderId, "PAYWAY");
        requireSessionOrderAccess(order, session);
        if ("COMPLETED".equals(order.getStatus())) {
            paymentService.verifyPayWayPayment(order, order.getPaymentReference());
            clearCartForCompletedOrder(order, session);
            model.addAttribute("order", order);
            addAdminFlag(session, model);
            return "order-success";
        }
        paymentService.verifyPayWayPayment(order, order.getPaymentReference());
        order = orderLifecycleService.markPaid(orderId, order.getPaymentReference());
        shoppingCartService.clearWebCart(session);
        session.removeAttribute("pendingOrderId");
        session.setAttribute("lastOrderId", order.getId());
        model.addAttribute("order", order);
        addAdminFlag(session, model);
        return "order-success";
    }

    @PostMapping("/checkout/payment/payway/notify")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> payWayPaymentNotification(
            @RequestBody Map<String, Object> payload) {
        Object rawTransactionId = payload.get("tran_id");
        String transactionId = rawTransactionId == null ? null : rawTransactionId.toString();
        if (transactionId == null || transactionId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("success", false));
        }
        Order order = orderRepository.findByPaymentReference(transactionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        paymentService.verifyPayWayPayment(order, transactionId);
        orderLifecycleService.markPaid(order.getId(), transactionId);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @GetMapping("/checkout/payment/cancel/{orderId}/{cancelToken}")
    public String cancelPayment(
            @PathVariable Long orderId,
            @PathVariable String cancelToken,
            HttpSession session) {
        if (!AuthSessionSupport.isAuthenticated(session)) {
            return AuthSessionSupport.redirectToLogin(session, "/checkout");
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!cancelToken.equals(order.getPaymentCancelToken())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        orderLifecycleService.cancelPendingPayment(orderId);
        if (Long.valueOf(orderId).equals(session.getAttribute("pendingOrderId"))) {
            session.removeAttribute("pendingOrderId");
        }
        if (Long.valueOf(orderId).equals(session.getAttribute("lastOrderId"))) {
            session.removeAttribute("lastOrderId");
        }
        return "redirect:/checkout?paymentCancelled";
    }

    private Order findPaymentOrder(Long orderId, String provider) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!provider.equals(order.getPaymentProvider())
                || !List.of("PAYMENT_PENDING", "COMPLETED").contains(order.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order is not awaiting payment");
        }
        return order;
    }

    private void prepareCheckoutModel(
            HttpSession session,
            Model model,
            CartDto cart,
            String customerName,
            String email,
            String phoneNumber,
            String address,
            String city,
            String zipCode) {
        synchronizePendingPayment(session);
        model.addAttribute("cart", cart);
        model.addAttribute("cartCount", cart.getTotalQuantity());
        model.addAttribute("username", session.getAttribute("username"));
        model.addAttribute("customerName", customerName);
        model.addAttribute("email", email);
        model.addAttribute("phoneNumber", phoneNumber);
        model.addAttribute("address", address);
        model.addAttribute("city", city);
        model.addAttribute("zipCode", zipCode);
        addAdminFlag(session, model);
        addPaymentOptions(model);
        Order pendingOrder = getSessionPendingOrder(session);
        if (pendingOrder != null) {
            model.addAttribute("pendingPayment", true);
            model.addAttribute("pendingPaymentCancelUrl", "/checkout/payment/cancel/"
                    + pendingOrder.getId() + "/" + pendingOrder.getPaymentCancelToken());
        }
    }

    private Order synchronizePendingPayment(HttpSession session) {
        Object pendingOrderId = session.getAttribute("pendingOrderId");
        if (!(pendingOrderId instanceof Long id)) {
            if (pendingOrderId != null) {
                session.removeAttribute("pendingOrderId");
            }
            return null;
        }
        Order order = orderRepository.findById(id).orElse(null);
        if (order == null || "CANCELLED".equals(order.getStatus())) {
            session.removeAttribute("pendingOrderId");
            if (id.equals(session.getAttribute("lastOrderId"))) {
                session.removeAttribute("lastOrderId");
            }
            return null;
        }
        if ("COMPLETED".equals(order.getStatus())) {
            shoppingCartService.clearWebCart(session);
            session.removeAttribute("pendingOrderId");
            session.setAttribute("lastOrderId", id);
            return null;
        }
        if ("PAYMENT_PENDING".equals(order.getStatus())) {
            return order;
        }
        session.removeAttribute("pendingOrderId");
        return null;
    }

    private Order getSessionPendingOrder(HttpSession session) {
        Object pendingOrderId = session.getAttribute("pendingOrderId");
        if (pendingOrderId instanceof Long id) {
            return orderRepository.findById(id)
                    .filter(order -> "PAYMENT_PENDING".equals(order.getStatus()))
                    .orElse(null);
        }
        return null;
    }

    private void requireSessionOrderAccess(Order order, HttpSession session) {
        if (!order.getId().equals(session.getAttribute("pendingOrderId"))
                && !order.getId().equals(session.getAttribute("lastOrderId"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        if (!List.of("PLACED", "PAYMENT_PENDING", "COMPLETED").contains(order.getStatus())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
    }

    private void clearCartForCompletedOrder(Order order, HttpSession session) {
        if (order.getId().equals(session.getAttribute("pendingOrderId"))) {
            shoppingCartService.clearWebCart(session);
            session.removeAttribute("pendingOrderId");
            session.setAttribute("lastOrderId", order.getId());
        }
    }

    private void addPaymentOptions(Model model) {
        model.addAttribute("payWayEnabled", paymentService.isConfigured("PAYWAY"));
        model.addAttribute("stripeEnabled", paymentService.isConfigured("STRIPE"));
        model.addAttribute("paypalEnabled", paymentService.isConfigured("PAYPAL"));
    }

    private void addAdminFlag(HttpSession session, Model model) {
        model.addAttribute("isAdmin", userService.isAdmin((String) session.getAttribute("username")));
        model.addAttribute("profileImageUrl", AuthSessionSupport.resolveProfileImageUrl(session, userService));
    }

    private void refreshCart(CartDto cart) {
        cart.getItems().removeIf(item -> {
            Product product = productRepository.findById(item.getProductId()).orElse(null);
            if (product == null) {
                return true;
            }
            item.setProductName(product.getName());
            item.setImageUrl(product.getImageUrl());
            if (item.getAuctionId() == null) {
                item.setPrice(product.getPrice());
            }
            item.setStock(product.getStock());
            return false;
        });
    }
}