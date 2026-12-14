import { refreshSession } from './api';
import type { AuthSession } from './types';

export function withSessionLock<T>(action: () => Promise<T>): Promise<T> {
  // 同一个浏览器的多个标签页共用 Cookie，依次刷新，避免拿到同一枚旧令牌。
  return navigator.locks ? navigator.locks.request('anxinbao-session', action) : action();
}

let pendingRefresh: Promise<AuthSession> | undefined;

export function restoreSession(): Promise<AuthSession> {
  pendingRefresh ??= withSessionLock(refreshSession).finally(() => {
    pendingRefresh = undefined;
  });
  return pendingRefresh;
}
