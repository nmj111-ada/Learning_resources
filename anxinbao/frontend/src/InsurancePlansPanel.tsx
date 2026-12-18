import { Alert, Button, Card, Form, Input, Select, Space, Tag } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, listInsurancePlans, listProducts, saveInsurancePlan } from './api';
import type { InsurancePlan, PlanOrderLink, Product } from './types';

const statuses = { uninsured: '未投保', applying: '部分已投保', insured: '已投保' };

export function InsurancePlansPanel({ token, onApply, onSessionExpired }: {
  token: string; onApply: (item: PlanOrderLink) => void; onSessionExpired: () => void;
}) {
  const [form] = Form.useForm<{ name: string; productIds: number[] }>();
  const [products, setProducts] = useState<Product[]>([]);
  const [plans, setPlans] = useState<InsurancePlan[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  useEffect(() => {
    let ignore = false;
    const controller = new AbortController();
    Promise.all([listProducts('all', controller.signal), listInsurancePlans(token)])
      .then(([catalogue, saved]) => {
        if (ignore) return;
        setProducts(catalogue);
        setPlans(saved);
      }).catch((reason: unknown) => {
        if (ignore) return;
        if (reason instanceof ApiError && reason.status === 401) onSessionExpired();
        else setError(reason instanceof Error ? reason.message : '加载保险方案失败');
      });
    return () => { ignore = true; controller.abort(); };
  }, [token, onSessionExpired]);

  async function save(input: { name: string; productIds: number[] }) {
    if (busy) return;
    setBusy(true);
    setError(undefined);
    try {
      const plan = await saveInsurancePlan(token, input);
      setPlans((current) => [plan, ...current]);
      form.resetFields();
    } catch (reason) {
      if (reason instanceof ApiError && reason.status === 401) onSessionExpired();
      else setError(reason instanceof Error ? reason.message : '保存方案失败');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Space direction="vertical" style={{ width: '100%' }}>
      {error && <Alert showIcon type="error" message={error} />}
      <Card size="small" title="新建保险方案">
        <Form form={form} layout="vertical" onFinish={save} disabled={busy}>
          <Form.Item name="name" label="方案名称" rules={[{ required: true, whitespace: true, message: '请输入方案名称' }]}>
            <Input maxLength={120} />
          </Form.Item>
          <Form.Item name="productIds" label="选择商品" rules={[{ required: true, type: 'array', min: 1, message: '请至少选择一款商品' }]}>
            <Select mode="multiple" maxCount={30} optionFilterProp="label"
              options={products.map((product) => ({ label: product.name, value: product.id }))} />
          </Form.Item>
          <Button type="primary" htmlType="submit" loading={busy}>保存方案</Button>
        </Form>
      </Card>
      {plans.map((plan) => (
        <Card key={plan.id} size="small" title={plan.plan_name} extra={<Tag>{statuses[plan.status]}</Tag>}>
          {plan.summary && <p>{plan.summary}</p>}
          <Space direction="vertical">
            {plan.items.map((item) => (
              <Space key={item.id} wrap>
                <span>{products.find((product) => product.id === item.product_id)?.name ?? `商品 ${item.product_id}`}</span>
                <Tag>{statuses[item.status]}</Tag>
                {item.status === 'uninsured' && <Button onClick={() => onApply({ planId: plan.id, itemId: item.id })}>去试算</Button>}
                {item.recommendation_reason && <span>{item.recommendation_reason}</span>}
              </Space>
            ))}
          </Space>
        </Card>
      ))}
    </Space>
  );
}
