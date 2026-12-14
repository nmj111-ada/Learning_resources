import { Alert, Button, Card, Descriptions, Empty, Modal, Popconfirm, Space, Spin, Tabs, Tag } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, cancelCustomerOrder, listCustomerClaims, listCustomerOrders,
  listCustomerPolicies, payCustomerOrder } from './api';
import { ClaimGuide } from './ClaimGuide';
import { InsurancePlansPanel } from './InsurancePlansPanel';
import type { AuthSession, CustomerClaim, CustomerOrder, CustomerPolicy, PlanOrderLink } from './types';

const statusLabels: Record<string, string> = {
  pending_payment: '待支付', pending_policy: '待出单', paid: '已支付', completed: '已完成', cancelled: '已取消',
  pending: '待生效', active: '保障中', expired: '已到期', terminated: '已终止',
  submitted: '已提交', reviewing: '审核中', approved: '已通过', rejected: '已拒绝',
};
const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' });
const date = (value: string | null) => value ? new Date(value).toLocaleDateString('zh-CN') : '—';

type Detail = { title: string; status: string; fields: { key: string; label: string; children: string }[] };

export function CustomerBusinessPage({ session, onBack, onApply, onSessionExpired }: {
  session: AuthSession; onBack: () => void; onApply: (item: PlanOrderLink) => void; onSessionExpired: () => void;
}) {
  const token = session.access_token;
  const [orders, setOrders] = useState<CustomerOrder[]>([]);
  const [policies, setPolicies] = useState<CustomerPolicy[]>([]);
  const [claims, setClaims] = useState<CustomerClaim[]>([]);
  const [tab, setTab] = useState(() => new URLSearchParams(window.location.search).get('tab') === 'plans' ? 'plans' : 'orders');
  const [detail, setDetail] = useState<Detail>();
  const [error, setError] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [pending, setPending] = useState<string>();
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    let ignore = false;
    setLoading(true);
    Promise.all([listCustomerOrders(token), listCustomerPolicies(token), listCustomerClaims(token)])
      .then(([nextOrders, nextPolicies, nextClaims]) => {
        if (ignore) return;
        setOrders(nextOrders);
        setPolicies(nextPolicies);
        setClaims(nextClaims);
      })
      .catch((reason: unknown) => {
        if (ignore) return;
        if (reason instanceof ApiError && reason.status === 401) onSessionExpired();
        else setError(reason instanceof Error ? reason.message : '加载失败');
      })
      .finally(() => { if (!ignore) setLoading(false); });
    return () => { ignore = true; };
  }, [token, onSessionExpired, revision]);

  async function updateOrder(id: string, pay: boolean) {
    setPending(id);
    setError(undefined);
    try {
      if (pay) {
        const policy = await payCustomerOrder(token, id);
        setTab('policies');
        showPolicy(policy);
      } else {
        await cancelCustomerOrder(token, id);
      }
      setRevision((value) => value + 1);
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) onSessionExpired();
      else setError(reason instanceof Error ? reason.message : '订单操作失败');
    } finally {
      setPending(undefined);
    }
  }

  function showPolicy(policy: CustomerPolicy) {
    setDetail({ title: '保单详情', status: statusLabels[policy.status] ?? policy.status, fields: [
      field('产品', policy.productName), field('保单号', policy.policyNumber),
      field('生效日期', date(policy.effectiveAt)),
      policy.lifetimeCoverage ? field('保障期限', '终身') : field('到期日期', date(policy.expiresAt)),
    ] });
  }

  return (
    <main className="application-shell">
      <Space direction="vertical" style={{ width: '100%' }}>
        <Button onClick={onBack}>返回首页</Button>
        <h1>我的保险</h1>
        {error && <Alert type="error" showIcon message={error} action={<Button onClick={() => {
          setError(undefined);
          setRevision((value) => value + 1);
        }}>刷新</Button>} />}
        <Spin spinning={loading}>
          <Tabs activeKey={tab} onChange={setTab} items={[
            { key: 'plans', label: '保险方案', children: (
              <InsurancePlansPanel token={token} onApply={onApply} onSessionExpired={onSessionExpired} />
            ) },
            { key: 'orders', label: '订单', children: orders.length ? orders.map((order) => (
              <Card key={order.id} size="small" title={order.productName ?? order.orderNumber}>
                <Space wrap>
                  <Tag>{statusLabels[order.status] ?? order.status}</Tag>
                  <strong>{currency.format(order.totalPremium)}</strong>
                  <Button onClick={() => setDetail({ title: '订单详情', status: statusLabels[order.status] ?? order.status,
                    fields: [field('订单号', order.orderNumber), field('产品', order.productName),
                      field('保费', currency.format(order.totalPremium)), field('下单日期', date(order.createdAt))] })}>详情</Button>
                  {order.status === 'pending_payment' && <>
                    <Popconfirm title="确认模拟支付并生成演示保单？" onConfirm={() => updateOrder(order.id, true)}>
                      <Button type="primary" disabled={!!pending}>模拟支付</Button>
                    </Popconfirm>
                    <Popconfirm title="确认取消订单？" onConfirm={() => updateOrder(order.id, false)}>
                      <Button disabled={!!pending}>取消订单</Button>
                    </Popconfirm>
                  </>}
                </Space>
              </Card>
            )) : <Empty description="暂无订单" /> },
            { key: 'policies', label: '保单', children: policies.length ? policies.map((policy) => (
              <Card key={policy.id} size="small" title={policy.productName}>
                <Space wrap><Tag>{statusLabels[policy.status] ?? policy.status}</Tag>{policy.policyNumber}
                  <Button onClick={() => showPolicy(policy)}>详情</Button></Space>
              </Card>
            )) : <Empty description="暂无保单" /> },
            { key: 'claims', label: '理赔记录', children: claims.length ? claims.map((claim) => (
              <Card key={claim.id} size="small" title={claim.productName ?? '理赔记录'}>
                <Space wrap><Tag>{claim.status === 'paid' ? '已赔付' : statusLabels[claim.status] ?? claim.status}</Tag>
                  <Button onClick={() => setDetail({ title: '理赔详情',
                    status: claim.status === 'paid' ? '已赔付' : statusLabels[claim.status] ?? claim.status,
                    fields: [field('案件号', claim.claimNumber), field('产品', claim.productName),
                      field('金额', claim.amount == null ? null : currency.format(claim.amount)),
                      field('说明', claim.description), field('提交日期', date(claim.submittedAt)),
                      field('更新日期', date(claim.updatedAt))] })}>详情</Button></Space>
              </Card>
            )) : <Empty description="暂无理赔记录" /> },
            { key: 'claim-guide', label: '理赔指引', children: <ClaimGuide /> },
          ]} />
        </Spin>
      </Space>
      <Modal title={detail?.title} open={!!detail} onCancel={() => setDetail(undefined)} footer={null}>
        {detail && <Descriptions column={1} items={[field('状态', detail.status), ...detail.fields]} />}
      </Modal>
    </main>
  );
}

function field(label: string, value: string | null) {
  return { key: label, label, children: value ?? '—' };
}
