-- ============================================
-- word2sql 模拟业务数据库初始化脚本
-- 包含：用户、商品、分类、订单、订单项 等核心业务表
-- ============================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -------------------------------------------
-- 1. 用户表
-- -------------------------------------------
DROP TABLE IF EXISTS `users`;
CREATE TABLE `users` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `email` VARCHAR(100) NOT NULL COMMENT '邮箱',
    `phone` VARCHAR(20) DEFAULT NULL COMMENT '手机号',
    `gender` TINYINT DEFAULT 0 COMMENT '性别: 0=未知, 1=男, 2=女',
    `age` INT DEFAULT NULL COMMENT '年龄',
    `city` VARCHAR(50) DEFAULT NULL COMMENT '城市',
    `province` VARCHAR(50) DEFAULT NULL COMMENT '省份',
    `register_date` DATE NOT NULL COMMENT '注册日期',
    `last_login` DATETIME DEFAULT NULL COMMENT '最后登录时间',
    `vip_level` TINYINT DEFAULT 0 COMMENT 'VIP等级: 0=普通, 1=银卡, 2=金卡, 3=钻石',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0=禁用, 1=正常',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    UNIQUE KEY `uk_email` (`email`),
    KEY `idx_city` (`city`),
    KEY `idx_register_date` (`register_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- -------------------------------------------
-- 2. 商品分类表
-- -------------------------------------------
DROP TABLE IF EXISTS `categories`;
CREATE TABLE `categories` (
    `id` INT NOT NULL AUTO_INCREMENT COMMENT '分类ID',
    `name` VARCHAR(50) NOT NULL COMMENT '分类名称',
    `parent_id` INT DEFAULT 0 COMMENT '父分类ID, 0为顶级',
    `sort_order` INT DEFAULT 0 COMMENT '排序',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品分类表';

-- -------------------------------------------
-- 3. 商品表
-- -------------------------------------------
DROP TABLE IF EXISTS `products`;
CREATE TABLE `products` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '商品ID',
    `name` VARCHAR(200) NOT NULL COMMENT '商品名称',
    `category_id` INT NOT NULL COMMENT '分类ID',
    `brand` VARCHAR(50) DEFAULT NULL COMMENT '品牌',
    `price` DECIMAL(10,2) NOT NULL COMMENT '售价',
    `cost_price` DECIMAL(10,2) DEFAULT NULL COMMENT '成本价',
    `stock` INT DEFAULT 0 COMMENT '库存',
    `sales_count` INT DEFAULT 0 COMMENT '累计销量',
    `rating` DECIMAL(2,1) DEFAULT NULL COMMENT '评分(1-5)',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0=下架, 1=上架',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_category` (`category_id`),
    KEY `idx_brand` (`brand`),
    KEY `idx_price` (`price`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品表';

-- -------------------------------------------
-- 4. 订单表
-- -------------------------------------------
DROP TABLE IF EXISTS `orders`;
CREATE TABLE `orders` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单ID',
    `order_no` VARCHAR(32) NOT NULL COMMENT '订单编号',
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `total_amount` DECIMAL(12,2) NOT NULL COMMENT '订单总金额',
    `discount_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '优惠金额',
    `pay_amount` DECIMAL(12,2) NOT NULL COMMENT '实付金额',
    `payment_method` TINYINT DEFAULT NULL COMMENT '支付方式: 1=支付宝, 2=微信, 3=银行卡, 4=其他',
    `status` TINYINT DEFAULT 0 COMMENT '订单状态: 0=待支付, 1=已支付, 2=已发货, 3=已完成, 4=已取消, 5=已退款',
    `order_date` DATE NOT NULL COMMENT '下单日期',
    `pay_time` DATETIME DEFAULT NULL COMMENT '支付时间',
    `ship_time` DATETIME DEFAULT NULL COMMENT '发货时间',
    `complete_time` DATETIME DEFAULT NULL COMMENT '完成时间',
    `shipping_address` VARCHAR(500) DEFAULT NULL COMMENT '收货地址',
    `remark` VARCHAR(500) DEFAULT NULL COMMENT '订单备注',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_order_date` (`order_date`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单表';

-- -------------------------------------------
-- 5. 订单项表
-- -------------------------------------------
DROP TABLE IF EXISTS `order_items`;
CREATE TABLE `order_items` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单项ID',
    `order_id` BIGINT NOT NULL COMMENT '订单ID',
    `product_id` BIGINT NOT NULL COMMENT '商品ID',
    `product_name` VARCHAR(200) NOT NULL COMMENT '商品名称(快照)',
    `unit_price` DECIMAL(10,2) NOT NULL COMMENT '单价',
    `quantity` INT NOT NULL COMMENT '数量',
    `subtotal` DECIMAL(12,2) NOT NULL COMMENT '小计金额',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_order_id` (`order_id`),
    KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单项表';

-- -------------------------------------------
-- 6. 用户统计表
-- -------------------------------------------
DROP TABLE IF EXISTS `user_statistics`;
CREATE TABLE `user_statistics` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `total_orders` INT DEFAULT 0 COMMENT '累计订单数',
    `total_spent` DECIMAL(12,2) DEFAULT 0.00 COMMENT '累计消费金额',
    `avg_order_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '平均订单金额',
    `last_order_date` DATE DEFAULT NULL COMMENT '最后下单日期',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户统计表';

-- -------------------------------------------
-- 7. 每日订单统计表
-- -------------------------------------------
DROP TABLE IF EXISTS `order_daily_statistics`;
CREATE TABLE `order_daily_statistics` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `stat_date` DATE NOT NULL COMMENT '统计日期',
    `total_orders` INT DEFAULT 0 COMMENT '订单数',
    `total_amount` DECIMAL(12,2) DEFAULT 0.00 COMMENT '总金额',
    `total_users` INT DEFAULT 0 COMMENT '下单用户数',
    `avg_order_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '平均客单价',
    `new_users` INT DEFAULT 0 COMMENT '新注册用户数',
    `refund_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '退款金额',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_stat_date` (`stat_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日订单统计表';

-- -------------------------------------------
-- 8. 商品销售排行表
-- -------------------------------------------
DROP TABLE IF EXISTS `product_sales_ranking`;
CREATE TABLE `product_sales_ranking` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `product_id` BIGINT NOT NULL COMMENT '商品ID',
    `product_name` VARCHAR(200) NOT NULL COMMENT '商品名称',
    `category_id` INT NOT NULL COMMENT '分类ID',
    `monthly_sales` INT DEFAULT 0 COMMENT '月销量',
    `monthly_amount` DECIMAL(12,2) DEFAULT 0.00 COMMENT '月销售额',
    `monthly_rank` INT DEFAULT NULL COMMENT '月排名',
    `stat_month` VARCHAR(7) NOT NULL COMMENT '统计月份(YYYY-MM)',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_stat_month` (`stat_month`),
    KEY `idx_monthly_rank` (`monthly_rank`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品销售排行表';


-- ============================================
-- 模拟数据填充
-- ============================================

-- 分类数据
INSERT INTO `categories` (`id`, `name`, `parent_id`, `sort_order`) VALUES
(1, '电子产品', 0, 1),
(2, '服装鞋帽', 0, 2),
(3, '食品饮料', 0, 3),
(4, '家居日用', 0, 4),
(5, '美妆护肤', 0, 5),
(6, '手机', 1, 1),
(7, '电脑', 1, 2),
(8, '耳机音箱', 1, 3),
(9, '男装', 2, 1),
(10, '女装', 2, 2),
(11, '零食', 3, 1),
(12, '饮品', 3, 2),
(13, '厨房用品', 4, 1),
(14, '洗护用品', 5, 1);

-- 用户数据（50个模拟用户）
INSERT INTO `users` (`username`, `email`, `phone`, `gender`, `age`, `city`, `province`, `register_date`, `vip_level`) VALUES
('zhang_san', 'zhangsan@email.com', '13800001001', 1, 28, '北京', '北京', '2024-01-15', 2),
('li_si', 'lisi@email.com', '13800001002', 2, 32, '上海', '上海', '2024-02-20', 3),
('wang_wu', 'wangwu@email.com', '13800001003', 1, 25, '广州', '广东', '2024-03-10', 1),
('zhao_liu', 'zhaoliu@email.com', '13800001004', 2, 30, '深圳', '广东', '2024-01-25', 2),
('sun_qi', 'sunqi@email.com', '13800001005', 1, 22, '杭州', '浙江', '2024-04-05', 0),
('zhou_ba', 'zhouba@email.com', '13800001006', 2, 27, '成都', '四川', '2024-02-15', 1),
('wu_jiu', 'wujiu@email.com', '13800001007', 1, 35, '武汉', '湖北', '2024-03-20', 2),
('zheng_shi', 'zhengshi@email.com', '13800001008', 2, 29, '南京', '江苏', '2024-05-01', 0),
('qian_yi', 'qianyi@email.com', '13800001009', 1, 26, '西安', '陕西', '2024-01-30', 1),
('chen_er', 'chener@email.com', '13800001010', 2, 31, '重庆', '重庆', '2024-04-15', 3),
('liu_mei', 'liumei@email.com', '13800001011', 2, 24, '长沙', '湖南', '2024-06-01', 0),
('huang_lei', 'huanglei@email.com', '13800001012', 1, 33, '天津', '天津', '2024-02-28', 2),
('yang_guang', 'yangguang@email.com', '13800001013', 1, 28, '苏州', '江苏', '2024-03-15', 1),
('xu_hong', 'xuhong@email.com', '13800001014', 2, 26, '青岛', '山东', '2024-05-10', 0),
('he_ping', 'heping@email.com', '13800001015', 1, 40, '大连', '辽宁', '2024-01-20', 3),
('lin_tao', 'lintao@email.com', '13800001016', 1, 29, '厦门', '福建', '2024-04-20', 1),
('gao_yuan', 'gaoyuan@email.com', '13800001017', 1, 23, '合肥', '安徽', '2024-06-15', 0),
('ma_li', 'mali@email.com', '13800001018', 2, 34, '昆明', '云南', '2024-02-10', 2),
('song_yu', 'songyu@email.com', '13800001019', 1, 27, '郑州', '河南', '2024-03-25', 1),
('tang_chen', 'tangchen@email.com', '13800001020', 2, 25, '福州', '福建', '2024-05-20', 0),
('ren_fei', 'renfei@email.com', '13800001021', 1, 31, '济南', '山东', '2024-01-10', 2),
('han_xue', 'hanxue@email.com', '13800001022', 2, 28, '无锡', '江苏', '2024-04-08', 1),
('feng_yun', 'fengyun@email.com', '13800001023', 1, 36, '石家庄', '河北', '2024-02-05', 2),
('deng_chao', 'dengchao@email.com', '13800001024', 1, 30, '南宁', '广西', '2024-03-30', 1),
('cao_yang', 'caoyang@email.com', '13800001025', 2, 22, '贵阳', '贵州', '2024-06-20', 0),
('peng_bo', 'pengbo@email.com', '13800001026', 1, 29, '太原', '山西', '2024-01-28', 1),
('dong_mei', 'dongmei@email.com', '13800001027', 2, 33, '兰州', '甘肃', '2024-04-12', 2),
('wei_qiang', 'weiqiang@email.com', '13800001028', 1, 26, '海口', '海南', '2024-05-15', 0),
('jiang_hua', 'jianghua@email.com', '13800001029', 1, 38, '哈尔滨', '黑龙江', '2024-02-22', 3),
('tian_ye', 'tianye@email.com', '13800001030', 2, 24, '长春', '吉林', '2024-03-08', 0);

-- 商品数据（40个模拟商品）
INSERT INTO `products` (`name`, `category_id`, `brand`, `price`, `cost_price`, `stock`, `sales_count`, `rating`, `status`) VALUES
('iPhone 15 Pro', 6, 'Apple', 8999.00, 6500.00, 500, 1200, 4.8, 1),
('华为 Mate 60 Pro', 6, '华为', 6999.00, 4800.00, 300, 890, 4.7, 1),
('小米 14', 6, '小米', 3999.00, 2800.00, 800, 2100, 4.5, 1),
('OPPO Find X7', 6, 'OPPO', 4999.00, 3500.00, 400, 650, 4.4, 1),
('MacBook Pro 14', 7, 'Apple', 14999.00, 11000.00, 200, 320, 4.9, 1),
('联想 ThinkPad X1', 7, '联想', 9999.00, 7000.00, 150, 280, 4.5, 1),
('戴尔 XPS 15', 7, '戴尔', 11999.00, 8500.00, 100, 190, 4.6, 1),
('AirPods Pro 2', 8, 'Apple', 1799.00, 1100.00, 1000, 3500, 4.7, 1),
('Sony WH-1000XM5', 8, '索尼', 2299.00, 1500.00, 300, 780, 4.6, 1),
('JBL Flip 6', 8, 'JBL', 699.00, 400.00, 500, 1500, 4.3, 1),
('Nike Air Max 270', 9, 'Nike', 899.00, 450.00, 600, 2800, 4.4, 1),
('Adidas Ultraboost', 9, 'Adidas', 1099.00, 600.00, 400, 1900, 4.5, 1),
('李宁 韦德之道', 9, '李宁', 1299.00, 700.00, 200, 950, 4.6, 1),
('优衣库 羽绒服', 9, '优衣库', 599.00, 280.00, 1000, 5200, 4.2, 1),
('ZARA 连衣裙', 10, 'ZARA', 499.00, 200.00, 800, 3100, 4.1, 1),
('太平鸟 外套', 10, '太平鸟', 899.00, 450.00, 300, 1200, 4.3, 1),
('三只松鼠 坚果礼盒', 11, '三只松鼠', 168.00, 85.00, 2000, 8500, 4.5, 1),
('良品铺子 零食大礼包', 11, '良品铺子', 128.00, 65.00, 1500, 7200, 4.4, 1),
('农夫山泉 矿泉水箱', 12, '农夫山泉', 39.90, 18.00, 5000, 15000, 4.3, 1),
('元气森林 气泡水', 12, '元气森林', 59.90, 28.00, 3000, 12000, 4.4, 1),
('蒙牛 纯牛奶', 12, '蒙牛', 49.90, 25.00, 4000, 18000, 4.5, 1),
('美的 电饭煲', 13, '美的', 399.00, 200.00, 500, 2100, 4.4, 1),
('苏泊尔 炒锅', 13, '苏泊尔', 259.00, 120.00, 600, 3200, 4.3, 1),
('兰蔻 小黑瓶', 14, '兰蔻', 899.00, 500.00, 300, 1800, 4.7, 1),
('雅诗兰黛 眼霜', 14, '雅诗兰黛', 599.00, 320.00, 400, 2200, 4.6, 1),
('SK-II 神仙水', 14, 'SK-II', 1599.00, 900.00, 200, 950, 4.8, 1),
('薇诺娜 防晒霜', 14, '薇诺娜', 188.00, 80.00, 800, 4500, 4.5, 1),
('iPad Air', 6, 'Apple', 4799.00, 3200.00, 350, 720, 4.7, 1),
('vivo X100', 6, 'vivo', 3999.00, 2700.00, 450, 880, 4.4, 1),
('华为 MateBook X', 7, '华为', 10999.00, 7800.00, 120, 250, 4.6, 1),
('Bose QC45', 8, 'Bose', 2199.00, 1400.00, 250, 620, 4.5, 1),
('安踏 运动鞋', 9, '安踏', 499.00, 220.00, 700, 3800, 4.3, 1),
('H&M T恤', 10, 'H&M', 149.00, 50.00, 1200, 6500, 4.0, 1),
('百草味 果干', 11, '百草味', 49.90, 22.00, 2500, 9800, 4.3, 1),
('可口可乐 整箱', 12, '可口可乐', 45.90, 22.00, 4000, 16000, 4.4, 1),
('九阳 豆浆机', 13, '九阳', 349.00, 180.00, 400, 1800, 4.2, 1),
('欧莱雅 面膜', 14, '欧莱雅', 129.00, 55.00, 1000, 5600, 4.4, 1),
('一加 12', 6, '一加', 4299.00, 3000.00, 350, 550, 4.5, 1),
('华硕 ROG', 7, '华硕', 13999.00, 9800.00, 80, 150, 4.7, 1),
('漫步者 音箱', 8, '漫步者', 399.00, 180.00, 600, 2800, 4.3, 1);

-- 订单数据（生成近6个月的订单，约500条）
-- 使用存储过程批量生成
DELIMITER $$
CREATE PROCEDURE generate_orders()
BEGIN
    DECLARE i INT DEFAULT 1;
    DECLARE v_user_id BIGINT;
    DECLARE v_order_date DATE;
    DECLARE v_total DECIMAL(12,2);
    DECLARE v_pay DECIMAL(12,2);
    DECLARE v_status TINYINT;
    DECLARE v_pay_method TINYINT;
    DECLARE v_product_id BIGINT;
    DECLARE v_quantity INT;
    DECLARE v_order_id BIGINT;
    DECLARE v_product_price DECIMAL(10,2);
    DECLARE v_product_name VARCHAR(200);
    DECLARE j INT DEFAULT 0;
    DECLARE item_count INT;

    WHILE i <= 500 DO
        -- 随机用户
        SET v_user_id = FLOOR(1 + RAND() * 30);
        -- 随机日期（近6个月）
        SET v_order_date = DATE_SUB(CURDATE(), INTERVAL FLOOR(RAND() * 180) DAY);
        -- 随机支付方式
        SET v_pay_method = FLOOR(1 + RAND() * 4);
        -- 随机状态（权重偏向已完成）
        SET v_status = CASE
            WHEN RAND() < 0.6 THEN 3
            WHEN RAND() < 0.75 THEN 1
            WHEN RAND() < 0.85 THEN 2
            WHEN RAND() < 0.92 THEN 0
            WHEN RAND() < 0.97 THEN 4
            ELSE 5
        END;

        -- 生成订单
        SET v_total = 0;
        SET item_count = FLOOR(1 + RAND() * 3);
        SET j = 0;
        INSERT INTO `orders` (`order_no`, `user_id`, `total_amount`, `discount_amount`, `pay_amount`,
            `payment_method`, `status`, `order_date`, `pay_time`, `complete_time`)
        VALUES (
            CONCAT('ORD', DATE_FORMAT(v_order_date, '%Y%m%d'), LPAD(i, 6, '0')),
            v_user_id, 0, 0, 0, v_pay_method, v_status, v_order_date,
            CASE WHEN v_status >= 1 THEN DATE_ADD(v_order_date, INTERVAL FLOOR(RAND()*2) HOUR) ELSE NULL END,
            CASE WHEN v_status = 3 THEN DATE_ADD(v_order_date, INTERVAL FLOOR(3+RAND()*7) DAY) ELSE NULL END
        );
        SET v_order_id = LAST_INSERT_ID();

        -- 每个订单1-3个商品
        WHILE j < item_count DO
            SET v_product_id = FLOOR(1 + RAND() * 40);
            SET v_quantity = FLOOR(1 + RAND() * 3);
            SELECT `price`, `name` INTO v_product_price, v_product_name FROM `products` WHERE `id` = v_product_id LIMIT 1;

            INSERT INTO `order_items` (`order_id`, `product_id`, `product_name`, `unit_price`, `quantity`, `subtotal`)
            VALUES (v_order_id, v_product_id, v_product_name, v_product_price, v_quantity, v_product_price * v_quantity);

            SET v_total = v_total + v_product_price * v_quantity;
            SET j = j + 1;
        END WHILE;

        -- 更新订单金额
        SET v_pay = v_total * (1 - FLOOR(RAND() * 15) / 100);
        UPDATE `orders` SET `total_amount` = v_total, `pay_amount` = v_pay,
            `discount_amount` = v_total - v_pay WHERE `id` = v_order_id;

        SET i = i + 1;
    END WHILE;
END$$
DELIMITER ;

CALL generate_orders();
DROP PROCEDURE IF EXISTS generate_orders;

-- 填充用户统计表
INSERT INTO `user_statistics` (`user_id`, `total_orders`, `total_spent`, `avg_order_amount`, `last_order_date`)
SELECT
    u.id,
    COUNT(o.id),
    COALESCE(SUM(o.pay_amount), 0),
    COALESCE(AVG(o.pay_amount), 0),
    MAX(o.order_date)
FROM `users` u
LEFT JOIN `orders` o ON u.id = o.user_id AND o.status IN (1,2,3)
GROUP BY u.id;

-- 填充每日订单统计
INSERT INTO `order_daily_statistics` (`stat_date`, `total_orders`, `total_amount`, `total_users`, `avg_order_amount`, `new_users`)
SELECT
    o.order_date,
    COUNT(o.id),
    SUM(o.pay_amount),
    COUNT(DISTINCT o.user_id),
    AVG(o.pay_amount),
    (SELECT COUNT(*) FROM users u WHERE u.register_date = o.order_date)
FROM `orders` o
WHERE o.status IN (1,2,3)
GROUP BY o.order_date;

-- 填充商品销售排行（当月）
INSERT INTO `product_sales_ranking` (`product_id`, `product_name`, `category_id`, `monthly_sales`, `monthly_amount`, `monthly_rank`, `stat_month`)
SELECT
    p.id,
    p.name,
    p.category_id,
    COALESCE(SUM(oi.quantity), 0),
    COALESCE(SUM(oi.subtotal), 0),
    0,
    DATE_FORMAT(CURDATE(), '%Y-%m')
FROM `products` p
LEFT JOIN `order_items` oi ON p.id = oi.product_id
LEFT JOIN `orders` o ON oi.order_id = o.id
    AND o.status IN (1,2,3)
    AND DATE_FORMAT(o.order_date, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')
GROUP BY p.id, p.name, p.category_id
ORDER BY COALESCE(SUM(oi.subtotal), 0) DESC;

-- 更新月排名
SET @rank = 0;
UPDATE `product_sales_ranking`
SET `monthly_rank` = (@rank := @rank + 1)
WHERE `stat_month` = DATE_FORMAT(CURDATE(), '%Y-%m')
ORDER BY `monthly_amount` DESC;

-- 更新商品累计销量
UPDATE `products` p
SET p.sales_count = (
    SELECT COALESCE(SUM(oi.quantity), 0)
    FROM `order_items` oi
    JOIN `orders` o ON oi.order_id = o.id AND o.status IN (1,2,3)
    WHERE oi.product_id = p.id
);

SET FOREIGN_KEY_CHECKS = 1;
