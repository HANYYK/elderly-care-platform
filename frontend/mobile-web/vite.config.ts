import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import path from 'node:path';

export default defineConfig({
  base: process.env.VITE_BASE_PATH || '/',
  plugins: [vue()],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src'),
      '@shared': path.resolve(__dirname, '../shared'),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 5174,
    fs: {
      allow: ['.', '../shared'],
    },
    proxy: {
      '/api': {
        target: process.env.YILIN_API_TARGET || 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
    },
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (id.includes('node_modules/vant') || id.includes('node_modules/@vant')) {
            return 'vant';
          }
          if (id.includes('node_modules')) return 'vendor';
        },
      },
    },
  },
});
