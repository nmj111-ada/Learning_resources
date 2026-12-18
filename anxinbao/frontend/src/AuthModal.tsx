import { LockOutlined, UserOutlined } from '@ant-design/icons';
import { Alert, Button, Form, Input, Modal, Segmented } from 'antd';
import { useState } from 'react';

import { login, register } from './api';
import type { AuthSession } from './types';

interface AuthModalProps {
  open: boolean;
  onCancel: () => void;
  onSuccess: (session: AuthSession, adminLogin: boolean) => void;
}

interface AuthFormValues {
  username: string;
  password: string;
  email?: string;
  displayName?: string;
}

export function AuthForm({ onSuccess, onSubmitting, adminOnly = false }: {
  onSuccess: AuthModalProps['onSuccess'];
  onSubmitting: (submitting: boolean) => void;
  adminOnly?: boolean;
}) {
  const [admin, setAdmin] = useState(adminOnly);
  const [registering, setRegistering] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const action = registering ? '注册' : '登录';

  async function submit(values: AuthFormValues) {
    setSubmitting(true);
    onSubmitting(true);
    setError(null);
    try {
      const session = registering ? await register({ ...values, email: values.email ?? '' }) : await login(values, admin);
      onSuccess(session, admin);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : `${action}失败，请重试`);
    } finally {
      setSubmitting(false);
      onSubmitting(false);
    }
  }

  return (
    <>
      <div className="auth-modal__header">
        <h2>欢迎来到安心保</h2>
        {!adminOnly && <Segmented options={['普通登录', '管理员登录']} value={admin ? '管理员登录' : '普通登录'}
          disabled={submitting} onChange={(mode) => { setAdmin(mode === '管理员登录'); setRegistering(false); setError(null); }} />}
      </div>
      {error && <Alert className="auth-modal__alert" type="error" showIcon message={error} />}
      <Form<AuthFormValues>
        key={action}
        layout="vertical"
        onFinish={submit}
        requiredMark={false}
        disabled={submitting}
      >
        <Form.Item label="用户名" name="username" rules={[{ required: true, message: '请输入用户名' }]}>
          <Input prefix={<UserOutlined />} size="large" autoComplete="username" maxLength={80} />
        </Form.Item>
        {registering && (
          <>
            <Form.Item label="邮箱" name="email" rules={[{ required: true, type: 'email', message: '请输入有效邮箱' }]}>
              <Input size="large" autoComplete="email" maxLength={160} />
            </Form.Item>
            <Form.Item
              label="昵称（选填）"
              name="displayName"
              rules={[{
                validator: (_, value?: string) => Array.from(value?.trim() ?? '').length <= 10
                  ? Promise.resolve()
                  : Promise.reject(new Error('昵称最多 10 个字符')),
              }]}
            >
              <Input size="large" autoComplete="nickname" />
            </Form.Item>
          </>
        )}
        <Form.Item
          label="密码"
          name="password"
          rules={[{ required: true, message: '请输入密码' }, ...(registering ? [{ min: 6, message: '密码至少需要 6 位' }] : [])]}
        >
          <Input.Password prefix={<LockOutlined />} size="large" autoComplete={registering ? 'new-password' : 'current-password'} />
        </Form.Item>
        <button className="auth-submit" type="submit" disabled={submitting}>
          {submitting ? `${action}中…` : action}
        </button>
        {!admin && <Button type="link" block onClick={() => {
          setError(null);
          setRegistering(!registering);
        }}>
          {registering ? '已有账号，去登录' : '没有账号，去注册'}
        </Button>}
      </Form>
    </>
  );
}

export function AuthModal({ open, onCancel, onSuccess }: AuthModalProps) {
  const [submitting, setSubmitting] = useState(false);

  return (
    <Modal
      open={open}
      title={null}
      footer={null}
      width={420}
      onCancel={submitting ? undefined : onCancel}
      closable={!submitting}
      destroyOnHidden
      centered
    >
      <AuthForm onSuccess={onSuccess} onSubmitting={setSubmitting} />
    </Modal>
  );
}
