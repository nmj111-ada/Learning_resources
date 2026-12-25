# 安心保

基于黑马课程的保险商城和智能顾问学习项目。已实现注册、登录、刷新会话和退出，商品浏览与详情，三款商品的保费试算、保险方案保存、模拟订单与保单，以及理赔记录查询、指引和演示申请表下载。Python 提供流式对话与会话管理。条款 RAG 已在本地验证 PDF 解析、切片预览、入库和单商品顾问问答。管理后台已接入管理员登录、用户与保单查询、商品管理及条款知识库管理。

## 代码入口

| 目录 | 内容 |
| --- | --- |
| `frontend/` | React 和 Vite。[`index.html`](frontend/index.html) 提供挂载节点，[`main.tsx`](frontend/src/main.tsx) 挂载 React，[`HomePage.tsx`](frontend/src/HomePage.tsx) 渲染商城首页。 |
| `service/` | Spring Boot，按 Controller、Service、Mapper 分层，负责认证、商品、报价、方案、订单、保单和理赔记录接口。 |
| `agent-service/` | FastAPI、LangGraph、会话管理、条款入库和检索。 |
| `deploy/` | Docker Compose、PostgreSQL 初始化和 Milvus 配置。 |

## 本地启动

1. 在 `deploy/` 使用 `.env.example` 创建本地 `.env`，填写数据库和对象存储密码。用 `milvus/user.example.yaml` 创建本地 `milvus/user.yaml`。测试 Milvus 重排时在该文件填自己的 DashScope Key。运行 `docker compose up -d --wait`。只验证商品时可运行 `docker compose up -d --wait postgres`。
2. 在 IDEA 以 Java 17 或兼容版本运行 `service` 的 `ServiceApplication`，在运行配置中设置 `DB_PASSWORD`，值与 `POSTGRES_PASSWORD` 一致。商品接口是 `http://127.0.0.1:18082/api/v1/products`。
3. 需要顾问聊天或管理知识库时，在 `agent-service/` 根据 `.env.example` 配置本地 `.env` 和模型凭证。用 Python 3.14 执行 `uv sync --locked`，再运行 `uv run python -X utf8 -m app.main`。接口文档在 `http://127.0.0.1:18081/docs`。条款入库还需要自行准备有权使用的 PDF，放到 `agent-service/data/raw/kb`，启动 Ollama 并拉取 `qwen3-embedding:0.6b`，再按需执行 `uv run python -X utf8 -m scripts.ingest_rag`。
4. 在 `frontend/` 根据 `.env.example` 创建本地 `.env.local`，执行 `npm ci` 和 `npm run dev`，打开 `http://127.0.0.1:5173/`。Vite 将认证、商城业务和管理接口转到 Java，顾问聊天、会话和推荐候选商品接口转到 Python。

登录后可以从商品详情试算并创建模拟订单，在「我的保险」模拟支付、查看保单和管理方案。选择终身保障的演示保单会标明「终身」。

公开版本保留商品目录和模拟费率。账号、保单和理赔表初始为空。PostgreSQL 初始化脚本在空数据卷首次启动时执行。课程 PDF、Notebook 和运行数据留在本地。

## 管理后台

打开 `http://127.0.0.1:5173/admin`，也可以在商城登录弹窗选择「管理员登录」。普通注册账号默认没有管理权限。Java 首次启动会为已有数据库添加角色字段。本地开发时，先注册一个自用账号，再通过 PostgreSQL SQL 控制台授权：

```sql
UPDATE public.users SET role = 'admin' WHERE username = '你的本地用户名';
```

- 用户与保单支持搜索账号并查看保单摘要。商品管理支持新增、编辑、快捷上下架和逻辑删除，并记录修改人和时间。新增商品默认下架，逻辑删除保留历史订单与保单。
- 知识库支持为商品上传 20 MB 以内的 PDF，使用 MinerU 解析并由模型整理为 Markdown，预览父块和子块后手动确认发布。子块写入 Milvus 后，父块与发布指针在同一个 PostgreSQL 事务提交。失败时可以重试，已发布条款继续供顾问检索。MinerU 解析失败会显示对应阶段的错误。DashScope 精排鉴权失败时，顾问会回退到基础混合检索。
- 默认由 Java 在 `18082` 校验管理员身份，Python 在 `18081` 处理知识库任务。修改 Python 地址后请同步设置 Java 的 `ANXINBAO_AGENT_URL`。修改 Java 地址后请同步设置 Python 的 `ANXINBAO_ADMIN_CHECK_URL`。
- 已在本地验证权限、商品管理，以及真实 PDF 的解析、切片预览、入库和单商品顾问问答。失败重试和版本切换已用模拟外部服务验证。

## 后续开发

- [ ] 验收推荐方案保存和 RAG 引用展示。
- [ ] 在现有管理后台增加 Agent 提示词、工具配置和配置发布回滚。
- [ ] 做条款版本管理，先用一个商品、两份条款验证发布切换、失败时保留旧版本、回答定位到原文。
- [ ] 做模型管理，配置聊天、Embedding 和 Rerank 模型，增加连通性测试、默认模型切换和凭证管理。
- [ ] 补检索与回答评测、运行监控和部署测试。

[黑马课程](https://www.bilibili.com/video/BV1M3Ws6LEVr)
