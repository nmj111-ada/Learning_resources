import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_');
  const backendHost = env.VITE_BACKEND_HOST || '127.0.0.1';
  const backendPort = env.VITE_BACKEND_PORT || '18081';

  return {
    plugins: [react()],
    server: {
      port: 5173,
      proxy: {
        '/api/v1/admin/': {
          target: 'http://127.0.0.1:18082',
          changeOrigin: true,
        },
        '/api/v1/auth/': {
          target: 'http://127.0.0.1:18082',
          changeOrigin: true,
        },

        // 商品列表、数字 ID 详情和试算交给 Java，顾问的 candidates 接口走 Python。
        '^/api/v1/products(?:/[0-9]+(?:/(?:pricing-template|mock-quote))?)?(?:\\?|$)': {
          target: 'http://127.0.0.1:18082',
          changeOrigin: true,
        },

        '^/api/v1/(?:insurance-plans|orders|policies|claims)(?:[/?]|$)': {
          target: 'http://127.0.0.1:18082',
          changeOrigin: true,
        },

        // 其他 API 继续走 Python
        '/api': {
          target: `http://${backendHost}:${backendPort}`,
          changeOrigin: true,
        },
      },
    },
  };
});
