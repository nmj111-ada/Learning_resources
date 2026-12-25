import { Alert, Button, Card, Form, Input, InputNumber, Layout, Menu, Modal, Popconfirm, Select, Space, Table, Typography } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, authorizedBusinessRequest } from './api';
import { AuthForm } from './AuthModal';
import { AdminKnowledge } from './AdminKnowledge';
import { AdminAgentConfig } from './AdminAgentConfig';
import type { AuthSession } from './types';

type Account = AuthSession['user'] & { status: string };
type Policy = { id: string; number: string; product: string; status: string; effectiveAt: string; expiresAt: string | null };
type Product = { id: number; name: string; description: string | null; highlights: string[]; status: string;
  updatedAt: string; updatedBy: string | null };
type Edit = { name: string; description: string; highlights: string; status: string;
  category?: string; insurer?: string; clauseName?: string; minPremium?: string };
const PRODUCT_CATEGORIES = [
  { value: 'medical', label: '医疗险' }, { value: 'critical_illness', label: '重疾险' },
  { value: 'accident', label: '意外险' }, { value: 'life', label: '寿险' },
];
type Section = 'knowledge' | 'users' | 'products' | 'agent';

interface Props {
  session: AuthSession | null;
  onAuthenticated: (session: AuthSession, admin: boolean) => void;
  onBack: () => void;
  onLogout: () => void;
  onSessionExpired: () => void;
}

export function AdminPage({ session, onAuthenticated, onBack, onLogout, onSessionExpired }: Props) {
  if (session?.user.role !== 'admin') {
    return <Card style={{ maxWidth: 420, margin: '48px auto' }} title="安心保管理后台" extra={<Button type="link" onClick={onBack}>返回商城</Button>}>
      {session && <Alert type="info" showIcon message="请使用管理员账号登录" />}
      <AuthForm adminOnly onSuccess={onAuthenticated} onSubmitting={() => {}} />
    </Card>;
  }
  return <Workspace session={session} onBack={onBack} onLogout={onLogout} onSessionExpired={onSessionExpired} />;
}

