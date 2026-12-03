PRAGMA foreign_keys = ON;
BEGIN;

DELETE FROM Item;
DELETE FROM Receipt;
DELETE FROM LoyaltyCard;
DELETE FROM Product;
DELETE FROM ProductAlias;
DELETE FROM Store;

INSERT INTO Store (id, name, color, vatNumber) VALUES
 (1, 'Fresco',      0xFF1565C0, NULL),
 (2, 'Sunsbury''s', 0xFFEF6C00, NULL),
 (3, 'Liggl',       0xFF1A237E, NULL),
 (4, 'Asdeal',      0xFF2E7D32, NULL),
 (5, 'Morsels',     0xFFFBC02D, NULL);

INSERT INTO LoyaltyCard (storeId, cardNumber, position) VALUES
 (1, '2901357924682', 0),
 (3, '2904812345671', 1),
 (2, '2902468135790', 2),
 (4, '2907531864201', 3),
 (5, '2906172839401', 4);

INSERT INTO Product (id, name, categoryId, alias) VALUES
 (1,  'Semi-skimmed milk 1L', 13, NULL),
 (2,  'Extra virgin olive oil 1L', 10, NULL),
 (3,  'Teabags 80 pack', 13, NULL),
 (4,  'Smoked back bacon 300g', 3, NULL),
 (5,  'Bananas', 2, NULL),
 (6,  'Free range eggs 12 pack', 6, NULL),
 (7,  'Crumpets 6 pack', 8, NULL),
 (8,  'Chopped tomatoes 400g', 10, NULL),
 (9,  'Basmati rice 1kg', 9, NULL),
 (10, 'Spaghetti 500g', 9, NULL),
 (11, 'Mature cheddar 400g', 5, NULL),
 (12, 'Greek style yoghurt 500g', 5, NULL),
 (13, 'Baked beans 415g', 7, NULL),
 (14, 'Tuna chunks in brine 3 pack', 4, NULL),
 (15, 'Tomatoes', 2, NULL),
 (16, 'Gala apples', 2, NULL),
 (17, 'Still water 6x1.5L', 13, NULL),
 (18, 'Lager 4x440ml', 14, NULL),
 (19, 'Toilet roll 9 pack', 15, NULL),
 (20, 'Ready salted crisps 150g', 11, NULL),
 (21, 'Digestive biscuits 400g', 11, NULL),
 (22, 'Chicken breast fillets 500g', 3, NULL),
 (23, 'Shower gel 250ml', 16, NULL),
 (24, 'Red lentils 500g', 7, NULL);

-- Dates: UTC midnight in millis, like the date picker.
INSERT INTO Receipt (id, date, total, storeId, note, currency, tax) VALUES
 (1, strftime('%s','2026-11-26')*1000, 0, 3, NULL, 'GBP', 0),
 (2, strftime('%s','2026-11-24')*1000, 0, 1, NULL, 'GBP', 0),
 (3, strftime('%s','2026-11-21')*1000, 0, 2, NULL, 'GBP', 0),
 (4, strftime('%s','2026-11-19')*1000, 0, 4, NULL, 'GBP', 0),
 (5, strftime('%s','2026-11-16')*1000, 0, 1, NULL, 'GBP', 0),
 (6, strftime('%s','2026-11-13')*1000, 0, 5, NULL, 'GBP', 0),
 (7, strftime('%s','2026-11-09')*1000, 0, 3, NULL, 'GBP', 0),
 (8, strftime('%s','2026-11-05')*1000, 0, 1, NULL, 'GBP', 0);

-- (receiptId, productId, unit price, quantity, weight in g, or L for beverages)
INSERT INTO Item (receiptId, productId, price, quantity, weight) VALUES
 -- 1 Liggl 26/11
 (1, 1, 1.05, 2, 1), (1, 7, 1.29, 1, 330), (1, 5, 1.59, 1, 850), (1, 20, 1.15, 1, 150), (1, 12, 0.99, 1, 500),
 -- 2 Fresco 24/11
 (2, 2, 8.45, 1, 1000), (2, 1, 0.99, 2, 1), (2, 4, 2.35, 1, 300), (2, 15, 1.92, 1, 960), (2, 11, 4.15, 1, 400), (2, 3, 2.99, 1, 250),
 -- 3 Sunsbury's 21/11 (edit screenshot: first items have weights)
 (3, 10, 0.89, 1, 500), (3, 8, 0.95, 1, 400), (3, 2, 9.25, 1, 1000), (3, 1, 1.19, 1, 1), (3, 21, 1.85, 1, 400), (3, 18, 3.79, 1, NULL),
 -- 4 Asdeal 19/11
 (4, 1, 1.09, 1, 1), (4, 6, 2.79, 1, NULL), (4, 22, 3.89, 1, 500), (4, 13, 0.75, 1, 415), (4, 9, 1.29, 1, 1000),
 -- 5 Fresco 16/11
 (5, 3, 2.99, 1, 250), (5, 17, 1.98, 1, NULL), (5, 14, 2.85, 1, 360), (5, 16, 1.71, 1, 900), (5, 7, 1.25, 1, 330), (5, 19, 3.95, 1, NULL), (5, 24, 1.55, 1, 500),
 -- 6 Morsels 13/11
 (6, 2, 8.99, 1, 1000), (6, 1, 1.15, 1, 1), (6, 23, 1.79, 1, NULL), (6, 12, 1.05, 1, 500),
 -- 7 Liggl 09/11
 (7, 3, 3.19, 1, 250), (7, 5, 2.25, 1, 1200), (7, 10, 0.79, 1, 500), (7, 8, 0.85, 1, 400), (7, 6, 2.69, 1, NULL),
 -- 8 Fresco 05/11
 (8, 1, 0.99, 1, 1), (8, 4, 2.35, 1, 300), (8, 20, 1.20, 1, 150), (8, 9, 1.25, 1, 1000), (8, 15, 1.45, 1, 720), (8, 11, 4.15, 1, 400);

UPDATE Receipt SET total = round((SELECT SUM(price * quantity) FROM Item WHERE Item.receiptId = Receipt.id), 2);

COMMIT;
PRAGMA wal_checkpoint(TRUNCATE);
