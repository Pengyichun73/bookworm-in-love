USE tingshu_order;
CREATE TABLE IF NOT EXISTS balance_checkout (
  trade_no varchar(64) NOT NULL PRIMARY KEY,
  user_id bigint NOT NULL,
  quote_json mediumtext NOT NULL,
  expires_at datetime NOT NULL,
  order_no varchar(64) NULL,
  fulfilled tinyint NOT NULL DEFAULT 0,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_balance_checkout_order (order_no),
  KEY idx_checkout_fulfill (fulfilled, order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

USE tingshu_album;
CREATE TABLE IF NOT EXISTS album_purchase_event (
  order_no varchar(64) NOT NULL PRIMARY KEY,
  album_id bigint NOT NULL,
  quantity int NOT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

USE tingshu_order;
CREATE TABLE IF NOT EXISTS balance_checkout_user (
  user_id bigint NOT NULL PRIMARY KEY
) ENGINE=InnoDB;

USE tingshu_account;
CREATE TABLE IF NOT EXISTS balance_payment (
  order_no varchar(64) NOT NULL PRIMARY KEY,
  user_id bigint NOT NULL,
  amount decimal(10,2) NOT NULL,
  unlimited tinyint NOT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_balance_payment_user (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
