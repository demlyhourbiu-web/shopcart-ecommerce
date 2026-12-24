Shopcart

A Spring Boot web application for e-commerce, auctions, shopping cart/checkout, user dashboard, authentication (including Google OAuth 2.0 and email OTP verification), and administrator management.

Run locally

The application requires Java 17 and a MySQL database. Create/import the database using database_setup.sql from the repository root, then set DB_USERNAME and DB_PASSWORD (default local database: spring_auth_db).

Navigate into the twd folder and run:

cd twd
.\mvnw.cmd spring-boot:run


The site is available at http://localhost:8080. Cash on delivery works without gateway credentials. Online payment choices remain disabled until their required settings are present.

Google OAuth & Email / OTP Configuration

If you test Google sign-in or email OTP verification locally or in production, configure the relevant environment variables (do not commit secrets to Git):

Purpose

Environment Variables

Notes

Google OAuth 2.0

GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_REDIRECT_URI

GOOGLE_REDIRECT_URI defaults to ${app.base-url}/auth/google/callback.

Email / OTP (SMTP)

MAIL_HOST, MAIL_PORT, MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM

Defaults to smtp.gmail.com on port 587 with STARTTLS enabled.

Brevo (Production)

BREVO_API_KEY, MAIL_FROM, MAIL_SENDER_NAME

Available in application-prod.properties alongside SMTP settings.

Product REST API

The product CRUD API is available at http://localhost:8080/api/products:

Method

Endpoint

Behavior

GET

/api/products

List products

GET

/api/products/{id}

Get a product by ID

POST

/api/products

Create a product

PUT

/api/products/{id}

Replace a product's editable fields

DELETE

/api/products/{id}

Delete a product

Test with Postman

For POST and PUT, select Body → raw → JSON and send name, price, and qty. For GET and DELETE, no request body is needed.

GET all products

GET http://localhost:8080/api/products


GET one product

GET http://localhost:8080/api/products/1


POST a product

POST http://localhost:8080/api/products
Content-Type: application/json


{
  "name": "Laptop Dell",
  "price": 750,
  "qty": 10
}


Expected status: 201 Created.

PUT an existing product

PUT http://localhost:8080/api/products/1
Content-Type: application/json


{
  "name": "Laptop HP",
  "price": 850,
  "qty": 15
}


Expected status: 200 OK, with the updated product in the response.

DELETE a product

DELETE http://localhost:8080/api/products/1


Expected status: 204 No Content.

The API maps qty to the product's stored stock value. Missing product IDs return 404 Not Found; creation returns 201 Created, and successful deletion returns 204 No Content. Product reads are public; creating, updating, and deleting require a logged-in administrator session. In Postman, send the administrator's JSESSIONID cookie with these write requests.

REST API modules

The API uses the application's session authentication. Register and log in first; Postman should retain the JSESSIONID cookie for authenticated requests. Registration always creates a regular customer account. Create or promote an administrator with the bootstrap settings below. Validation errors return 400, missing records return 404, and permission failures return 401 or 403.

Module

Endpoints

Access

Authentication

POST /api/auth/register, /api/auth/login, /api/auth/logout

Public; logout ends the current session

Categories

GET /api/categories, GET /api/categories/{id}, POST /api/categories, PUT /api/categories/{id}, DELETE /api/categories/{id}

Reads public; changes admin-only

Products

GET /api/products, GET /api/products/{id}, POST /api/products, PUT /api/products/{id}, DELETE /api/products/{id}, GET /api/products/search?keyword=phone

Reads/search public; changes admin-only

Customers

GET /api/customers, GET /api/customers/{id}, POST /api/customers, PUT /api/customers/{id}, DELETE /api/customers/{id}

Admin-only

Cart

GET /api/cart, POST /api/cart/items, PUT /api/cart/items/{productId}, DELETE /api/cart/items/{productId}, DELETE /api/cart

Logged-in user; persisted per account

Orders

GET /api/orders, GET /api/orders/{id}, POST /api/orders, PUT /api/orders/{id}/status

Create requires login; reads/status updates admin-only

Payments

GET /api/payments, GET /api/payments/{id}, GET /api/payments/order/{orderId}, POST /api/payments, PUT /api/payments/{id}/status

Admin-only; online payment status is provider-verified

Auctions

GET /api/auctions, GET /api/auctions/{id}, POST /api/auctions, PUT /api/auctions/{id}, DELETE /api/auctions/{id}, POST /api/auctions/{id}/close

