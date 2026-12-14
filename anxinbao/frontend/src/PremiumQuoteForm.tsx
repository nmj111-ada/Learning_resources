import { Alert, Button, Form, InputNumber, Select, Skeleton } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, createCustomerOrder, createMockQuote, getPricingTemplate } from './api';
import type { PlanOrderLink, PremiumQuote, PricingTemplate } from './types';

const yuan = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' });

export function PremiumQuoteForm({ productId, accessToken, onOrderCreated, plan }: { productId: number; accessToken?: string; onOrderCreated: () => void; plan?: PlanOrderLink }) {
  const [template, setTemplate] = useState<PricingTemplate>();
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [unavailable, setUnavailable] = useState(false);
  const [error, setError] = useState<string>();
  const [ordering, setOrdering] = useState(false);
  const [quote, setQuote] = useState<PremiumQuote>();

  useEffect(() => {
    const controller = new AbortController();
    getPricingTemplate(productId, controller.signal)
      .then(setTemplate)
      .catch((reason: unknown) => {
        if (controller.signal.aborted) return;
        if (reason instanceof ApiError && reason.status === 404) setUnavailable(true);
        else setError('试算模板加载失败，请重新打开商品详情。');
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [productId]);

  async function submit(answers: Record<string, string | number>) {
    if (!template || submitting) return;
    setSubmitting(true);
    setError(undefined);
    setQuote(undefined);
    try {
      setQuote(await createMockQuote(productId, template.schema_version, answers, accessToken));
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '试算失败');
    } finally {
      setSubmitting(false);
    }
  }

  async function placeOrder() {
    if (!quote || !accessToken || ordering) return;
    setOrdering(true);
    setError(undefined);
    try {
      await createCustomerOrder(accessToken, quote.quote_id, plan);
      onOrderCreated();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '创建订单失败');
    } finally {
      setOrdering(false);
    }
  }

  if (loading) return <Skeleton active paragraph={{ rows: 1 }} title={false} />;
  if (unavailable) return <Alert type="info" message="该商品暂未开放保费试算" />;

  return (
    <section>
      <h4>保费试算</h4>
      {error && <Alert showIcon type="error" message={error} />}
      {template && (
        <Form layout="vertical" onFinish={submit} disabled={submitting} onValuesChange={() => setQuote(undefined)}>
          {template.schema.fields.map((field) => {
            const options = field.options_ref === 'plan_options' ? template.schema.plan_options : field.options;
            return (
              <Form.Item key={field.key} label={field.label} name={field.key}
                rules={[{ required: field.required, message: `请填写${field.label}` }]}>
                {field.type === 'integer' ? (
                  <InputNumber min={field.min} max={field.max} precision={0} />
                ) : (
                  <Select options={options?.map((item) => typeof item === 'number'
                    ? { value: item, label: yuan.format(item) }
                    : item)} />
                )}
              </Form.Item>
            );
          })}
          <Button htmlType="submit" loading={submitting}>试算保费</Button>
        </Form>
      )}
      {quote && <Alert showIcon type="success" message={`模拟保费 ${yuan.format(quote.total_premium)}`}
        description={accessToken ? "本结果用于演示。" : "登录后重新试算，即可创建模拟订单。"}
        action={accessToken && <Button loading={ordering} onClick={() => void placeOrder()}>创建模拟订单</Button>} />}
    </section>
  );
}
