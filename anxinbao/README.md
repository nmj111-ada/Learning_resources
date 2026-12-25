# 安心保

基于黑马课程的保险商城和智能顾问学习项目。已实现注册、登录、刷新会话和退出，商品浏览与详情，三款商品的保费试算、保险方案保存、模拟订单与保单，以及理赔记录查询、指引和演示申请表下载。Python 提供流式对话与会话管理。条款 RAG 已在本地验证 PDF 解析、切片预览、入库和单商品顾问问答。管理后台支持用户与保单查询、商品管理、条款知识库、模型和顾问配置。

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
- 知识库支持为同一商品多选上传 PDF，每份最多 20 MB，使用 MinerU 解析并由模型整理为 Markdown，预览父块和子块后手动确认发布。子块写入 Milvus 后，父块与发布指针在同一个 PostgreSQL 事务提交。失败时可以重试，已发布条款继续供顾问检索。MinerU 解析失败会显示对应阶段的错误。新版本发布后，旧版本的父块和向量保留为历史版本，管理后台支持删除文件和对应条款。
- 默认由 Java 在 `18082` 校验管理员身份，Python 在 `18081` 处理知识库任务。修改 Python 地址后请同步设置 Java 的 `ANXINBAO_AGENT_URL`。修改 Java 地址后请同步设置 Python 的 `ANXINBAO_ADMIN_CHECK_URL`。
- 已在本地验证权限、商品管理，以及真实 PDF 的解析、切片预览、入库和单商品顾问问答。失败重试和版本切换已用模拟外部服务验证。

## 模型与顾问配置

管理后台支持测试聊天、向量和精排模型的连通性，设置顾问补充提示词及工具开关，并发布配置或回滚到历史配置。配置保存在本地 PostgreSQL。模型凭证由对应服务的本地配置提供。

精排是可选项。清空「精排模型（DashScope）」并发布配置后，系统直接使用 BM25 和 Ollama 向量混合检索。启用精排时，鉴权失败会回退到混合检索。切换向量模型后，新入库的条款使用新模型，已有发布版本继续使用入库时的模型。

## 本地验收

- 已验证同一商品发布新版后检索切换、历史版本保留，以及关闭精排后的问答。
- 已验证顾问生成可保存的推荐方案卡片、方案保存与回读、演示理赔表下载接口。
- 启动服务后，在 `agent-service/` 执行 `uv run python -X utf8 -m scripts.smoke_test`，可检查前端、商品接口、理赔表下载响应和 Python 健康接口。可传入 `--product-id`、`--query` 和 `--expect` 校验指定商品的条款检索结果。

[黑马课程](https://www.bilibili.com/video/BV1M3Ws6LEVr)
