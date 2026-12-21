ALTER TABLE product ADD COLUMN image_url VARCHAR(500);

INSERT INTO category (name, slug, sort_order) VALUES ('美妆个护', 'beauty', 40);
INSERT INTO category (name, slug, sort_order) VALUES ('食品饮料', 'food', 50);
INSERT INTO category (name, slug, sort_order) VALUES ('运动户外', 'sports', 60);
INSERT INTO category (name, slug, sort_order) VALUES ('母婴玩具', 'kids', 70);
INSERT INTO category (name, slug, sort_order) VALUES ('图书文创', 'books', 80);

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '星云 Studio 头戴式降噪耳机', 'nebula-studio-headphones',
       '为通勤与专注时刻设计的头戴式耳机。柔和包裹耳廓的记忆棉耳罩搭配混合主动降噪，在地铁、航班或开放式办公室中留下属于自己的安静空间。支持双设备连接与 60 小时长续航，折叠后可轻松收进随身包。',
       '/images/products/nebula-studio-headphones.webp', 'PUBLISHED', '2026-12-18 10:27:00'
FROM category WHERE slug = 'digital';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '拾光 X100 复古微单相机', 'aurora-camera-x100',
       '把旅途里的光线认真收藏。X100 采用复古金属机身与高解析定焦镜头，直出色彩自然耐看，胶片模拟让街角、咖啡店和傍晚的天空都多了一层故事感。轻巧机身适合日常随身记录，也适合作为第一台认真拍照的相机。',
       '/images/products/aurora-camera-x100.webp', 'PUBLISHED', '2026-12-18 10:26:00'
FROM category WHERE slug = 'digital';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '潮汐 Mini 便携蓝牙音箱', 'tidal-mini-speaker',
       '巴掌大小的机身藏着饱满声场，织物网布与圆润边角让它自然融入书桌、厨房和露营场景。支持快速配对与双机立体声串联，防泼溅设计应对日常小意外，一次充电可连续播放约 16 小时。',
       '/images/products/tidal-mini-speaker.webp', 'PUBLISHED', '2026-12-18 10:25:00'
FROM category WHERE slug = 'digital';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '脉冲 Watch S 智能运动手表', 'pulse-watch-s',
       '从晨跑到睡眠恢复，一块表串起全天健康节奏。高亮常显屏幕、双频定位和丰富运动模式，配合全天心率与睡眠趋势记录；轻量机身适合训练时佩戴，简洁表盘也能自然融入通勤穿搭。',
       '/images/products/pulse-watch-s.webp', 'PUBLISHED', '2026-12-18 10:24:00'
FROM category WHERE slug = 'digital';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '栖木 实木落地阅读灯', 'qimu-floor-lamp',
       '温暖的灯光是客厅最好的留白。灯体选用自然木纹与哑光金属组合，可调节灯罩把柔和不刺眼的光线落在书页、沙发与茶几上。纤细底座不占空间，适合阅读角、床头和需要氛围感的夜晚。',
       '/images/products/qimu-floor-lamp.webp', 'PUBLISHED', '2026-12-18 10:23:00'
FROM category WHERE slug = 'home';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '云朵 水洗棉四件套', 'cloud-bedding',
       '经过水洗预缩处理的棉质面料，从第一次铺上就带着柔软松弛的触感。低饱和纯色与细腻肌理适合原木、奶油和北欧风卧室，透气亲肤，四季都能拥有干爽舒适的睡眠体验。',
       '/images/products/cloud-bedding.webp', 'PUBLISHED', '2026-12-18 10:22:00'
FROM category WHERE slug = 'home';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '轻舟 曲木餐椅', 'lento-dining-chair',
       '一体弯曲的座面顺着背部自然延展，坐下的瞬间就能感到恰到好处的承托。轻盈轮廓搭配纤细椅腿，既适合作为餐椅，也能放在书桌旁或阳台一角，让有限空间保持通透与从容。',
       '/images/products/lento-dining-chair.webp', 'PUBLISHED', '2026-12-18 10:21:00'
FROM category WHERE slug = 'home';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '晨间 厚釉陶瓷马克杯', 'morning-ceramic-mug',
       '圆润杯身与厚实杯壁留住饮品温度，手工感釉色在光线下呈现细腻层次。420ml 容量适合咖啡、拿铁或热茶，握感舒适，也让每一个普通早晨多一分仪式感。',
       '/images/products/morning-ceramic-mug.webp', 'PUBLISHED', '2026-12-18 10:20:00'
