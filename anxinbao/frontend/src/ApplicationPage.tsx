import { Alert, Button, Card, Spin } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, getInsurancePlan, getProduct } from './api';
import { PremiumQuoteForm } from './PremiumQuoteForm';
import type { AuthSession, Product } from './types';

interface ApplicationPageProps {
  session: AuthSession;
  onBack: () => void;
  onOrderCreated: () => void;
  onSessionExpired: () => void;
}

export function ApplicationPage({ session, onBack, onOrderCreated, onSessionExpired }: ApplicationPageProps) {
  const params = new URLSearchParams(window.location.search);
  const planId = params.get('plan_id') ?? '';
  const itemId = params.get('item_id') ?? '';
  const [product, setProduct] = useState<Product>();
  const [error, setError] = useState<string>();

  useEffect(() => {
    let ignore = false;
    setError(undefined);
    setProduct(undefined);
    if (!planId || !itemId) {
      setError('请从保险方案里选择要投保的商品。');
      return;
    }
    getInsurancePlan(session.access_token, planId).then((plan) => {
      const item = plan.items.find((candidate) => candidate.id === itemId);
      if (!item || item.status === 'insured') throw new Error('方案项不存在或已完成投保。');
      return getProduct(item.product_id);
    }).then((result) => { if (!ignore) setProduct(result); }).catch((reason: unknown) => {
      if (ignore) return;
      if (reason instanceof ApiError && reason.status === 401) onSessionExpired();
      else setError(reason instanceof Error ? reason.message : '加载方案项失败');
    });
    return () => { ignore = true; };
  }, [planId, itemId, session.access_token, onSessionExpired]);

  return (
    <main className="application-shell">
      <Button onClick={onBack}>返回</Button>
      <h1>方案投保演示</h1>
      {error ? <Alert showIcon type="error" message={error} /> : !product ? <Spin /> : (
        <Card title={product.name}>
          <PremiumQuoteForm productId={product.id} accessToken={session.access_token}
            plan={{ planId, itemId }} onOrderCreated={onOrderCreated} />
        </Card>
      )}
    </main>
  );
}