Reads public; auction management admin-only

Bidding

GET /api/auctions/{id}/bids, POST /api/auctions/{id}/bids

Read public; bidding requires login

Auction winners

GET /api/auction-winners, GET /api/auction-winners/{auctionId}

Public; generated when an auction closes

Example requests

Register and log in

POST http://localhost:8080/api/auth/register
Content-Type: application/json


{
  "username": "buyer",
  "email": "buyer@example.com",
  "password": "secure-pass-123",
  "fullName": "Example Buyer",
  "phoneNumber": "012345678"
}


Use POST /api/auth/login with {"username":"buyer","password":"secure-pass-123"}. The response contains the user profile only; the password is never returned.

Create a category (administrator session required)

{
  "name": "Electronics",
  "icon": "bi-laptop"
}


Create a product (administrator session required)

{
  "name": "Laptop Dell",
  "description": "14-inch laptop",
  "price": 750.00,
  "quantity": 10,
  "image": "/uploads/laptop.png",
  "categoryId": 1,
  "status": true
}


quantity and the existing qty field are accepted and map to stored stock. Products include both quantity and qty in API responses for compatibility with the original product API.

Add a cart item (logged-in session required)

POST http://localhost:8080/api/cart/items
Content-Type: application/json


{
  "productId": 1,
  "quantity": 2
}


Cart writes validate product availability and stock. Creating an order reserves stock using the current database price; the API order request accepts customer contact/address fields and an items array of productId/quantity values. Orders created through the REST endpoint use cash on delivery. Administrator status updates allow the order flow PLACED → PROCESSING → SHIPPED → COMPLETED, or cancellation before payment.

Create an auction (administrator session required)

{
  "productId": 1,
  "startingPrice": 25.00,
  "startsAt": "2026-12-01T11:00:00",
  "endsAt": "2026-12-02T11:00:00"
}


Submit bids as {"amount":30.00} to POST /api/auctions/{id}/bids. The seller cannot bid on their own listing, bids must exceed the current price, and a database lock serializes competing bids. Expired auctions are closed by the scheduled service; the highest bid is recorded as the winner.

The database setup script (database_setup.sql) includes the required users, categories, products, customers, carts/cart items, orders/order items, payments, auctions, bids, and auction-winner tables. Development uses Hibernate schema updates; apply reviewed schema changes before using the production profile, which validates the schema. The administrator sidebar links to the Customer, Payment, Auction, Bidding, Winner, and REST API dashboard pages at /admin/modules/{customers|payments|auctions|bids|winners|rest-api}. These pages use the same session-protected APIs documented above; the customer storefront retains its own cart and checkout screens.

Payment gateway configuration

Set secrets in the application process environment; do not put real credentials in source files or commit them. Configure a publicly reachable HTTPS APP_BASE_URL before accepting payments outside local development.

Provider

Required environment variables

Notes

ABA PayWay

PAYWAY_MERCHANT_ID, PAYWAY_API_KEY

Defaults to the PayWay sandbox URL. Set PAYWAY_BASE_URL to the merchant's approved endpoint for production.

Stripe Checkout

STRIPE_SECRET_KEY, STRIPE_WEBHOOK_SECRET

Register https://<your-domain>/checkout/payment/stripe/webhook in Stripe for checkout.session.completed and checkout.session.async_payment_succeeded.

PayPal

PAYPAL_CLIENT_ID, PAYPAL_CLIENT_SECRET

Defaults to the PayPal sandbox API. Set PAYPAL_API_URL=https://api-m.paypal.com for production.

Stripe's webhook signing secret is required as well as its API key. Payments are confirmed against the provider before an order is marked paid. The application currently charges in USD; test each integration with sandbox credentials before enabling live credentials.

Administrator bootstrap

To create or promote an administrator, set both APP_BOOTSTRAP_ADMIN_USERNAME and APP_BOOTSTRAP_ADMIN_PASSWORD in the process environment. The password must be at least 16 characters. The configured account is updated at startup; remove these variables after the administrator has been provisioned if you do not want its password reset on subsequent starts.

Production

Set SPRING_PROFILES_ACTIVE=prod, DB_URL, DB_USERNAME, and DB_PASSWORD (along with APP_BASE_URL and other required integration variables). The production profile validates the existing database schema rather than altering it automatically, so apply any required schema changes before deployment. Only Actuator health and info endpoints are exposed, with health details hidden.