FROM category WHERE slug = 'home';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '绿洲 桌面多肉盆栽', 'green-oasis-plant',
       '不用花太多时间照顾，也能为窗台和办公桌添一抹鲜活绿色。精选株型饱满的多肉植物，搭配简洁陶瓷盆与透气基质，耐旱好打理，是乔迁、开业和日常犒赏自己的轻松心意。',
       '/images/products/green-oasis-plant.webp', 'PUBLISHED', '2026-12-18 10:19:00'
FROM category WHERE slug = 'home';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '行川 城市通勤双肩包', 'trail-commuter-backpack',
       '从早高峰到短途出差，一只包安放电脑、水杯与日常随身物。防泼水面料、独立电脑夹层和贴背透气背板兼顾利落外观与实用分区，18L 与 24L 两种容量覆盖通勤和周末轻旅行。',
       '/images/products/trail-commuter-backpack.webp', 'PUBLISHED', '2026-12-18 10:18:00'
FROM category WHERE slug = 'fashion';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '日光 偏光折叠墨镜', 'daylight-sunglasses',
       '轻盈细框与柔和茶色镜片，为晴天穿搭增加恰到好处的复古气息。偏光镜片有效减弱路面与水面的眩光，折叠镜腿方便收纳，通勤、驾车和周末出游都能轻松携带。',
       '/images/products/daylight-sunglasses.webp', 'PUBLISHED', '2026-12-18 10:17:00'
FROM category WHERE slug = 'fashion';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '步野 轻量速干棒球帽', 'field-lightweight-cap',
       '柔软帽檐修饰脸型，轻量速干面料适合长时间户外活动。后围可调节，帽身透气不闷热，无论是周末徒步、城市散步还是忘记洗头的早晨，都能自然融入当日穿搭。',
       '/images/products/field-lightweight-cap.webp', 'PUBLISHED', '2026-12-18 10:16:00'
FROM category WHERE slug = 'fashion';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '经纬 极简石英腕表', 'meridian-classic-watch',
       '去掉多余装饰，只留下清楚读时与舒适佩戴。低反光表盘、纤细刻度和柔软表带兼顾正式与休闲，38mm 与 40mm 两种尺寸适合不同手腕，让日常通勤多一件耐看的配饰。',
       '/images/products/meridian-classic-watch.webp', 'PUBLISHED', '2026-12-18 10:15:00'
FROM category WHERE slug = 'fashion';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '山茶花 舒缓修护精华', 'camellia-repair-serum',
       '针对换季干燥与熬夜后的疲惫感，以山茶籽油和多重保湿成分构筑轻盈保护膜。水感质地好推开、不黏腻，早晚洁面后取适量轻拍至吸收，帮助肌肤维持柔软稳定的状态。',
       '/images/products/camellia-repair-serum.webp', 'PUBLISHED', '2026-12-18 10:14:00'
FROM category WHERE slug = 'beauty';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '森屿 植物精油身体护理礼盒', 'forest-body-care',
       '把一天的压力交给木质草本香气。沐浴露、身体乳与护理油组成完整居家 SPA 步骤，清洁后及时补水锁润，清爽不厚重。简洁礼盒包装也适合作为送给朋友的小小心意。',
       '/images/products/forest-body-care.webp', 'PUBLISHED', '2026-12-18 10:13:00'
FROM category WHERE slug = 'beauty';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '雪松图书馆 木质调淡香精', 'cedar-fragrance',
       '前调是翻开新书时的清冽纸香，中段慢慢浮现雪松与鸢尾的干净木质气息，尾调由琥珀和麝香轻柔收束。气味克制而有记忆点，适合通勤、阅读和安静独处的日常。',
       '/images/products/cedar-fragrance.webp', 'PUBLISHED', '2026-12-18 10:12:00'
FROM category WHERE slug = 'beauty';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '北纬 精品挂耳咖啡礼盒', 'north-coffee-gift',
       '从花果香到坚果可可，一盒尝遍不同产区的风味层次。每包独立充氮保鲜，滤纸挂耳设计无需额外器具，只需热水和一只杯子，就能在办公室或旅途中冲出一杯干净明亮的手冲咖啡。',
       '/images/products/north-coffee-gift.webp', 'PUBLISHED', '2026-12-18 10:11:00'
FROM category WHERE slug = 'food';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '晨光 耶加雪菲冷萃咖啡液', 'dawn-drip-coffee',
       '柑橘、白花与柔和茶感在一杯冰咖啡里慢慢展开。低温萃取保留明亮香气与顺滑口感，独立小包装加入冰水或牛奶即可饮用，在家也能轻松做出咖啡店风格的清爽特调。',
       '/images/products/dawn-drip-coffee.webp', 'PUBLISHED', '2026-12-18 10:10:00'
