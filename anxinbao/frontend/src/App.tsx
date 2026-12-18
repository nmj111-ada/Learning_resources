import { message } from 'antd';
import { useCallback, useEffect, useState } from 'react';

import { AdminPage } from './AdminPage';
import { AdvisorPage } from './AdvisorPage';
import { ApplicationPage } from './ApplicationPage';
import { ApiError, logoutSession } from './api';
import { restoreSession, withSessionLock } from './auth';
import { CustomerBusinessPage } from './CustomerBusinessPage';
import { HomePage } from './HomePage';
import type { AuthSession, PlanOrderLink } from './types';

function navigate(path: string) {
  window.history.pushState({}, '', path);
  window.dispatchEvent(new PopStateEvent('popstate'));
}

function applyPath(target: PlanOrderLink, from: 'advisor' | 'my-insurance') {
  const params = new URLSearchParams({
    from,
    plan_id: target.planId,
    item_id: target.itemId,
  });
  return `/apply?${params.toString()}`;
}

export default function App() {
  const [path, setPath] = useState(window.location.pathname);
  const [session, setSession] = useState<AuthSession | null>(null);
  const [restoring, setRestoring] = useState(true);
  const [loggingOut, setLoggingOut] = useState(false);
  const [toast, toastHolder] = message.useMessage();

  useEffect(() => {
    const updatePath = () => setPath(window.location.pathname);
    window.addEventListener('popstate', updatePath);
    return () => window.removeEventListener('popstate', updatePath);
  }, []);

  useEffect(() => {
    let active = true;
    void restoreSession().then((restored) => {
      if (active) setSession(restored);
    }).catch(() => {
      // 未登录的访客也可以浏览商品。
    }).finally(() => {
      if (active) setRestoring(false);
    });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (!session || loggingOut) return;
    let active = true;
    let timer = window.setTimeout(refresh, Math.max(1, session.expires_in - 60) * 1000);

    async function refresh() {
      try {
        const refreshed = await restoreSession();
        if (active) setSession(refreshed);
      } catch (failure) {
        if (!active) return;
        if (failure instanceof ApiError && failure.status === 401) {
          setSession(null);
          return;
        }
        timer = window.setTimeout(refresh, 30_000);
      }
    }

    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [session, loggingOut]);

  function authenticated(nextSession: AuthSession, adminLogin: boolean) {
    setSession(nextSession);
    if (adminLogin) navigate('/admin');
  }

  async function logout() {
    if (!session || loggingOut) return;
    setLoggingOut(true);
    try {
      await withSessionLock(() => logoutSession(session));
      setSession(null);
      if (path === '/advisor' || path === '/apply' || path === '/my-insurance') navigate('/');
    } catch {
      void toast.error('退出失败，请稍后重试');
    } finally {
      setLoggingOut(false);
    }
  }

  const sessionExpired = useCallback(() => {
    setSession(null);
    navigate('/');
  }, []);

  if (restoring) return <p role="status">正在恢复会话…</p>;

  if (path === '/admin') return <>{toastHolder}<AdminPage session={session} onAuthenticated={authenticated}
    onBack={() => navigate('/')} onLogout={logout} onSessionExpired={() => setSession(null)} /></>;

  if (path === '/my-insurance' && session) {
    return <CustomerBusinessPage session={session} onBack={() => navigate('/')}
      onApply={(target) => navigate(applyPath(target, 'my-insurance'))} onSessionExpired={sessionExpired} />;
  }

  if (path === '/advisor' && session) {
    return (
      <AdvisorPage
        session={session}
        onBack={() => navigate('/')}
        onSessionExpired={sessionExpired}
        onApplyProduct={(target) => navigate(applyPath(target, 'advisor'))}
        onOpenPlans={() => navigate('/my-insurance?tab=plans')}
      />
    );
  }

  if (path === '/apply' && session) {
    return (
      <ApplicationPage
        session={session}
        onBack={() => navigate(new URLSearchParams(window.location.search).get('from') === 'my-insurance' ? '/my-insurance?tab=plans' : '/advisor')}
        onOrderCreated={() => navigate('/my-insurance')}
        onSessionExpired={sessionExpired}
      />
    );
  }

  return (
    <>
      {toastHolder}
      <HomePage
        session={session}
        initialAuthOpen={path === '/advisor' || path === '/apply' || path === '/my-insurance'}
        onAuthenticated={authenticated}
        onLogout={logout}
        onConsult={() => navigate('/advisor')}
        onCustomerBusiness={() => navigate('/my-insurance')}
      />
    </>
  );
}
