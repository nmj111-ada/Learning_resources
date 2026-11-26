import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_');
  const backendHost = env.VITE_BACKEND_HOST || '127.0.0.1';
  const backendPort = env.VITE_BACKEND_PORT || '8001';

  return {
    plugins: [react()],
    server: {
      port: 5173,
      proxy: {
        // 商品列表交给 Java，支持 ?category=medical 这样的分类参数
        '^/api/v1/products(\\?|$)': {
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
