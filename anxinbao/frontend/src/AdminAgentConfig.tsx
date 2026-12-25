import { Alert, Button, Card, Form, Input, Popconfirm, Space, Switch, Table } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, authorizedBusinessRequest } from './api';

const PATH = '/admin/agent-config';
type Config = {
  chat_model: string;
  embedding_model: string;
  rerank_model: string | null;
  advisor_prompt: string;
  candidate_tool: boolean;
  clause_tool: boolean;
};
type Version = Pick<Config, 'chat_model' | 'embedding_model' | 'rerank_model'> & { id: string; created_at: string };
type Snapshot = { version: string | null; config: Config; versions: Version[] };
type Probe = { ok: boolean; message: string };

export function AdminAgentConfig({ token, onSessionExpired }: { token: string; onSessionExpired: () => void }) {
  const [form] = Form.useForm<Config>();
  const [snapshot, setSnapshot] = useState<Snapshot>();
  const [busy, setBusy] = useState('');
  const [feedback, setFeedback] = useState<Probe>();

  function report(error: unknown) {
    if (error instanceof ApiError && [401, 403].includes(error.status)) onSessionExpired();
    else setFeedback({ ok: false, message: error instanceof Error ? error.message : '操作失败' });
  }

  function show(data: Snapshot) {
    setSnapshot(data);
    form.setFieldsValue({ ...data.config, rerank_model: data.config.rerank_model ?? '' });
  }

  useEffect(() => {
    const control = new AbortController();
    void authorizedBusinessRequest<Snapshot>(PATH, token, { signal: control.signal })
      .then((data) => { if (!control.signal.aborted) show(data); })
      .catch((error) => { if (!control.signal.aborted) report(error); });
    return () => control.abort();
  }, [token]);

  async function run(action: string, values?: Config) {
    setBusy(action);
    setFeedback(undefined);
    const config = values && { ...values, rerank_model: values.rerank_model?.trim() || null };
    try {
      const result = await authorizedBusinessRequest<Probe>(`${PATH}/${action}`, token, {
        method: 'POST', body: config ? JSON.stringify(config) : undefined,
      });
      if (action.startsWith('test/')) setFeedback(result);
      else {
        show(await authorizedBusinessRequest<Snapshot>(PATH, token));
        setFeedback({ ok: true, message: action === 'publish' ? '配置已发布' : '配置已回滚' });
      }
    } catch (error) { report(error); }
    finally { setBusy(''); }
  }

  function probe(kind: string) {
    void form.validateFields().then((values) => run(`test/${kind}`, values)).catch(() => {});
  }

  return <Space direction="vertical" size="middle" style={{ width: '100%' }}>
    <Card title="模型与顾问配置" loading={!snapshot && !feedback}>
      {feedback && <Alert type={feedback.ok ? 'success' : 'error'} message={feedback.message} showIcon style={{ marginBottom: 16 }} />}
      {snapshot && <Form form={form} layout="vertical" disabled={Boolean(busy)} onFinish={(values) => void run('publish', values)}>
        <Form.Item name="chat_model" label="顾问聊天模型（DeepSeek）" rules={[{ required: true, whitespace: true }]}>
          <Input maxLength={120} />
        </Form.Item>
        <Form.Item name="embedding_model" label="向量模型（Ollama）" rules={[{ required: true, whitespace: true }]}
          extra="仅用于之后入库的条款。已发布条款继续使用入库时的模型。">
          <Input maxLength={120} />
        </Form.Item>
        <Form.Item name="rerank_model" label="精排模型（DashScope）" extra="留空时使用基础混合检索。模型凭证由服务端配置。">
          <Input maxLength={120} />
        </Form.Item>
        <Space wrap style={{ marginBottom: 20 }}>
          <Button loading={busy === 'test/chat'} onClick={() => probe('chat')}>测试聊天</Button>
          <Button loading={busy === 'test/embedding'} onClick={() => probe('embedding')}>测试向量</Button>
          <Button loading={busy === 'test/rerank'} onClick={() => probe('rerank')}>测试精排</Button>
        </Space>
        <Form.Item name="advisor_prompt" label="顾问补充提示词" extra="和内置条款核对规则一起生效。">
          <Input.TextArea rows={5} maxLength={6000} showCount />
        </Form.Item>
        <Space size="large" wrap>
          <Form.Item name="candidate_tool" label="商品查询工具" valuePropName="checked"><Switch /></Form.Item>
          <Form.Item name="clause_tool" label="条款检索工具" valuePropName="checked"><Switch /></Form.Item>
        </Space>
        <div><Button type="primary" htmlType="submit" loading={busy === 'publish'}>发布配置</Button></div>
      </Form>}
    </Card>
    {snapshot && <Card title="发布历史" extra={snapshot.version && <Popconfirm title="恢复内置配置？" onConfirm={() => run('rollback/default')}>
      <Button disabled={Boolean(busy)}>恢复内置配置</Button>
    </Popconfirm>}>
      <Table rowKey="id" dataSource={snapshot.versions} columns={[
        { title: '发布时间', render: (_, row) => new Date(row.created_at).toLocaleString() },
        { title: '聊天模型', dataIndex: 'chat_model' },
        { title: '向量模型', dataIndex: 'embedding_model' },
        { title: '精排模型', render: (_, row) => row.rerank_model ?? '关闭' },
        { title: '操作', render: (_, row) => row.id === snapshot.version ? '当前使用' : <Popconfirm title="恢复到此配置？" onConfirm={() => run(`rollback/${row.id}`)}>
          <Button disabled={Boolean(busy)}>回滚</Button>
        </Popconfirm> },
      ]} />
    </Card>}
  </Space>;
}
