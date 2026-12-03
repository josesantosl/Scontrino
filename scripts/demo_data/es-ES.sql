PRAGMA foreign_keys = ON;
BEGIN;

DELETE FROM Item;
DELETE FROM Receipt;
DELETE FROM LoyaltyCard;
DELETE FROM Product;
DELETE FROM ProductAlias;
DELETE FROM Store;

INSERT INTO Store (id, name, color, vatNumber) VALUES
 (1, 'Mercadillo', 0xFF2E7D32, NULL),
 (2, 'Carrefive', 0xFF1565C0, NULL),
 (3, 'Liggl',     0xFF1A237E, NULL),
 (4, 'Dina',      0xFFD32F2F, NULL),
 (5, 'Alcompo',   0xFFEF6C00, NULL);

INSERT INTO LoyaltyCard (storeId, cardNumber, position) VALUES
 (1, '2901357924682', 0),
 (3, '2904812345671', 1),
 (2, '2902468135790', 2),
 (4, '2907531864201', 3),
 (5, '2906172839401', 4);

INSERT INTO Product (id, name, categoryId, alias) VALUES
 (1,  'Leche semidesnatada 1L', 13, NULL),
 (2,  'Aceite de oliva virgen extra 1L', 10, NULL),
 (3,  'Café molido 250 g', 13, NULL),
 (4,  'Jamón serrano 100 g', 3, NULL),
 (5,  'Plátanos de Canarias', 2, NULL),
 (6,  'Huevos L 12 uds', 6, NULL),
 (7,  'Pan de molde 460 g', 8, NULL),
 (8,  'Tomate triturado 400 g', 10, NULL),
 (9,  'Arroz redondo 1 kg', 9, NULL),
 (10, 'Macarrones 500 g', 9, NULL),
 (11, 'Queso manchego 250 g', 5, NULL),
 (12, 'Yogur natural 4x125 g', 5, NULL),
 (13, 'Garbanzos cocidos 400 g', 7, NULL),
 (14, 'Atún en aceite 3x80 g', 4, NULL),
 (15, 'Tomates', 2, NULL),
 (16, 'Manzanas Golden', 2, NULL),
 (17, 'Agua mineral 6x1,5L', 13, NULL),
 (18, 'Cerveza 6x33cl', 14, NULL),
 (19, 'Papel higiénico 12 rollos', 15, NULL),
 (20, 'Patatas fritas 160 g', 11, NULL),
 (21, 'Galletas María 800 g', 11, NULL),
 (22, 'Pechuga de pollo 500 g', 3, NULL),
 (23, 'Gel de ducha 750 ml', 16, NULL),
 (24, 'Lentejas 1 kg', 7, NULL);

-- Dates: UTC midnight in millis, like the date picker.
INSERT INTO Receipt (id, date, total, storeId, note, currency, tax) VALUES
 (1, strftime('%s','2026-11-26')*1000, 0, 3, NULL, 'EUR', 0),
 (2, strftime('%s','2026-11-24')*1000, 0, 1, NULL, 'EUR', 0),
 (3, strftime('%s','2026-11-21')*1000, 0, 2, NULL, 'EUR', 0),
 (4, strftime('%s','2026-11-19')*1000, 0, 4, NULL, 'EUR', 0),
 (5, strftime('%s','2026-11-16')*1000, 0, 1, NULL, 'EUR', 0),
 (6, strftime('%s','2026-11-13')*1000, 0, 5, NULL, 'EUR', 0),
 (7, strftime('%s','2026-11-09')*1000, 0, 3, NULL, 'EUR', 0),
 (8, strftime('%s','2026-11-05')*1000, 0, 1, NULL, 'EUR', 0);

-- (receiptId, productId, unit price, quantity, weight in g, or L for beverages)
INSERT INTO Item (receiptId, productId, price, quantity, weight) VALUES
 -- 1 Liggl 26/11
 (1, 1, 1.05, 2, 1), (1, 7, 1.29, 1, 460), (1, 5, 1.59, 1, 850), (1, 20, 1.15, 1, 160), (1, 12, 0.99, 1, 500),
 -- 2 Mercadillo 24/11
 (2, 2, 8.45, 1, 1000), (2, 1, 0.99, 2, 1), (2, 4, 2.35, 1, 100), (2, 15, 1.92, 1, 960), (2, 11, 4.15, 1, 250), (2, 3, 2.99, 1, 250),
 -- 3 Carrefive 21/11 (edit screenshot: first items have weights)
 (3, 10, 0.89, 1, 500), (3, 8, 0.95, 1, 400), (3, 2, 9.25, 1, 1000), (3, 1, 1.19, 1, 1), (3, 21, 1.85, 1, 800), (3, 18, 3.79, 1, NULL),
 -- 4 Dina 19/11
 (4, 1, 1.09, 1, 1), (4, 6, 2.79, 1, NULL), (4, 22, 3.89, 1, 500), (4, 13, 0.75, 1, 400), (4, 9, 1.29, 1, 1000),
 -- 5 Mercadillo 16/11
 (5, 3, 2.99, 1, 250), (5, 17, 1.98, 1, NULL), (5, 14, 2.85, 1, 240), (5, 16, 1.71, 1, 900), (5, 7, 1.25, 1, 460), (5, 19, 3.95, 1, NULL), (5, 24, 1.55, 1, 1000),
 -- 6 Alcompo 13/11
 (6, 2, 8.99, 1, 1000), (6, 1, 1.15, 1, 1), (6, 23, 1.79, 1, NULL), (6, 12, 1.05, 1, 500),
 -- 7 Liggl 09/11
 (7, 3, 3.19, 1, 250), (7, 5, 2.25, 1, 1200), (7, 10, 0.79, 1, 500), (7, 8, 0.85, 1, 400), (7, 6, 2.69, 1, NULL),
 -- 8 Mercadillo 05/11
 (8, 1, 0.99, 1, 1), (8, 4, 2.35, 1, 100), (8, 20, 1.20, 1, 160), (8, 9, 1.25, 1, 1000), (8, 15, 1.45, 1, 720), (8, 11, 4.15, 1, 250);

UPDATE Receipt SET total = round((SELECT SUM(price * quantity) FROM Item WHERE Item.receiptId = Receipt.id), 2);

COMMIT;
PRAGMA wal_checkpoint(TRUNCATE);
