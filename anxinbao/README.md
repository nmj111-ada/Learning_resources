# 安心保

基于黑马课程的保险商城和智能顾问学习项目。商品展示、Java 商品查询、Python 流式聊天与会话接口已有实现。条款 RAG 已有入库和检索代码，完整问答与引用仍待验收。

## 代码入口

| 目录 | 内容 |
| --- | --- |
| `frontend/` | React 和 Vite。[`index.html`](frontend/index.html) 提供挂载节点，[`main.tsx`](frontend/src/main.tsx) 挂载 React，[`HomePage.tsx`](frontend/src/HomePage.tsx) 渲染商城首页。 |
| `service/` | Spring Boot，按 Controller、Service、Mapper 分层，提供商品列表和分类筛选。 |
| `agent-service/` | FastAPI、LangGraph、会话管理、条款入库和检索。 |
| `deploy/` | Docker Compose、PostgreSQL 初始化和 Milvus 配置。 |

## 本地启动

1. 在 `deploy/` 使用 `.env.example` 创建本地 `.env`，填写数据库和对象存储密码。用 `milvus/user.example.yaml` 创建本地 `milvus/user.yaml`。测试 Milvus 重排时在该文件填自己的 DashScope Key。运行 `docker compose up -d --wait`。只验证商品时可运行 `docker compose up -d --wait postgres`。
2. 在 IDEA 以 Java 17 或更高版本运行 `service` 的 `ServiceApplication`，在运行配置中设置 `DB_PASSWORD`，值与 `POSTGRES_PASSWORD` 一致。商品接口是 `http://127.0.0.1:18082/api/v1/products`。
3. 需要顾问聊天时，在 `agent-service/` 根据 `.env.example` 配置本地 `.env` 和模型凭证。用 Python 3.14 执行 `uv sync --locked`，再运行 `uv run python -X utf8 -m app.main`。接口文档在 `http://127.0.0.1:18081/docs`。条款入库还需要自行准备有权使用的 PDF，放到 `agent-service/data/raw/kb`，启动 Ollama 并拉取 `qwen3-embedding:0.6b`，再按需执行 `uv run python -X utf8 -m scripts.ingest_rag`。
4. 在 `frontend/` 根据 `.env.example` 创建本地 `.env.local`，执行 `npm ci` 和 `npm run dev`，打开 `http://127.0.0.1:5173/`。Vite 将商品列表转到 Java，其他 API 转到 Python。

公开版本保留商品目录演示数据。账号、保单和理赔表初始为空。课程 PDF、Notebook 和运行数据留在本地。

## 后续开发

- [ ] 验收商城经 Vite 读取 Java 商品列表，以及 Python 顾问聊天和 RAG 引用。
- [ ] 补齐登录与权限、商品维护、报价与方案、投保与保单、理赔和人工客服。
- [ ] 搭建 Agent 管理后台，支持管理员权限、Agent 提示词与工具配置、发布和回滚。
- [ ] 做知识库管理，支持文件上传、解析与切片预览、调整参数、向量入库、任务状态与重试。
- [ ] 做条款版本管理，先用一个商品、两份条款验证发布切换、失败时保留旧版本、回答定位到原文。
- [ ] 做模型管理，配置聊天、Embedding 和 Rerank 模型，增加连通性测试、默认模型切换和凭证管理。
- [ ] 补检索与回答评测、运行监控和部署测试。

[黑马课程](https://www.bilibili.com/video/BV1M3Ws6LEVr)
