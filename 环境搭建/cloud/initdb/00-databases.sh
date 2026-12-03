#!/bin/bash
set -euo pipefail
for database in tingshu_user tingshu_album tingshu_order tingshu_account tingshu_payment tingshu_live tingshu_dispatch tingshu_system tingshu_ai nacos_config seata; do
  MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --protocol=socket -uroot <<SQL
CREATE DATABASE IF NOT EXISTS \`$database\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON \`$database\`.* TO 'bookworm'@'%';
SQL
done