FROM category WHERE slug = 'food';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '可可海岸 72% 黑巧克力臻选', 'cacao-dark-chocolate',
       '精选可可豆缓慢烘焙与研磨，入口先是浓郁可可香，随后带出坚果、红莓和淡淡焦糖甜感。72% 苦甜平衡，不添加代可可脂，适合搭配咖啡、茶或作为午后的小小能量补给。',
       '/images/products/cacao-dark-chocolate.webp', 'PUBLISHED', '2026-12-18 10:09:00'
FROM category WHERE slug = 'food';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '山岚 高山乌龙冷泡茶', 'mountain-cold-brew-tea',
       '来自高海拔茶园的清香乌龙，茶汤明亮、回甘轻盈。独立三角茶包可热泡也可冷水慢萃，放入矿泉水瓶静置片刻，就能携带一杯不苦涩、带自然花香的自制冷泡茶。',
       '/images/products/mountain-cold-brew-tea.webp', 'PUBLISHED', '2026-12-18 10:08:00'
FROM category WHERE slug = 'food';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '逐风 316 不锈钢运动水壶', 'trail-steel-bottle',
       '食品接触级 316 不锈钢内胆搭配旋拧防漏杯盖，陪伴健身房、徒步和每日通勤。杯口宽大好清洗，哑光磨砂涂层握持稳定，500ml 与 750ml 两种容量满足不同补水节奏。',
       '/images/products/trail-steel-bottle.webp', 'PUBLISHED', '2026-12-18 10:07:00'
FROM category WHERE slug = 'sports';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '向上 居家力量训练套装', 'flex-fitness-kit',
       '不必去健身房，也能系统完成全身抗阻训练。套装组合哑铃、弹力带和核心训练配件，适合深蹲、划船、肩背与塑形练习；循序增加负重，为居家训练提供清晰可执行的进阶方式。',
       '/images/products/flex-fitness-kit.webp', 'PUBLISHED', '2026-12-18 10:06:00'
FROM category WHERE slug = 'sports';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '平衡 双面防滑瑜伽垫', 'balance-yoga-mat',
       '高密度缓冲材质减轻膝肘压力，双面纹理提供稳定抓地力，流汗后也不易打滑。附赠收纳绑带，适合瑜伽、普拉提、拉伸和居家核心训练；5mm 轻便易携，8mm 支撑更柔软。',
       '/images/products/balance-yoga-mat.webp', 'PUBLISHED', '2026-12-18 10:05:00'
FROM category WHERE slug = 'sports';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '童年 复古合金车模', 'classic-toy-car',
       '圆润车身、复古配色与细腻金属质感，让小车不只是玩具，也能成为书架上的风景。车模边角经过圆滑处理，适合亲子互动和桌搭收藏；提供单辆装与双车礼盒，送礼更从容。',
       '/images/products/classic-toy-car.webp', 'PUBLISHED', '2026-12-18 10:04:00'
FROM category WHERE slug = 'kids';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '城市建造者 创意积木桶', 'city-builder-blocks',
       '一桶缤纷颗粒，装得下孩子关于城市、交通工具和太空基地的全部想象。积木边缘圆润、松紧适中，便于小手抓握和反复拼搭，在自由组合中练习空间想象、耐心与表达能力。',
       '/images/products/city-builder-blocks.webp', 'PUBLISHED', '2026-12-18 10:03:00'
FROM category WHERE slug = 'kids';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '灵感 点阵硬壳手账本', 'daydream-dot-notebook',
       '米白护眼纸张搭配浅灰点阵，不受横线限制，写字、画图、做计划和拼贴都更自由。硬壳封面耐磨易携，裸脊装订可自然摊平，适合记录灵感、会议要点和每一天的小确幸。',
       '/images/products/daydream-dot-notebook.webp', 'PUBLISHED', '2026-12-18 10:02:00'
FROM category WHERE slug = 'books';

INSERT INTO product (category_id, name, slug, description, image_url, status, published_at)
SELECT id, '慢读 城市漫游主题书单', 'slow-reading-box',
       '围绕城市、建筑与日常观察挑选的主题书单，把阅读从清单变成一次缓慢散步。每本书附简短导读卡和主题书签，适合周末关掉屏幕后慢慢翻阅，也适合与朋友交换阅读感受。',
       '/images/products/slow-reading-box.webp', 'PUBLISHED', '2026-12-18 10:01:00'
