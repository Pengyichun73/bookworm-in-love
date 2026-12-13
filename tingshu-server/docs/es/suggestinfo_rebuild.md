# suggestinfo 重建步骤

数据库迁移完成后执行。该过程不会修改 MySQL 业务数据。

## 1. 创建新索引

```bash
curl -X PUT "$ES_URL/suggestinfo_v2" \
  -H 'Content-Type: application/json' \
  --data-binary @suggestinfo_mapping_v2.json
```

## 2. 生成新索引数据

调用搜索服务的专辑索引恢复接口，使每个公开专辑、声音和创作者重新写入 `suggestinfo_v2`。
恢复完成后检查 `titleNormalized` 是否存在。

## 3. 切换别名

```bash
curl -X POST "$ES_URL/_aliases" \
  -H 'Content-Type: application/json' \
  -d '{
    "actions": [
      {"remove": {"index": "suggestinfo", "alias": "suggestinfo_read"}},
      {"add": {"index": "suggestinfo_v2", "alias": "suggestinfo_read"}}
    ]
  }'
```

当前代码仍使用 `suggestinfo`，正式切换前需要将应用配置和查询索引统一为别名，避免双写期间读到旧索引。

## 4. 验证一字和两字查询

```bash
curl -s "$ES_URL/suggestinfo_v2/_search" -H 'Content-Type: application/json' -d '{
  "size": 10,
  "query": {"prefix": {"titleNormalized": {"value": "月"}}}
}'
```
