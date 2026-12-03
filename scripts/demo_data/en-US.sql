-- Same receipts as the other locales in USD, with US pack sizes (named in oz/lb,
-- stored in g or L). Prices exclude tax: a flat 8.875% sales tax is added on top
-- of every receipt.
PRAGMA foreign_keys = ON;
BEGIN;

DELETE FROM Item;
DELETE FROM Receipt;
DELETE FROM LoyaltyCard;
DELETE FROM Product;
DELETE FROM ProductAlias;
DELETE FROM Store;

INSERT INTO Store (id, name, color, vatNumber) VALUES
 (1, 'Walmore',         0xFF1565C0, NULL),
 (2, 'Trader Jim''s',   0xFFD32F2F, NULL),
 (3, 'Liggl',           0xFF1A237E, NULL),
 (4, 'Whole Feasts',    0xFF2E7D32, NULL),
 (5, 'Dollar Generous', 0xFFFBC02D, NULL);

INSERT INTO LoyaltyCard (storeId, cardNumber, position) VALUES
 (1, '2901357924682', 0),
 (3, '2904812345671', 1),
 (2, '2902468135790', 2),
 (4, '2907531864201', 3),
 (5, '2906172839401', 4);

INSERT INTO Product (id, name, categoryId, alias) VALUES
 (1,  'Whole milk 1/2 gal', 13, NULL),
 (2,  'Extra virgin olive oil 33.8 oz', 10, NULL),
 (3,  'Ground coffee 12 oz', 13, NULL),
 (4,  'Thick cut bacon 16 oz', 3, NULL),
 (5,  'Bananas', 2, NULL),
 (6,  'Large eggs 12 ct', 6, NULL),
 (7,  'Bagels 6 ct', 8, NULL),
 (8,  'Diced tomatoes 14.5 oz', 10, NULL),
 (9,  'Long grain rice 2 lb', 9, NULL),
 (10, 'Spaghetti 16 oz', 9, NULL),
 (11, 'Sharp cheddar 8 oz', 5, NULL),
 (12, 'Greek yogurt 32 oz', 5, NULL),
 (13, 'Black beans 15 oz', 7, NULL),
 (14, 'Chunk light tuna 4 pack', 4, NULL),
 (15, 'Roma tomatoes', 2, NULL),
 (16, 'Gala apples', 2, NULL),
 (17, 'Spring water 24 pack', 13, NULL),
 (18, 'Beer 12 pack', 14, NULL),
 (19, 'Toilet paper 12 rolls', 15, NULL),
 (20, 'Potato chips 8 oz', 11, NULL),
 (21, 'Chocolate chip cookies 13 oz', 11, NULL),
 (22, 'Chicken breasts 1.5 lb', 3, NULL),
 (23, 'Body wash 18 oz', 16, NULL),
 (24, 'Peanut butter 16 oz', 7, NULL);

-- Dates: UTC midnight in millis, like the date picker.
INSERT INTO Receipt (id, date, total, storeId, note, currency, tax) VALUES
 (1, strftime('%s','2026-11-26')*1000, 0, 3, NULL, 'USD', 0),
 (2, strftime('%s','2026-11-24')*1000, 0, 1, NULL, 'USD', 0),
 (3, strftime('%s','2026-11-21')*1000, 0, 2, NULL, 'USD', 0),
 (4, strftime('%s','2026-11-19')*1000, 0, 4, NULL, 'USD', 0),
 (5, strftime('%s','2026-11-16')*1000, 0, 1, NULL, 'USD', 0),
 (6, strftime('%s','2026-11-13')*1000, 0, 5, NULL, 'USD', 0),
 (7, strftime('%s','2026-11-09')*1000, 0, 3, NULL, 'USD', 0),
 (8, strftime('%s','2026-11-05')*1000, 0, 1, NULL, 'USD', 0);

-- (receiptId, productId, unit price before tax, quantity, weight in g, or L for beverages)
INSERT INTO Item (receiptId, productId, price, quantity, weight) VALUES
 -- 1 Liggl 11/26
 (1, 1, 2.15, 2, 1.89), (1, 7, 2.99, 1, 570), (1, 5, 1.09, 1, 850), (1, 20, 2.49, 1, 227), (1, 12, 4.29, 1, 907),
 -- 2 Walmore 11/24
 (2, 2, 9.97, 1, 1000), (2, 1, 2.09, 2, 1.89), (2, 4, 5.48, 1, 454), (2, 15, 2.87, 1, 960), (2, 11, 2.12, 1, 227), (2, 3, 7.98, 1, 340),
 -- 3 Trader Jim's 11/21 (edit screenshot: first items have weights)
 (3, 10, 1.29, 1, 454), (3, 8, 1.19, 1, 411), (3, 2, 10.99, 1, 1000), (3, 1, 2.49, 1, 1.89), (3, 21, 3.99, 1, 368), (3, 18, 12.99, 1, NULL),
 -- 4 Whole Feasts 11/19
 (4, 1, 2.39, 1, 1.89), (4, 6, 3.49, 1, NULL), (4, 22, 8.99, 1, 680), (4, 13, 1.15, 1, 425), (4, 9, 2.29, 1, 907),
 -- 5 Walmore 11/16
 (5, 3, 7.98, 1, 340), (5, 17, 4.98, 1, NULL), (5, 14, 4.62, 1, 567), (5, 16, 2.37, 1, 900), (5, 7, 2.78, 1, 570), (5, 19, 8.97, 1, NULL), (5, 24, 2.68, 1, 454),
 -- 6 Dollar Generous 11/13
 (6, 2, 11.50, 1, 1000), (6, 1, 2.69, 1, 1.89), (6, 23, 5.50, 1, NULL), (6, 12, 4.95, 1, 907),
 -- 7 Liggl 11/09
 (7, 3, 6.49, 1, 340), (7, 5, 1.54, 1, 1200), (7, 10, 0.99, 1, 454), (7, 8, 0.89, 1, 411), (7, 6, 2.89, 1, NULL),
 -- 8 Walmore 11/05
 (8, 1, 2.09, 1, 1.89), (8, 4, 5.48, 1, 454), (8, 20, 2.68, 1, 227), (8, 9, 2.12, 1, 907), (8, 15, 2.17, 1, 720), (8, 11, 2.12, 1, 227);

-- Sales tax on the whole receipt.
UPDATE Receipt SET tax = round(0.08875 *
  (SELECT SUM(price * quantity) FROM Item WHERE Item.receiptId = Receipt.id), 2);

UPDATE Receipt SET total = round((SELECT SUM(price * quantity) FROM Item WHERE Item.receiptId = Receipt.id) + tax, 2);

COMMIT;
PRAGMA wal_checkpoint(TRUNCATE);