FROM category WHERE slug = 'books';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'NEBULA-STUDIO-MIST', '云雾白', 109900, TRUE, 0 FROM product WHERE slug = 'nebula-studio-headphones';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'NEBULA-STUDIO-MIDNIGHT', '曜夜黑', 114900, TRUE, 10 FROM product WHERE slug = 'nebula-studio-headphones';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'NEBULA-STUDIO-MINT', '薄荷青', 119900, TRUE, 20 FROM product WHERE slug = 'nebula-studio-headphones';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'AURORA-X100-SILVER', '银黑 / 单机', 699900, TRUE, 0 FROM product WHERE slug = 'aurora-camera-x100';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'AURORA-X100-KIT', '银黑 / 23mm 定焦套装', 799900, TRUE, 10 FROM product WHERE slug = 'aurora-camera-x100';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TIDAL-MINI-GREY', '薄雾灰', 29900, TRUE, 0 FROM product WHERE slug = 'tidal-mini-speaker';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TIDAL-MINI-GREEN', '松林绿', 31900, TRUE, 10 FROM product WHERE slug = 'tidal-mini-speaker';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'PULSE-WATCH-S-46', '曜石黑 / 46mm', 89900, TRUE, 0 FROM product WHERE slug = 'pulse-watch-s';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'PULSE-WATCH-S-42', '月光银 / 42mm', 92900, TRUE, 10 FROM product WHERE slug = 'pulse-watch-s';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'QIMU-LAMP-OAK', '原木色', 45900, TRUE, 0 FROM product WHERE slug = 'qimu-floor-lamp';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'QIMU-LAMP-WALNUT', '胡桃色', 49900, TRUE, 10 FROM product WHERE slug = 'qimu-floor-lamp';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLOUD-BED-WARM', '奶油杏 / 1.5m 床', 59900, TRUE, 0 FROM product WHERE slug = 'cloud-bedding';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLOUD-BED-MIST', '雾霾蓝 / 1.8m 床', 64900, TRUE, 10 FROM product WHERE slug = 'cloud-bedding';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLOUD-BED-GREEN', '鼠尾草绿 / 2.0m 床', 69900, TRUE, 20 FROM product WHERE slug = 'cloud-bedding';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'LENTO-CHAIR-BLACK', '墨黑', 32900, TRUE, 0 FROM product WHERE slug = 'lento-dining-chair';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'LENTO-CHAIR-NATURAL', '原木', 34900, TRUE, 10 FROM product WHERE slug = 'lento-dining-chair';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MORNING-MUG-WHITE', '暖白 / 420ml', 6900, TRUE, 0 FROM product WHERE slug = 'morning-ceramic-mug';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MORNING-MUG-BLUE', '海盐蓝 / 420ml', 7900, TRUE, 10 FROM product WHERE slug = 'morning-ceramic-mug';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MORNING-MUG-SET', '暖白与海盐蓝 / 双只礼盒', 13900, TRUE, 20 FROM product WHERE slug = 'morning-ceramic-mug';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'GREEN-OASIS-ONE', '单盆装', 5900, TRUE, 0 FROM product WHERE slug = 'green-oasis-plant';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'GREEN-OASIS-TRIO', '三盆组合', 14900, TRUE, 10 FROM product WHERE slug = 'green-oasis-plant';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TRAIL-PACK-GREY', '雾灰 / 18L', 32900, TRUE, 0 FROM product WHERE slug = 'trail-commuter-backpack';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TRAIL-PACK-NAVY', '深海蓝 / 24L', 36900, TRUE, 10 FROM product WHERE slug = 'trail-commuter-backpack';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAYLIGHT-GLASS-TEA', '茶透 / 偏光灰片', 21900, TRUE, 0 FROM product WHERE slug = 'daylight-sunglasses';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAYLIGHT-GLASS-BLACK', '经典黑 / 偏光灰片', 22900, TRUE, 10 FROM product WHERE slug = 'daylight-sunglasses';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FIELD-CAP-GREY', '岩石灰', 11900, TRUE, 0 FROM product WHERE slug = 'field-lightweight-cap';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FIELD-CAP-BLACK', '曜石黑', 11900, TRUE, 10 FROM product WHERE slug = 'field-lightweight-cap';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FIELD-CAP-NAVY', '海军蓝', 12900, TRUE, 20 FROM product WHERE slug = 'field-lightweight-cap';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MERIDIAN-WATCH-38', '雾白表盘 / 38mm', 49900, TRUE, 0 FROM product WHERE slug = 'meridian-classic-watch';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MERIDIAN-WATCH-40', '岩灰表盘 / 40mm', 52900, TRUE, 10 FROM product WHERE slug = 'meridian-classic-watch';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CAMELLIA-SERUM-30', '30ml', 26900, TRUE, 0 FROM product WHERE slug = 'camellia-repair-serum';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CAMELLIA-SERUM-50', '50ml', 39900, TRUE, 10 FROM product WHERE slug = 'camellia-repair-serum';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FOREST-CARE-DAILY', '日常装', 19900, TRUE, 0 FROM product WHERE slug = 'forest-body-care';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FOREST-CARE-GIFT', '礼盒装', 26900, TRUE, 10 FROM product WHERE slug = 'forest-body-care';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CEDAR-EDP-30', '30ml', 29900, TRUE, 0 FROM product WHERE slug = 'cedar-fragrance';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CEDAR-EDP-50', '50ml', 42900, TRUE, 10 FROM product WHERE slug = 'cedar-fragrance';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'NORTH-COFFEE-10', '10 包尝鲜装', 7900, TRUE, 0 FROM product WHERE slug = 'north-coffee-gift';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'NORTH-COFFEE-24', '24 包礼盒装', 16900, TRUE, 10 FROM product WHERE slug = 'north-coffee-gift';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAWN-COFFEE-6', '6 杯装', 5900, TRUE, 0 FROM product WHERE slug = 'dawn-drip-coffee';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAWN-COFFEE-12', '12 杯装', 9990, TRUE, 10 FROM product WHERE slug = 'dawn-drip-coffee';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CACAO-DARK-6', '6 片体验装', 6900, TRUE, 0 FROM product WHERE slug = 'cacao-dark-chocolate';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CACAO-DARK-12', '12 片礼盒装', 11900, TRUE, 10 FROM product WHERE slug = 'cacao-dark-chocolate';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MOUNTAIN-TEA-10', '10 袋装', 5900, TRUE, 0 FROM product WHERE slug = 'mountain-cold-brew-tea';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'MOUNTAIN-TEA-24', '24 袋礼盒装', 11900, TRUE, 10 FROM product WHERE slug = 'mountain-cold-brew-tea';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TRAIL-BOTTLE-500', '鼠尾草绿 / 500ml', 10900, TRUE, 0 FROM product WHERE slug = 'trail-steel-bottle';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'TRAIL-BOTTLE-750', '深海蓝 / 750ml', 12900, TRUE, 10 FROM product WHERE slug = 'trail-steel-bottle';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FLEX-KIT-BASIC', '基础套装 / 10kg', 19900, TRUE, 0 FROM product WHERE slug = 'flex-fitness-kit';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'FLEX-KIT-PRO', '进阶套装 / 20kg', 32900, TRUE, 10 FROM product WHERE slug = 'flex-fitness-kit';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'BALANCE-MAT-5', '雾紫 / 5mm', 16900, TRUE, 0 FROM product WHERE slug = 'balance-yoga-mat';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'BALANCE-MAT-8', '湖蓝 / 8mm', 19900, TRUE, 10 FROM product WHERE slug = 'balance-yoga-mat';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLASSIC-CAR-RED', '海岸红', 8900, TRUE, 0 FROM product WHERE slug = 'classic-toy-car';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLASSIC-CAR-CREAM', '奶油白', 8900, TRUE, 10 FROM product WHERE slug = 'classic-toy-car';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'CLASSIC-CAR-GIFT', '双车礼盒', 15900, TRUE, 20 FROM product WHERE slug = 'classic-toy-car';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'BUILDER-BLOCKS-300', '300 粒 / 基础款', 12900, TRUE, 0 FROM product WHERE slug = 'city-builder-blocks';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'BUILDER-BLOCKS-520', '520 粒 / 进阶款', 19900, TRUE, 10 FROM product WHERE slug = 'city-builder-blocks';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAYDREAM-NOTE-A5', 'A5 / 米白内页', 4900, TRUE, 0 FROM product WHERE slug = 'daydream-dot-notebook';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'DAYDREAM-NOTE-A5-GIFT', 'A5 / 礼盒套装', 7900, TRUE, 10 FROM product WHERE slug = 'daydream-dot-notebook';

INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'SLOW-READ-3', '3 本主题书袋', 12900, TRUE, 0 FROM product WHERE slug = 'slow-reading-box';
INSERT INTO product_sku (product_id, sku_code, spec_label, price_cents, enabled, sort_order)
SELECT id, 'SLOW-READ-6', '6 本城市漫游礼盒', 23900, TRUE, 10 FROM product WHERE slug = 'slow-reading-box';
