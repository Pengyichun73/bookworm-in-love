# AI客服增强版隔离目录

本目录是基于原项目的隔离增强副本，不覆盖原有 `tingshu-server` 和 `frontend`。

## 生成模型

- OpenAI-compatible endpoint: `http://127.0.0.1:3425/v1`
- Model: `group/project-ai`
- API key: `magpie`

Java 服务运行在宿主机时可直接使用 127.0.0.1。若改为 Docker，再改为 `host.docker.internal` 或网关容器名。

## 向量与重排序

Embedding、Reranker 继续使用 SiliconFlow，配置通过 `SILICONFLOW_*` 环境变量注入。

## 部署前检查

```bash
curl -m 5 http://127.0.0.1:3425/v1/models -H 'Authorization: Bearer magpie'
```

数据库迁移脚本位于 `tingshu-server/docs/sql/`，需在阿里云 MySQL 备份后执行。
