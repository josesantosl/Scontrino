-- Same receipts as the other locales with prices x6 (CNY), and a sixth store
-- (receipt 5 moves to it) to balance north and south China.
PRAGMA foreign_keys = ON;
BEGIN;

DELETE FROM Item;
DELETE FROM Receipt;
DELETE FROM LoyaltyCard;
DELETE FROM Product;
DELETE FROM ProductAlias;
DELETE FROM Store;

INSERT INTO Store (id, name, color, vatNumber) VALUES
 (1, '长旺',   0xFF8E24AA, NULL),  -- AEON: Malaysia, south China
 (2, '大顺发', 0xFF2E7D32, NULL),  -- RT-Mart: east China
 (3, '巨象',   0xFF1565C0, NULL),  -- Giant: Malaysia, Singapore
 (4, '千家',   0xFFEF6C00, NULL),  -- CR Vanguard: Shenzhen
 (5, '云虹',   0xFF1A237E, NULL),  -- Rainbow: Shenzhen
 (6, '价廉',   0xFFD32F2F, NULL);  -- Wumart: Beijing

INSERT INTO LoyaltyCard (storeId, cardNumber, position) VALUES
 (1, '2901357924682', 0),
 (3, '2904812345671', 1),
 (2, '2902468135790', 2),
 (4, '2907531864201', 3),
 (5, '2906172839401', 4),
 (6, '2903692581470', 5);

INSERT INTO Product (id, name, categoryId, alias) VALUES
 (1,  '纯牛奶 1L', 13, NULL),
 (2,  '花生油 1.8L', 10, NULL),
 (3,  '茉莉花茶 100g', 13, NULL),
 (4,  '广式腊肠 200g', 3, NULL),
 (5,  '香蕉', 2, NULL),
 (6,  '鸡蛋 10枚', 6, NULL),
 (7,  '馒头 6个', 8, NULL),
 (8,  '生抽 500ml', 10, NULL),
 (9,  '大米 1kg', 9, NULL),
 (10, '挂面 500g', 9, NULL),
 (11, '奶酪片 200g', 5, NULL),
 (12, '酸奶 4杯', 5, NULL),
 (13, '豆腐 400g', 7, NULL),
 (14, '豆豉鲮鱼罐头 227g', 4, NULL),
 (15, '西红柿', 2, NULL),
 (16, '苹果', 2, NULL),
 (17, '矿泉水 4x1.5L', 13, NULL),
 (18, '啤酒 6罐', 14, NULL),
 (19, '卫生纸 10卷', 15, NULL),
 (20, '薯片 150g', 11, NULL),
 (21, '苏打饼干 200g', 11, NULL),
 (22, '鸡胸肉 500g', 3, NULL),
 (23, '沐浴露 250ml', 16, NULL),
 (24, '绿豆 500g', 7, NULL);

-- Dates: UTC midnight in millis, like the date picker.
INSERT INTO Receipt (id, date, total, storeId, note, currency, tax) VALUES
 (1, strftime('%s','2026-11-26')*1000, 0, 3, NULL, 'CNY', 0),
 (2, strftime('%s','2026-11-24')*1000, 0, 1, NULL, 'CNY', 0),
 (3, strftime('%s','2026-11-21')*1000, 0, 2, NULL, 'CNY', 0),
 (4, strftime('%s','2026-11-19')*1000, 0, 4, NULL, 'CNY', 0),
 (5, strftime('%s','2026-11-16')*1000, 0, 6, NULL, 'CNY', 0),
 (6, strftime('%s','2026-11-13')*1000, 0, 5, NULL, 'CNY', 0),
 (7, strftime('%s','2026-11-09')*1000, 0, 3, NULL, 'CNY', 0),
 (8, strftime('%s','2026-11-05')*1000, 0, 1, NULL, 'CNY', 0);

-- (receiptId, productId, unit price, quantity, weight in grams)
INSERT INTO Item (receiptId, productId, price, quantity, weight) VALUES
 -- 1 巨象 26/11
 (1, 1, 6.30, 2, 1), (1, 7, 7.74, 1, 500), (1, 5, 9.54, 1, 850), (1, 20, 6.90, 1, 150), (1, 12, 5.94, 1, 500),
 -- 2 长旺 24/11
 (2, 2, 50.70, 1, 1800), (2, 1, 5.94, 2, 1), (2, 4, 14.10, 1, 200), (2, 15, 11.52, 1, 960), (2, 11, 24.90, 1, 200), (2, 3, 17.94, 1, 100),
 -- 3 大顺发 21/11
 (3, 10, 5.34, 1, 500), (3, 8, 5.70, 1, 500), (3, 2, 55.50, 1, 1800), (3, 1, 7.14, 1, 1), (3, 21, 11.10, 1, 200), (3, 18, 22.74, 1, NULL),
 -- 4 千家 19/11
 (4, 1, 6.54, 1, 1), (4, 6, 16.74, 1, NULL), (4, 22, 23.34, 1, 500), (4, 13, 4.50, 1, 400), (4, 9, 7.74, 1, 1000),
 -- 5 价廉 16/11
 (5, 3, 17.94, 1, 100), (5, 17, 11.88, 1, NULL), (5, 14, 17.10, 1, 227), (5, 16, 10.26, 1, 900), (5, 7, 7.50, 1, 500), (5, 19, 23.70, 1, NULL), (5, 24, 9.30, 1, 500),
 -- 6 云虹 13/11
 (6, 2, 53.94, 1, 1800), (6, 1, 6.90, 1, 1), (6, 23, 10.74, 1, NULL), (6, 12, 6.30, 1, 500),
 -- 7 巨象 09/11
 (7, 3, 19.14, 1, 100), (7, 5, 13.50, 1, 1200), (7, 10, 4.74, 1, 500), (7, 8, 5.10, 1, 500), (7, 6, 16.14, 1, NULL),
 -- 8 长旺 05/11
 (8, 1, 5.94, 1, 1), (8, 4, 14.10, 1, 200), (8, 20, 7.20, 1, 150), (8, 9, 7.50, 1, 1000), (8, 15, 8.70, 1, 720), (8, 11, 24.90, 1, 200);

UPDATE Receipt SET total = round((SELECT SUM(price * quantity) FROM Item WHERE Item.receiptId = Receipt.id), 2);

COMMIT;
PRAGMA wal_checkpoint(TRUNCATE);