function Workspace({ session, onBack, onLogout, onSessionExpired }: Pick<Props, 'onBack' | 'onLogout' | 'onSessionExpired'> & { session: AuthSession }) {
  const [section, setSection] = useState<Section>('knowledge');
  const [error, setError] = useState('');
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [products, setProducts] = useState<Product[]>([]);
  const [policies, setPolicies] = useState<Policy[]>([]);
  const [query, setQuery] = useState({ search: '', after: 0 });
  const [policyQuery, setPolicyQuery] = useState<{ account: Account; offset: number }>();
  const [editing, setEditing] = useState<Product | 'new'>();
  const [changing, setChanging] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(false);
  const token = session.access_token;

  function report(failure: unknown) {
    if (failure instanceof ApiError && (failure.status === 401 || failure.status === 403)) onSessionExpired();
    else setError(failure instanceof Error ? failure.message : '操作失败');
  }

  useEffect(() => {
    if (section !== 'users' && section !== 'products') return;
    const control = new AbortController();
    const options = { signal: control.signal };
    setLoading(true);
    setError('');
    const load = section === 'users'
      ? authorizedBusinessRequest<Account[]>(`/admin/users?${new URLSearchParams({ search: query.search, after: String(query.after) })}`, token, options).then(setAccounts)
      : authorizedBusinessRequest<Product[]>('/admin/products', token, options).then(setProducts);
    void load.catch((failure) => { if (!control.signal.aborted) report(failure); })
      .finally(() => { if (!control.signal.aborted) setLoading(false); });
    return () => control.abort();
  }, [section, token, query]);

  useEffect(() => {
    if (!policyQuery) return;
    const control = new AbortController();
    setPolicies([]);
    void authorizedBusinessRequest<Policy[]>(`/admin/users/${policyQuery.account.id}/policies?offset=${policyQuery.offset}`, token,
      { signal: control.signal }).then(setPolicies).catch((failure) => { if (!control.signal.aborted) report(failure); });
    return () => control.abort();
  }, [policyQuery, token]);

  async function save(values: Edit) {
    if (!editing || saving) return;
    setSaving(true);
    setError('');
    try {
      const body = JSON.stringify({ ...values, highlights: (values.highlights ?? '').split(/\r?\n/).map((line) => line.trim()).filter(Boolean) });
      if (editing === 'new') {
        await authorizedBusinessRequest<{ id: number }>('/admin/products', token, { method: 'POST', body });
      } else {
        await authorizedBusinessRequest<void>(`/admin/products/${editing.id}`, token, { method: 'PUT', body });
      }
      setEditing(undefined);
      setProducts(await authorizedBusinessRequest<Product[]>('/admin/products', token));
    } catch (failure) { report(failure); }
    finally { setSaving(false); }
  }

  async function changeProduct(product: Product, action: 'status' | 'delete') {
    if (changing) return;
    const path = `/admin/products/${product.id}`;
    setChanging(true);
    setError('');
    try {
      if (action === 'delete') {
        await authorizedBusinessRequest<void>(path, token, { method: 'DELETE' });
        setProducts((rows) => rows.filter((row) => row.id !== product.id));
      } else {
        const status = product.status === 'active' ? 'inactive' : 'active';
        await authorizedBusinessRequest<void>(`${path}/status`, token, { method: 'PATCH', body: JSON.stringify({ status }) });
      }
      setProducts(await authorizedBusinessRequest<Product[]>('/admin/products', token));
    } catch (failure) { report(failure); }
    finally { setChanging(false); }
  }

  return <Layout style={{ minHeight: '100vh' }}>
    <Layout.Sider width={190} theme="light">
      <Typography.Title level={4} style={{ padding: '20px 16px 0' }}>安心保管理后台</Typography.Title>
      <Menu mode="inline" selectedKeys={[section]} onClick={({ key }) => setSection(key as Section)} items={[
        { key: 'knowledge', label: '知识库' }, { key: 'users', label: '用户与保单' }, { key: 'products', label: '商品管理' },
        { key: 'agent', label: '模型与顾问配置' },
      ]} />
    </Layout.Sider>
    <Layout>
      <Layout.Header style={{ background: 'white', textAlign: 'right', paddingInline: 24 }}>
        <Space>{session.user.displayName || session.user.username}<Button onClick={onBack}>返回商城</Button><Button onClick={onLogout}>退出</Button></Space>
      </Layout.Header>
      <Layout.Content style={{ padding: 24 }}>
        {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
        {section === 'knowledge' && <AdminKnowledge token={token} onSessionExpired={onSessionExpired} />}
        {section === 'agent' && <AdminAgentConfig token={token} onSessionExpired={onSessionExpired} />}
        {section === 'users' && <Card title="用户与保单" extra={<Input.Search placeholder="用户名、邮箱或昵称" maxLength={160} onSearch={(search) => setQuery({ search, after: 0 })} />}>
          <Table rowKey="id" pagination={false} loading={loading} dataSource={accounts} columns={[
            { title: '用户名', dataIndex: 'username' }, { title: '昵称', dataIndex: 'displayName' },
            { title: '邮箱', dataIndex: 'email' }, { title: '状态', dataIndex: 'status' },
            { title: '操作', render: (_, account) => <Button type="link" onClick={() => setPolicyQuery({ account, offset: 0 })}>查看保单</Button> },
          ]} />
          <Space style={{ marginTop: 12 }}>
            <Button disabled={loading || query.after === 0} onClick={() => setQuery({ ...query, after: 0 })}>回到首页</Button>
            <Button disabled={loading || accounts.length < 50} onClick={() => setQuery({ ...query, after: accounts[accounts.length - 1].id })}>下一页</Button>
          </Space>
        </Card>}
        {section === 'products' && <Card title="商品管理" extra={<Button type="primary" disabled={changing} onClick={() => { setError(''); setEditing('new'); }}>新增商品</Button>}>
          <Table rowKey="id" loading={loading} dataSource={products} columns={[
            { title: '商品名称', dataIndex: 'name' }, { title: '状态', dataIndex: 'status', render: (value) => value === 'active' ? '上架' : '下架' },
            { title: '最后修改人', dataIndex: 'updatedBy', render: (value) => value ?? '—' },
            { title: '更新时间', dataIndex: 'updatedAt', render: (value) => new Date(value).toLocaleString() },
            { title: '操作', render: (_, product) => <Space wrap>
              <Button type="link" disabled={changing} onClick={() => { setError(''); setEditing(product); }}>编辑</Button>
              <Button type="link" disabled={changing} onClick={() => void changeProduct(product, 'status')}>
                {product.status === 'active' ? '下架' : '上架'}
              </Button>
              <Popconfirm title={`删除「${product.name}」？`} description="商品将从商城和管理列表移除，已有订单与保单会保留。"
                okText="删除" cancelText="取消" okButtonProps={{ danger: true }} onConfirm={() => changeProduct(product, 'delete')}>
                <Button type="link" danger disabled={changing}>删除</Button>
              </Popconfirm>
            </Space> },
          ]} />
        </Card>}
      </Layout.Content>
    </Layout>
    <Modal open={Boolean(policyQuery)} title={`${policyQuery?.account.username ?? ''} 的保单`} width={840} footer={null} onCancel={() => setPolicyQuery(undefined)}>
      <Table rowKey="id" pagination={false} dataSource={policies} columns={[
        { title: '保单号', dataIndex: 'number' }, { title: '商品', dataIndex: 'product' }, { title: '状态', dataIndex: 'status' },
        { title: '生效时间', dataIndex: 'effectiveAt', render: (value) => new Date(value).toLocaleString() },
        { title: '到期时间', dataIndex: 'expiresAt', render: (value) => value ? new Date(value).toLocaleString() : '—' },
      ]} />
      {policyQuery && <Space style={{ marginTop: 12 }}>
        <Button disabled={policyQuery.offset === 0} onClick={() => setPolicyQuery({ ...policyQuery, offset: policyQuery.offset - 50 })}>上一页</Button>
        <Button disabled={policies.length < 50} onClick={() => setPolicyQuery({ ...policyQuery, offset: policyQuery.offset + 50 })}>下一页</Button>
      </Space>}
    </Modal>
    <Modal open={Boolean(editing)} title={editing === 'new' ? '新增商品' : '编辑商品'} onCancel={() => { if (!saving) setEditing(undefined); }} closable={!saving} maskClosable={!saving} footer={null} destroyOnHidden>
      {error && <Alert type="error" showIcon message={error} />}
      {editing && <Form<Edit> key={editing === 'new' ? 'new' : editing.id} layout="vertical" disabled={saving} onFinish={save}
        initialValues={editing === 'new' ? {} : { ...editing, highlights: editing.highlights.join('\n') }}>
        <Form.Item name="name" label="名称" rules={[{ required: true, max: 200, whitespace: true }]}><Input maxLength={200} /></Form.Item>
        {editing === 'new' && <>
          <Form.Item name="category" label="分类" rules={[{ required: true }]}><Select options={PRODUCT_CATEGORIES} /></Form.Item>
          <Form.Item name="insurer" label="保险公司" rules={[{ required: true, whitespace: true }]}><Input maxLength={120} /></Form.Item>
          <Form.Item name="clauseName" label="条款 PDF 文件名" rules={[{ required: true, pattern: /\.pdf$/i, message: '请输入以 .pdf 结尾的文件名' }]}>
            <Input maxLength={300} placeholder="例如：产品条款.pdf" />
          </Form.Item>
          <Form.Item name="minPremium" label="年参考保费（元）" rules={[{ required: true }]}>
            <InputNumber stringMode min="0" max="999999999999.99" precision={2} style={{ width: '100%' }} />
          </Form.Item>
        </>}
        <Form.Item name="description" label="描述"><Input.TextArea rows={4} maxLength={10000} /></Form.Item>
        <Form.Item name="highlights" label="亮点（每行一条）"><Input.TextArea rows={4} /></Form.Item>
        {editing !== 'new' && <Form.Item name="status" label="状态" rules={[{ required: true }]}><Select options={[{ value: 'active', label: '上架' }, { value: 'inactive', label: '下架' }]} /></Form.Item>}
        {editing === 'new' && <Typography.Paragraph type="secondary">新增商品默认下架，可在列表中上架。</Typography.Paragraph>}
        <Button type="primary" htmlType="submit" loading={saving}>保存</Button>
      </Form>}
    </Modal>
  </Layout>;
}
