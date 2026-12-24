(function (window, document) {
    'use strict';

    const STORAGE_KEY = 'shop-language';
    const originalTextNodes = new WeakMap();
    const originalAttrs = new WeakMap();
    const listeners = [];
    let observer = null;
    let applying = false;

    const SVG_FLAG_KH =
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 36 24" width="20" height="14" style="border-radius:3px;box-shadow:0 0 0 1px rgba(0,0,0,0.12);flex-shrink:0;">' +
        '<rect width="36" height="24" fill="#032EA1"/>' +
        '<rect y="6" width="36" height="12" fill="#E00025"/>' +
        '<path d="M18 8.2l-1.3 2.1h-1.8v1.3h-1.4v3.4h9v-3.4h-1.4v-1.3h-1.8L18 8.2zm-2.3 4.2h4.6v1.6h-4.6v-1.6z" fill="#FFFFFF"/>' +
        '</svg>';

    const SVG_FLAG_EN =
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 36 24" width="20" height="14" style="border-radius:3px;box-shadow:0 0 0 1px rgba(0,0,0,0.12);flex-shrink:0;">' +
        '<rect width="36" height="24" fill="#B22234"/>' +
        '<path d="M0 3.7h36M0 7.4h36M0 11.1h36M0 14.8h36M0 18.5h36M0 22.2h36" stroke="#FFFFFF" stroke-width="1.8"/>' +
        '<rect width="16" height="13" fill="#3C3B6E"/>' +
        '<circle cx="4" cy="3.5" r="0.9" fill="#FFF"/><circle cx="8" cy="3.5" r="0.9" fill="#FFF"/><circle cx="12" cy="3.5" r="0.9" fill="#FFF"/>' +
        '<circle cx="6" cy="6.5" r="0.9" fill="#FFF"/><circle cx="10" cy="6.5" r="0.9" fill="#FFF"/>' +
        '<circle cx="4" cy="9.5" r="0.9" fill="#FFF"/><circle cx="8" cy="9.5" r="0.9" fill="#FFF"/><circle cx="12" cy="9.5" r="0.9" fill="#FFF"/>' +
        '</svg>';

    // Exact phrase dictionary (English -> Khmer). Technical identifiers like ML.NET, SSA, SDCA, REST API, SKU, MAE, RMSE, MAPE, R² remain in technical form.
    const EXACT = {
        // Brand & Sidebar
        'Shopcart': 'Shopcart',
        'Shopcart Admin': 'អ្នកគ្រប់គ្រង Shopcart',
        'Store Admin': 'អ្នកគ្រប់គ្រងហាង',
        'General': 'ទូទៅ',
        'Store': 'ហាងទំនិញ',
        'Store dashboard': 'ផ្ទាំងគ្រប់គ្រងហាង',
        'Dashboard': 'ផ្ទាំងគ្រប់គ្រង',
        'Overview': 'ទិដ្ឋភាពទូទៅ',
        'Categories': 'ប្រភេទទំនិញ',
        'Products': 'ផលិតផល',
        'Orders': 'ការបញ្ជាទិញ',
        'Recent Orders': 'ការបញ្ជាទិញថ្មីៗ',
        'Shopping Cart': 'កន្ត្រកទំនិញ',
        'Shopping cart': 'កន្ត្រកទំនិញ',
        'AI & Analytics': 'AI និងការវិភាគ',
        'ML.NET Forecast': 'ការព្យាករណ៍ ML.NET',
        'Management': 'ការគ្រប់គ្រង',
        'Management modules': 'ម៉ូឌុលគ្រប់គ្រង',
        'Customers': 'អតិថិជន',
        'Payments': 'ការទូទាត់',
        'Auctions': 'ការដេញថ្លៃ',
        'Bidding': 'ការដាក់ដេញថ្លៃ',
        'Bids': 'ការដាក់ដេញថ្លៃ',
        'Auction Winners': 'អ្នកឈ្នះការដេញថ្លៃ',
        'Auction winners': 'អ្នកឈ្នះការដេញថ្លៃ',
        'REST API': 'REST API',
        'View Store': 'មើលហាងទំនិញ',
        'View store': 'មើលហាងទំនិញ',
        'Administrator': 'អ្នកគ្រប់គ្រង',
        'Sign Out': 'ចាកចេញ',
        'Sign out': 'ចាកចេញ',

        // Dashboard Overview
        'Store Management / Overview': 'ការគ្រប់គ្រងហាង / ទិដ្ឋភាពទូទៅ',
        'Dashboard Overview': 'ទិដ្ឋភាពទូទៅនៃផ្ទាំងគ្រប់គ្រង',
        'Sales Revenue': 'ចំណូលពីការលក់',
        'View': 'មើល',
        'View All': 'មើលទាំងអស់',
        'Product Categories': 'ប្រភេទផលិតផល',
        'Catalog classification': 'ចំណាត់ថ្នាក់កាតាឡុកទំនិញ',
        'Latest Customer Orders': 'ការបញ្ជាទិញចុងក្រោយរបស់អតិថិជន',
        'Real-time store transactions': 'ប្រតិបត្តិការទិញលក់ក្នុងហាងជាក់ស្តែង',
        'Order #': 'លេខ Order',
        'Customer': 'អតិថិជន',
        'Amount': 'ទឹកប្រាក់',
        'Status': 'ស្ថានភាព',
        'No orders recorded yet.': 'មិនទាន់មានការបញ្ជាទិញនៅឡើយទេ។',

        // Categories & Products Management
        'Categories Management': 'ការគ្រប់គ្រងប្រភេទទំនិញ',
        'Store departments and product catalog groups': 'ផ្នែកលក់ និងក្រុមប្រភេទផលិតផលក្នុងហាង',
        'Add Category': 'បន្ថែមប្រភេទ',
        'View Products': 'មើលផលិតផល',
        'Add New Category': 'បន្ថែមប្រភេទថ្មី',
        'Edit Category': 'កែប្រែប្រភេទទំនិញ',
        'Category Name': 'ឈ្មោះប្រភេទ',
        'Category Icon': 'រូបតំណាងប្រភេទ',
        'Create Category': 'បង្កើតប្រភេទ',
        'Products Management': 'ការគ្រប់គ្រងផលិតផល',
        'Manage your store products, pricing, stock, and descriptions directly from the dashboard': 'គ្រប់គ្រងផលិតផល តម្លៃ ស្តុក និងការពិពណ៌នាដោយផ្ទាល់ពីផ្ទាំងគ្រប់គ្រង',
        'Add Product': 'បន្ថែមផលិតផល',
        'Add New Product': 'បន្ថែមផលិតផលថ្មី',
        'Edit Product': 'កែប្រែផលិតផល',
        'Product Name': 'ឈ្មោះផលិតផល',
        'Category': 'ប្រភេទ',
        'Description': 'ការពិពណ៌នា',
        'Upload Image': 'បញ្ចូលរូបភាព',
        'Badge / Label': 'ស្លាកសញ្ញា / Badge',
        'Price ($)': 'តម្លៃ ($)',
        'Stock Quantity': 'ចំនួនស្តុក',
        'Save Product': 'រក្សាទុកផលិតផល',
        'Save Changes': 'រក្សាទុកការផ្លាស់ប្តូរ',
        'Save changes': 'រក្សាទុកការផ្លាស់ប្តូរ',
        'Cancel': 'បោះបង់',
        'Close': 'បិទ',
        'Image': 'រូបភាព',
        'Price': 'តម្លៃ',
        'Stock Status': 'ស្ថានភាពស្តុក',
        'Actions': 'សកម្មភាព',
        'Edit': 'កែប្រែ',
        'Delete': 'លុប',
        'Out of stock': 'អស់ពីស្តុក',
        'No products match your search or filter criteria.': 'គ្មានផលិតផលត្រូវនឹងការស្វែងរក ឬតម្រងរបស់អ្នកទេ។',
        'Choose a category': 'ជ្រើសរើសប្រភេទ',
        'Optional. JPEG, PNG, WebP, or GIF; maximum 5 MB.': 'ជាជម្រើស៖ JPEG, PNG, WebP ឬ GIF អតិបរមា 5 MB។',
        'Optional. Leave empty to keep current image. Maximum 5 MB.': 'ជាជម្រើស៖ ទុកទទេដើម្បីរក្សារូបភាពបច្ចុប្បន្ន។ អតិបរមា 5 MB។',

        // Product Interactive Filters
        'Interactive Report Filters': 'តម្រងរបាយការណ៍អន្តរកម្ម',
        'Reset Filters': 'កំណត់តម្រងឡើងវិញ',
        'Search by product name, SKU, category...': 'ស្វែងរកតាមឈ្មោះផលិតផល SKU ប្រភេទ...',
        'Category:': 'ប្រភេទ៖',
        'All Categories': 'ប្រភេទទាំងអស់',
        'Status:': 'ស្ថានភាព៖',
        'All Statuses': 'ស្ថានភាពទាំងអស់',
        'In Stock': 'មានក្នុងស្តុក',
        'Low Stock': 'ស្តុកជិតអស់',
        'Out of Stock': 'អស់ពីស្តុក',
        'Popular': 'ពេញនិយម',
        'Best Seller': 'លក់ដាច់បំផុត',
        'Hot Deal': 'ប្រូមូសិនពិសេស',
        'Sale': 'បញ្ចុះតម្លៃ',
        'Trending': 'កំពុងពេញនិយម',
        'New': 'ថ្មី',
        'Featured': 'ពិសេស',
        'Premium': 'គុណភាពខ្ពស់',
        'Stock:': 'ស្តុក៖',
        'All Stock': 'ស្តុកទាំងអស់',
        'High (> 25)': 'ខ្ពស់ (> 25)',
        'Medium (10 - 25)': 'មធ្យម (10 - 25)',
        'Low (1 - 9)': 'ទាប (1 - 9)',
        'Out of Stock (0)': 'អស់ពីស្តុក (0)',
        'Sort:': 'តម្រៀប៖',
        'Default Order': 'លំដាប់ដើម',
        'Price: Low to High': 'តម្លៃ៖ ទាបទៅខ្ពស់',
        'Price: High to Low': 'តម្លៃ៖ ខ្ពស់ទៅទាប',
        'Stock: Low to High': 'ស្តុក៖ តិចទៅច្រើន',
        'Stock: High to Low': 'ស្តុក៖ ច្រើនទៅតិច',
        'Name: A to Z': 'ឈ្មោះ៖ A ទៅ Z',
        'Timeframe:': 'រយៈពេល៖',
        'All Time': 'គ្រប់ពេលវេលា',
        'Today': 'ថ្ងៃនេះ',
        'This Week': 'សប្តាហ៍នេះ',
        'This Month': 'ខែនេះ',
        'This Year': 'ឆ្នាំនេះ',
        'All product data visible': 'ទិន្នន័យផលិតផលទាំងអស់កំពុងបង្ហាញ',
        'Dashboard totals, orders, and all products are visible': 'សរុបផ្ទាំងគ្រប់គ្រង ការបញ្ជាទិញ និងផលិតផលទាំងអស់កំពុងបង្ហាញ',

        // Orders & Order Details Modal
        'Latest customer orders and payment details': 'ការបញ្ជាទិញថ្មីៗ និងព័ត៌មានលម្អិតនៃការទូទាត់',
        'Delivery Address': 'អាសយដ្ឋានដឹកជញ្ជូន',
        'Payment': 'ការទូទាត់',
        'Order Details': 'ព័ត៌មានលម្អិតការបញ្ជាទិញ',
        'Customer & Shipping': 'អតិថិជន និងការដឹកជញ្ជូន',
        'Order & Payment': 'ការបញ្ជាទិញ និងការទូទាត់',
        'Name:': 'ឈ្មោះ៖',
        'Email:': 'Email៖',
        'Phone:': 'ទូរស័ព្ទ៖',
        'Address:': 'អាសយដ្ឋាន៖',
        'Order Status:': 'ស្ថានភាព Order៖',
        'Payment Method:': 'វិធីសាស្ត្រទូទាត់៖',
        'Payment Status:': 'ស្ថានភាពទូទាត់៖',
        'Total:': 'សរុប៖',
        'Product': 'ផលិតផល',
        'Qty': 'ចំនួន',
        'Subtotal': 'សរុបរង',
        'Loading order items...': 'កំពុងផ្ទុកមុខទំនិញ...',
        'No order items found.': 'រកមិនឃើញមុខទំនិញក្នុងការបញ្ជាទិញទេ។',

        // Category names (data values)
        'Furniture': 'គ្រឿងសង្ហារិម',
        'Headphone': 'កាសស្តាប់',
        'Shoe': 'ស្បែកជើង',
        'Bag': 'កាបូប',
        'Laptop': 'កុំព្យូទ័រយួរដៃ (Laptop)',
        'Book': 'សៀវភៅ',
        'Uncategorized': 'មិនទាន់ចាត់ថ្នាក់',

        // Statuses & Payment Methods (data values)
        'COMPLETED': 'បានបញ្ចប់ (COMPLETED)',
        'SHIPPED': 'បានដឹកជញ្ជូន (SHIPPED)',
        'PROCESSING': 'កំពុងដំណើរការ (PROCESSING)',
        'PLACED': 'បានបញ្ជាទិញ (PLACED)',
        'PAYMENT_PENDING': 'រង់ចាំទូទាត់',
        'CANCELLED': 'បានបោះបង់ (CANCELLED)',
        'PENDING': 'កំពុងរង់ចាំ (PENDING)',
        'PAID': 'បានទូទាត់ (PAID)',
        'UNPAID': 'មិនទាន់ទូទាត់ (UNPAID)',
        'FAILED': 'បរាជ័យ (FAILED)',
        'REFUNDED': 'បានសងប្រាក់វិញ (REFUNDED)',
        'EXPIRED': 'ផុតកំណត់ (EXPIRED)',
        'ACTIVE': 'កំពុងដំណើរការ (ACTIVE)',
        'SCHEDULED': 'បានកំណត់ពេល (SCHEDULED)',
        'ENDED': 'បានបញ្ចប់ (ENDED)',
        'ADMIN': 'អ្នកគ្រប់គ្រង (ADMIN)',
        'CUSTOMER': 'អតិថិជន',
        'Cash on Delivery': 'ទូទាត់ពេលទទួលទំនិញ (COD)',
        'Stripe Card': 'កាត Stripe',
        'Credit or Debit card': 'កាតឥណទាន ឬឥណពន្ធ',

        // Admin Modules (dashboard-modules.html)
        'Manage user accounts, profile photos, roles (Admin / Customer), and CRUD actions. Administrators cannot delete themselves.': 'គ្រប់គ្រងគណនីអ្នកប្រើប្រាស់ រូបភាព តួនាទី (Admin / អតិថិជន) និងសកម្មភាព CRUD។ អ្នកគ្រប់គ្រងមិនអាចលុបគណនីខ្លួនឯងបានទេ។',
        'New user': 'អ្នកប្រើប្រាស់ថ្មី',
        'Username': 'ឈ្មោះអ្នកប្រើ',
        'Full name': 'ឈ្មោះពេញ',
        'Phone': 'លេខទូរស័ព្ទ',
        'Role': 'តួនាទី',
        'Customer (ROLE_USER)': 'អតិថិជន (ROLE_USER)',
        'Admin (ROLE_ADMIN)': 'អ្នកគ្រប់គ្រង (ROLE_ADMIN)',
        'Password': 'ពាក្យសម្ងាត់',
        'At least 8 characters': 'យ៉ាងតិច 8 តួអក្សរ',
        'Profile photo (optional)': 'រូបភាពគណនី (ជាជម្រើស)',
        'Create user': 'បង្កើតអ្នកប្រើ',
        'Clear': 'សម្អាត',
        'Remove current profile photo': 'លុបរូបភាពគណនីបច្ចុប្បន្ន',
        'User': 'អ្នកប្រើប្រាស់',
        'Provider': 'ប្រព័ន្ធផ្ទៀងផ្ទាត់',
        'Last login': 'ចូលប្រើចុងក្រោយ',
        'Current Admin': 'Admin បច្ចុប្បន្ន',
        'Set Admin': 'ដាក់ជា Admin',
        'Set Customer': 'ដាក់ជាអតិថិជន',
        'No registered users found.': 'រកមិនឃើញអ្នកប្រើប្រាស់ដែលបានចុះឈ្មោះទេ។',
        'Payment records': 'កំណត់ត្រាការទូទាត់',
        'Orders automatically receive a pending payment record. Record cash-on-delivery payments here; online payments are confirmed by their provider.': 'ការបញ្ជាទិញទទួលបានកំណត់ត្រារង់ចាំទូទាត់ដោយស្វ័យប្រវត្តិ។ កត់ត្រាការទូទាត់ពេលទទួលទំនិញនៅទីនេះ។',
        'Order': 'ការបញ្ជាទិញ',
        'Select an order': 'ជ្រើសរើសការបញ្ជាទិញ',
        'Reference': 'លេខយោង',
        'Record payment': 'កត់ត្រាការទូទាត់',
        'Order ID': 'លេខ ID ការបញ្ជាទិញ',
        'Update status': 'ធ្វើបច្ចុប្បន្នភាពស្ថានភាព',
        'No payment records yet.': 'មិនទាន់មានកំណត់ត្រាការទូទាត់នៅឡើយទេ។',
        'Product auctions': 'ការដេញថ្លៃផលិតផល',
        'Auctions open at their start time and automatically close & award the highest bidder at their end time. You can also close an open auction early before it ends.': 'ការដេញថ្លៃបើកតាមម៉ោងចាប់ផ្តើម និងបិទដោយស្វ័យប្រវត្តិដើម្បីប្រគល់ជូនអ្នកដេញថ្លៃខ្ពស់បំផុត។',
        'Select product': 'ជ្រើសរើសផលិតផល',
        'Starting price': 'តម្លៃចាប់ផ្តើម',
        'Starts at': 'ចាប់ផ្តើមនៅ',
        'Ends at': 'បញ្ចប់នៅ',
        'Create auction': 'បង្កើតការដេញថ្លៃ',
        'Quick duration:': 'រយៈពេលរហ័ស៖',
        'Starting': 'តម្លៃចាប់ផ្តើម',
        'Current': 'តម្លៃបច្ចុប្បន្ន',
        'Starts': 'ចាប់ផ្តើម',
        'Ends': 'បញ្ចប់',
        'No auctions yet.': 'មិនទាន់មានការដេញថ្លៃនៅឡើយទេ។',
        'Publish': 'ផ្សព្វផ្សាយ',
        'Bidding management': 'ការគ្រប់គ្រងការដេញថ្លៃ',
        'Review all bids or place a bid on behalf of the signed-in administrator.': 'ពិនិត្យការដាក់ដេញថ្លៃទាំងអស់ ឬដាក់ដេញថ្លៃជំនួសអ្នកគ្រប់គ្រង។',
        'Auction': 'ការដេញថ្លៃ',
        'Select an open auction': 'ជ្រើសរើសការដេញថ្លៃដែលកំពុងបើក',
        'Bid amount': 'ទឹកប្រាក់ដេញថ្លៃ',
        'Place bid': 'ដាក់ដេញថ្លៃ',
        'Bid ID': 'លេខ ID ដេញថ្លៃ',
        'Bidder user ID': 'ID អ្នកដេញថ្លៃ',
        'Placed': 'ពេលវេលាដាក់',
        'No bids yet.': 'មិនទាន់មានការដាក់ដេញថ្លៃនៅឡើយទេ។',
        'Winner records are awarded automatically when an auction ends or an administrator closes it.': 'កំណត់ត្រាអ្នកឈ្នះត្រូវបានផ្តល់ដោយស្វ័យប្រវត្តិនៅពេលការដេញថ្លៃបញ្ចប់។',
        'Winning bid': 'ការដេញថ្លៃឈ្នះ',
        'Winner user ID': 'ID អ្នកឈ្នះ',
        'Awarded at': 'បានប្រគល់នៅ',
        'No winners have been recorded.': 'មិនទាន់មានអ្នកឈ្នះត្រូវបានកត់ត្រាទេ។',
        'REST API catalog': 'កាតាឡុក REST API',
        'Use Postman with the browser\'s logged-in session cookie for protected endpoints. Full examples are in the project README.': 'ប្រើ Postman ជាមួយ session cookie ដែលបាន Login សម្រាប់ endpoint ដែលការពារ។ ឧទាហរណ៍ពេញលេញមាននៅក្នុង README។',
        'Module': 'ម៉ូឌុល',
        'Endpoints': 'Endpoints',
        'Access': 'សិទ្ធិចូលប្រើ',
        'Try public product API': 'សាកល្បង API ផលិតផលសាធារណៈ',

        // ML.NET Forecast Page (ml-forecast.html)
        'Admin Only': 'សម្រាប់ Admin តែប៉ុណ្ណោះ',
        'ML.NET 4.0 Forecasting': 'ការព្យាករណ៍ ML.NET 4.0',
        'ML.NET Sales Forecasting & Statistical Flow': 'ការព្យាករណ៍ការលក់ ML.NET និងលំហូរស្ថិតិ',
        'Loading historical sales & training ML.NET time-series model...': 'កំពុងផ្ទុកទិន្នន័យលក់ចាស់ៗ និង Train ម៉ូដែល ML.NET...',
        'Export CSV': 'ទាញយក CSV',
        'Run ML.NET Predict': 'ដំណើរការទស្សន៍ទាយ ML.NET',
        'Predicting...': 'កំពុងទស្សន៍ទាយ...',
        'Sales & Forecast Filters': 'តម្រងទិន្នន័យលក់ និងការទស្សន៍ទាយ',
        'Filter historical transactions before training ML.NET to predict next month and next year sales.': 'ច្រោះទិន្នន័យលក់ពីមុនៗ មុនពេលឱ្យ ML.NET រៀនដើម្បីទស្សន៍ទាយការលក់ខែបន្ទាប់ និងឆ្នាំបន្ទាប់។',
        'All Active Sales': 'ការលក់សកម្មទាំងអស់',
        'All Products': 'ផលិតផលទាំងអស់',
        'Year': 'ឆ្នាំ',
        'All': 'ទាំងអស់',
        'Month': 'ខែ',
        'All Months': 'គ្រប់ខែទាំងអស់',
        'January': 'មករា',
        'February': 'កុម្ភៈ',
        'March': 'មីនា',
        'April': 'មេសា',
        'May': 'ឧសភា',
        'June': 'មិថុនា',
        'July': 'កក្កដា',
        'August': 'សីហា',
        'September': 'កញ្ញា',
        'October': 'តុលា',
        'November': 'វិច្ឆិកា',
        'December': 'ធ្នូ',
        'Order Status': 'ស្ថានភាព Order',
        'Active (Non-Cancelled)': 'សកម្ម (មិនរាប់ការបោះបង់)',
        'All Orders': 'ការបញ្ជាទិញទាំងអស់',
        'Forecast Horizon': 'រយៈពេលទស្សន៍ទាយ',
        'Next Month (1M)': 'ខែបន្ទាប់ (1M)',
        'Next Quarter (3M)': 'ត្រីមាសបន្ទាប់ (3M)',
        'Next 6 Months (6M)': '6 ខែបន្ទាប់ (6M)',
        'Next Year (12M)': 'ឆ្នាំបន្ទាប់ (12M)',
        '18 Months': '18 ខែ',
        '2 Years (24M)': '2 ឆ្នាំ (24M)',
        'Apply Filter & Predict': 'អនុវត្តតម្រង និងទស្សន៍ទាយ',
        'Reset': 'កំណត់ឡើងវិញ',
        'Next Month Forecast': 'ការទស្សន៍ទាយខែបន្ទាប់',
        'Next Year Forecast (12M)': 'ការទស្សន៍ទាយឆ្នាំបន្ទាប់ (12M)',
        'Historical Sales (Filtered)': 'ការលក់ពីអតីតកាល (បានច្រោះ)',
        'ML.NET Model Accuracy': 'ភាពត្រឹមត្រូវនៃម៉ូដែល ML.NET',
        'Baseline': 'មូលដ្ឋានដើម',
        'Statistical Data & ML.NET Prediction Flowchart': 'Flowchart ស្ថិតិទិន្នន័យ និងការទស្សន៍ទាយ ML.NET',
        'Live pipeline flow from MySQL historical sales through ML.NET SSA & SDCA regression to future forecasts.': 'លំហូរទិន្នន័យជាក់ស្តែងពី MySQL ឆ្លងកាត់ ML.NET SSA & SDCA Regression ទៅជាការទស្សន៍ទាយនាពេលអនាគត។',
        'Step 1 · Data Source': 'ជំហាន 1 · ប្រភពទិន្នន័យ',
        'MySQL Sales DB': 'មូលដ្ឋានទិន្នន័យ MySQL',
        'Step 2 · Filter': 'ជំហាន 2 · ច្រោះទិន្នន័យ',
        'Filtered Records': 'ទិន្នន័យដែលបានច្រោះ',
        'Step 3 · Time Series': 'ជំហាន 3 · Time Series',
        'Monthly Aggregation': 'ការបង្រួមទិន្នន័យប្រចាំខែ',
        'Step 4 · ML.NET': 'ជំហាន 4 · ML.NET',
        'SSA + SDCA Train': 'ការហ្វឹកហាត់ SSA + SDCA',
        'Step 5 · Prediction': 'ជំហាន 5 · ការទស្សន៍ទាយ',
        'Next Month / Year': 'ខែបន្ទាប់ / ឆ្នាំបន្ទាប់',
        'Historical Sales vs. ML.NET Forecast Trend (with 95% Confidence Band)': 'និន្នាការការលក់អតីតកាល ធៀបនឹងការទស្សន៍ទាយ ML.NET (95% CI)',
        'Monthly revenue trajectory comparing past actuals, ML.NET fitted curve, and future predictions.': 'ប្រៀបធៀបចំណូលជាក់ស្តែងពីអតីតកាល ខ្សែកោង ML.NET និងការទស្សន៍ទាយអនាគត។',
        'Category Historical vs. Next-Year ML.NET Forecast': 'ចំណូលអតីតកាលតាមប្រភេទ ធៀបនឹងការទស្សន៍ទាយឆ្នាំបន្ទាប់',
        'Revenue comparison across store categories.': 'ការប្រៀបធៀបចំណូលរវាងប្រភេទទំនិញនីមួយៗ។',
        'Next-Year Revenue Share': 'សមាមាត្រចំណូលឆ្នាំបន្ទាប់',
        'Predicted distribution by category.': 'ការបែងចែកភាគរយរំពឹងទុកតាមប្រភេទ។',
        'Sales by Payment & Status': 'ការលក់តាមប្រព័ន្ធទូទាត់',
        'Filtered historical channel breakdown.': 'ការបំបែកតាមប្រភេទការទូទាត់ដែលបានច្រោះ។',
        'Category-Level ML.NET Forecast Summary': 'សង្ខេបការទស្សន៍ទាយ ML.NET តាមប្រភេទទំនិញ',
        'Predicted next month and next 12 months revenue & units per category.': 'ចំណូល និងចំនួនឯកតារំពឹងទុកសម្រាប់ខែបន្ទាប់ និង 12 ខែបន្ទាប់តាមប្រភេទនីមួយៗ។',
        'Historical Revenue': 'ចំណូលអតីតកាល',
        'Historical Units': 'ឯកតាអតីតកាល',
        'Next Year Forecast': 'ទស្សន៍ទាយឆ្នាំបន្ទាប់',
        'YoY Growth': 'កំណើន YoY',
        'Forecast Share': 'ភាគរយចំណែក',
        'Product-Level Sales Analysis & ML.NET Prediction': 'ការវិភាគការលក់តាមផលិតផល និងការទស្សន៍ទាយ ML.NET',
        'Every product across categories analyzed for next month and next year demand.': 'វិភាគផលិតផលគ្រប់ប្រភេទសម្រាប់តម្រូវការខែបន្ទាប់ និងឆ្នាំបន្ទាប់។',
        'Search product...': 'ស្វែងរកផលិតផល...',
        'Stock': 'ស្តុក',
        'Hist. Rev': 'ចំណូលចាស់',
        'Next Month': 'ខែបន្ទាប់',
        'Next Year': 'ឆ្នាំបន្ទាប់',
        'Trend': 'និន្នាការ',
        'Monthly Historical & Forecast Schedule': 'តារាងទិន្នន័យប្រចាំខែ (អតីតកាល និងទស្សន៍ទាយ)',
        'Month-by-month revenue, confidence bounds, and expected units.': 'ចំណូលប្រចាំខែ ចន្លោះទំនុកចិត្ត និងបរិមាណរំពឹងទុក។',
        'Type': 'ប្រភេទ',
        'Actual': 'ជាក់ស្តែង',
        'ML.NET Pred': 'ទស្សន៍ទាយ ML.NET',
        '95% CI Range': 'ចន្លោះ 95% CI',
        'Historical': 'អតីតកាល',
        'Forecast': 'ទស្សន៍ទាយ',
        'No category data for selected filters.': 'គ្មានទិន្នន័យប្រភេទសម្រាប់តម្រងដែលបានជ្រើសទេ។',
        'No products matched.': 'គ្មានផលិតផលត្រូវគ្នាទេ។',
        'No monthly points.': 'គ្មានទិន្នន័យប្រចាំខែទេ។',

        'ML.NET Sales Forecast': 'ការព្យាករណ៍ការលក់ ML.NET',
        'Run ML.NET': 'ដំណើរការ ML.NET',
        'Apply': 'អនុវត្ត',
        'Profit / Loss Outlook': 'ទស្សនវិស័យ ចំណេញ / ខាត',
        'Profit': 'ចំណេញ',
        'Loss': 'ខាត',
        'vs Historical Baseline': 'ធៀបនឹងមូលដ្ឋានអតីតកាល',
        'Actual vs. ML.NET Forecast': 'ចំណូលជាក់ស្តែង ធៀបនឹងការព្យាករណ៍ ML.NET',
        'Monthly': 'ប្រចាំខែ',
        'Yearly': 'ប្រចាំឆ្នាំ',
        'Sales & ML.NET Forecast Statistics': 'ស្ថិតិការលក់ និងការព្យាករណ៍ ML.NET',
        'Sales Breakdown — Actual vs Forecast': 'ការបំបែកការលក់ — ជាក់ស្តែង ធៀបនឹងព្យាករណ៍',
        'Same active filters': 'តាមតម្រងបច្ចុប្បន្ន',
        'Actual vs. Forecast Breakdown': 'តារាងបំបែក លើស / ខ្វះពីការព្យាករណ៍',
        'Profit / Loss & Forecast Breakdown': 'តារាងបំបែក ចំណេញ / ខាត និងការព្យាករណ៍',
        'Period': 'រយៈពេល',
        'Historical Actual / Baseline': 'ជាក់ស្តែង / មូលដ្ឋានអតីតកាល',
        'Variance': 'គម្លាត',
        'Variance (Actual - Forecast)': 'គម្លាត (ជាក់ស្តែង - ព្យាករណ៍)',
        'vs. Forecast': 'លើស / ខ្វះពីការព្យាករណ៍',
        'Beat Forecast': 'លើសពីការព្យាករណ៍',
        'Missed Forecast': 'ខ្វះពីការព្យាករណ៍',
        'Above Baseline': 'លើសមូលដ្ឋាន',
        'Below Baseline': 'ទាបជាងមូលដ្ឋាន',
        'Profit / Loss': 'លើស / ខ្វះពីការព្យាករណ៍',
        'Model Details': 'ព័ត៌មានលម្អិតអំពីម៉ូដែល',
        'Engine / Algorithm': 'ម៉ាស៊ីន / ក្បួនដោះស្រាយ',
        'MAE / RMSE': 'MAE / RMSE',
        'R² / MAPE': 'R² / MAPE',
        '95% CI (Next Month)': '95% CI (ខែបន្ទាប់)',
        '95% CI (Next Year)': '95% CI (ឆ្នាំបន្ទាប់)',
        'Training Window': 'រយៈពេលទិន្នន័យ Train',
        'Last Run': 'ដំណើរការចុងក្រោយ',
        'No forecast data': 'គ្មានទិន្នន័យព្យាករណ៍',
        'Mixed / Forecast': 'ចម្រុះ / ព្យាករណ៍',
        '(avg)': '(មធ្យម)',

        // Delivered / Live Auctions / Winners / Payments Toasts
        'DELIVERED': 'បានដឹកជញ្ជូន (DELIVERED)',
        'Live Bidding Updates Active': 'បច្ចុប្បន្នភាពដេញថ្លៃផ្ទាល់កំពុងសកម្ម',
        'Preview': 'មើលជាមុន',
        'Select a product': 'ជ្រើសរើសផលិតផល',
        'Current Bid': 'តម្លៃដេញថ្លៃបច្ចុប្បន្ន',
        'Highest Bidder': 'អ្នកដេញថ្លៃខ្ពស់បំផុត',
        'No bids': 'មិនទាន់មានការដេញថ្លៃ',
        'Won Item': 'ទំនិញដែលឈ្នះ',
        'Winner': 'អ្នកឈ្នះ',
        'Winners': 'អ្នកឈ្នះការដេញថ្លៃ',
        'customers': 'អតិថិជន',
        'payments': 'ការទូទាត់',
        'auctions': 'ការដេញថ្លៃ',
        'winners': 'អ្នកឈ្នះការដេញថ្លៃ',
        'rest-api': 'REST API',
        'Saved!': 'បានរក្សាទុក!',
        'Payment recorded successfully.': 'បានកត់ត្រាការទូទាត់ដោយជោគជ័យ។',

        // ML.NET algorithm strings
        'ML.NET Singular Spectrum Analysis (ForecastBySsa) + Seasonal SDCA Regression': 'ម៉ូដែល ML.NET Singular Spectrum Analysis (ForecastBySsa) + Seasonal SDCA Regression',
        'ML.NET SDCA Seasonal Regression (activated for < 6 months filtered series)': 'ម៉ូដែល ML.NET SDCA Seasonal Regression (សម្រាប់ទិន្នន័យតិចជាង 6 ខែ)',
        'ML.NET Single-Period Baseline (1 month in current filter)': 'មូលដ្ឋានទិន្នន័យ 1 ខែ (1 ខែក្នុងតម្រងបច្ចុប្បន្ន)',
        'No historical sales data matched the selected filters.': 'គ្មានទិន្នន័យលក់ពីអតីតកាលត្រូវនឹងតម្រងដែលបានជ្រើសទេ។',
        'ML.NET 4.0.2 (Microsoft.ML + Microsoft.ML.TimeSeries)': 'ML.NET 4.0.2 (Microsoft.ML + Microsoft.ML.TimeSeries)'
    };

    const CATEGORY_KH = {
        'furniture': 'គ្រឿងសង្ហារិម',
        'headphone': 'កាសស្តាប់',
        'shoe': 'ស្បែកជើង',
        'bag': 'កាបូប',
        'laptop': 'កុំព្យូទ័រយួរដៃ (Laptop)',
        'book': 'សៀវភៅ',
        'uncategorized': 'មិនទាន់ចាត់ថ្នាក់'
    };

    const PATTERNS = [
        [/^(\d[\d,]*)\s+items available$/i, (_, n) => `មាន ${n} មុខទំនិញ`],
        [/^View\s+(\d[\d,]*)\s+Items$/i, (_, n) => `មើល ${n} មុខទំនិញ`],
        [/^View All\s*\(([^)]+)\)$/i, (_, n) => `មើលទាំងអស់ (${n})`],
        [/^(\d[\d,]*)\s+in stock$/i, (_, n) => `នៅសល់ ${n}`],
        [/^(\d[\d,]*)\s+low stock$/i, (_, n) => `ស្តុកតិច ${n}`],
        [/^Showing All\s+(\d[\d,]*)\s+Products$/i, (_, n) => `បង្ហាញផលិតផលទាំងអស់ ${n}`],
        [/^Showing\s+(\d[\d,]*)\s+of\s+(\d[\d,]*)\s+Products$/i, (_, a, b) => `បង្ហាញ ${a} ក្នុងចំណោម ${b} ផលិតផល`],
        [/^(\d[\d,]*)\s+products and\s+(\d[\d,]*)\s+orders match the selected dashboard filters$/i, (_, p, o) => `ផលិតផល ${p} និងការបញ្ជាទិញ ${o} ត្រូវនឹងតម្រងដែលបានជ្រើស`],
        [/^No products match;\s+(\d[\d,]*)\s+orders match the selected filters\.$/i, (_, o) => `គ្មានផលិតផលត្រូវគ្នាទេ; មាន ${o} ការបញ្ជាទិញត្រូវនឹងតម្រង។`],
        [/^0 Products Found$/i, () => 'រកមិនឃើញផលិតផល (0)'],
        [/^All Users & Customers\s*\(([^)]+)\)$/i, (_, n) => `អ្នកប្រើប្រាស់ និងអតិថិជនទាំងអស់ (${n})`],
        [/^Auction #(\d+)\s+—\s+current\s+\$(.+)$/i, (_, id, price) => `ការដេញថ្លៃ #${id} — បច្ចុប្បន្ន $${price}`],
        [/^(\d[\d,]*)\s+Orders$/i, (_, n) => `${n} ការបញ្ជាទិញ`],
        [/^(\d[\d,]*)\s+Line Items$/i, (_, n) => `${n} មុខទំនិញ`],
        [/^(\d[\d,]*)\s+Months$/i, (_, n) => `${n} ខែ`],
        [/^(\d[\d,]*)\s+Categories\s*·\s*(\d[\d,]*)\s+Products$/i, (_, c, p) => `${c} ប្រភេទ · ${p} ផលិតផល`],
        [/^(\d[\d,]*)\s+Cats\s*·\s*(\d[\d,]*)\s+Prods$/i, (_, c, p) => `${c} ប្រភេទ · ${p} ផលិតផល`],
        [/^(\d[\d,]*)\s+orders\s*·\s*(\d[\d,]*)\s+units$/i, (_, o, u) => `${o} ការបញ្ជាទិញ · ${u} ឯកតា`],
        [/^Avg Order Value:\s*(.+)$/i, (_, v) => `តម្លៃបញ្ជាទិញមធ្យម៖ ${v}`],
        [/^95% CI:\s*(.+?)\s*·\s*~([\d.,]+)\s*units$/i, (_, rng, u) => `95% CI៖ ${rng} · ~${u} ឯកតា`],
        [/^Est\.\s*([\d.,]+)\s*units\s*·\s*~([\d.,]+)\s*orders$/i, (_, u, o) => `ប៉ាន់ស្មាន ${u} ឯកតា · ~${o} ការបញ្ជាទិញ`],
        [/^Trained on\s*(\d+)\s*months\s*\(([^)]+)\)$/i, (_, m, mdl) => `បាន Train លើ ${m} ខែ (${mdl})`],
        [/^Last run:\s*(.+)$/i, (_, dt) => `ដំណើរការចុងក្រោយ៖ ${dt}`],
        [/^Store management\s*\/\s*(.+)$/i, (_, mod) => `ការគ្រប់គ្រងហាង / ${EXACT[mod] || mod}`],
        [/^Target:\s*(.+)$/i, (_, t) => `គោលដៅ៖ ${t}`],
        [/^Period:\s*(.+)$/i, (_, t) => `រយៈពេល៖ ${t}`],
        [/^Month:\s*(.+)$/i, (_, t) => `ខែ៖ ${t}`],
        [/^(Next Month|Next Year|ខែបន្ទាប់|ឆ្នាំបន្ទាប់):\s*([+-]?[\d.,]+%)\s+vs\s+(\$[\d.,]+)\s+baseline$/i, (_, h, pct, base) => `${EXACT[h] || h}៖ ${pct} ធៀបនឹងមូលដ្ឋាន ${base}`],
        [/^(\d[\d,]*)\s+months$/i, (_, m) => `${m} ខែ`],
        [/^Payment status updated to\s+([A-Z_]+)\.?$/i, (_, st) => `ស្ថានភាពទូទាត់ត្រូវបានប្តូរទៅជា ${EXACT[st] || st}។`],
        [/^Auction #(\d+)$/i, (_, id) => `ការដេញថ្លៃ #${id}`],
        [/^Bid #(\d+)$/i, (_, id) => `ដេញថ្លៃ #${id}`]
    ];

    function getLanguage() {
        try {
            const saved = window.localStorage.getItem(STORAGE_KEY);
            if (saved === 'Eng' || saved === 'Khmer') {
                return saved;
            }
        } catch (ignored) {
        }
        return 'Khmer'; // Default Admin Dashboard to Khmer for immediate readability
    }

    function isKhmer() {
        return getLanguage() === 'Khmer';
    }

    function translateText(raw) {
        if (!raw || typeof raw !== 'string') return raw;
        const trimmed = raw.trim();
        if (!trimmed) return raw;

        if (Object.prototype.hasOwnProperty.call(EXACT, trimmed)) {
            return raw.replace(trimmed, EXACT[trimmed]);
        }
        for (let i = 0; i < PATTERNS.length; i++) {
            const [regex, fn] = PATTERNS[i];
            const match = trimmed.match(regex);
            if (match) {
                return raw.replace(trimmed, fn(...match));
            }
        }
        return raw;
    }

    function translateCategory(name) {
        if (!name || !isKhmer()) return name;
        const key = String(name).trim().toLowerCase();
        return CATEGORY_KH[key] || name;
    }

    function translateString(str) {
        return isKhmer() ? translateText(str) : str;
    }

    function applyToSubtree(root) {
        if (!root) return;
        const kh = isKhmer();

        const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
        let node = walker.nextNode();
        while (node) {
            const parent = node.parentElement;
            if (!parent || !['SCRIPT', 'STYLE', 'CODE', 'PRE'].includes(parent.tagName)) {
                let original = originalTextNodes.get(node);
                if (original === undefined) {
                    original = node.nodeValue;
                    originalTextNodes.set(node, original);
                } else if (node.nodeValue !== original && node.nodeValue !== translateText(original)) {
                    // Dynamic JS replaced the text content since our last pass
                    original = node.nodeValue;
                    originalTextNodes.set(node, original);
                }

                const nextValue = kh ? translateText(original) : original;
                if (node.nodeValue !== nextValue) {
                    node.nodeValue = nextValue;
                }
            }
            node = walker.nextNode();
        }

        if (root.querySelectorAll) {
            root.querySelectorAll('[placeholder], [title]').forEach(function (el) {
                let stored = originalAttrs.get(el);
                if (!stored) {
                    stored = {
                        placeholder: el.getAttribute('placeholder'),
                        title: el.getAttribute('title')
                    };
                    originalAttrs.set(el, stored);
                }
                if (stored.placeholder != null) {
                    el.setAttribute('placeholder', kh ? translateText(stored.placeholder) : stored.placeholder);
                }
                if (stored.title != null) {
                    el.setAttribute('title', kh ? translateText(stored.title) : stored.title);
                }
            });
        }
    }

    function updateSwitcherWidgets() {
        const kh = isKhmer();
        document.body.classList.toggle('khmer-language', kh);
        document.documentElement.lang = kh ? 'km' : 'en';

        document.querySelectorAll('[data-admin-lang-btn]').forEach(function (btn) {
            const btnLang = btn.getAttribute('data-admin-lang-btn');
            const active = (btnLang === 'Khmer' && kh) || (btnLang === 'Eng' && !kh);
            btn.classList.toggle('btn-success', active);
            btn.classList.toggle('text-white', active);
            btn.classList.toggle('btn-light', !active);
            btn.classList.toggle('text-dark', !active);
            btn.setAttribute('aria-pressed', active ? 'true' : 'false');
        });
    }

    function renderSwitcherMount(mountEl) {
        if (!mountEl || mountEl.dataset.mounted === 'true') return;
        mountEl.dataset.mounted = 'true';
        mountEl.innerHTML =
            '<div class="btn-group btn-group-sm shadow-sm rounded-pill overflow-hidden border bg-white p-1" role="group" aria-label="Language switcher">' +
            '  <button type="button" class="btn btn-sm rounded-pill d-inline-flex align-items-center gap-1 px-2 py-1 fw-semibold border-0" data-admin-lang-btn="Khmer" title="ភាសាខ្មែរ (Khmer)">' +
            SVG_FLAG_KH + '<span>ខ្មែរ</span>' +
            '  </button>' +
            '  <button type="button" class="btn btn-sm rounded-pill d-inline-flex align-items-center gap-1 px-2 py-1 fw-semibold border-0" data-admin-lang-btn="Eng" title="English">' +
            SVG_FLAG_EN + '<span>EN</span>' +
            '  </button>' +
            '</div>';

        mountEl.querySelectorAll('[data-admin-lang-btn]').forEach(function (btn) {
            btn.addEventListener('click', function () {
                setLanguage(btn.getAttribute('data-admin-lang-btn'));
            });
        });
    }

    function apply() {
        if (applying) return;
        applying = true;
        try {
            document.querySelectorAll('[data-admin-lang-switcher]').forEach(renderSwitcherMount);
            updateSwitcherWidgets();
            applyToSubtree(document.body);
        } finally {
            applying = false;
        }
    }

    function setLanguage(lang) {
        const normalized = lang === 'Eng' ? 'Eng' : 'Khmer';
        try {
            window.localStorage.setItem(STORAGE_KEY, normalized);
        } catch (ignored) {
        }
        const cookieCode = normalized === 'Khmer' ? 'Khmer' : 'English';
        fetch('/cookie/set-language?lang=' + encodeURIComponent(cookieCode), {
            credentials: 'same-origin'
        }).catch(function () { });

        apply();
        listeners.forEach(function (fn) {
            try { fn(normalized); } catch (ignored) { }
        });
    }

    function init() {
        apply();

        if (!observer && typeof MutationObserver === 'function') {
            observer = new MutationObserver(function (mutations) {
                if (applying) return;
                applying = true;
                try {
                    mutations.forEach(function (m) {
                        if (m.type === 'childList') {
                            m.addedNodes.forEach(function (added) {
                                if (added.nodeType === 1) {
                                    applyToSubtree(added);
                                } else if (added.nodeType === 3 && added.parentElement) {
                                    applyToSubtree(added.parentElement);
                                }
                            });
                        } else if (m.type === 'characterData' && m.target && m.target.parentElement) {
                            applyToSubtree(m.target.parentElement);
                        }
                    });
                } finally {
                    applying = false;
                }
            });
            observer.observe(document.body, {
                childList: true,
                subtree: true,
                characterData: true
            });
        }
    }

    window.AdminI18n = {
        getLanguage: getLanguage,
        isKhmer: isKhmer,
        setLanguage: setLanguage,
        apply: apply,
        translateString: translateString,
        translateCategory: translateCategory,
        onChange: function (fn) {
            if (typeof fn === 'function') listeners.push(fn);
        }
    };

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})(window, document);
