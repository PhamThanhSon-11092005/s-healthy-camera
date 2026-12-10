import { defineConfig } from "vite";

const apiProxy = {
  "/api": {
    target: process.env.SHEALTHY_BACKEND_URL || "http://127.0.0.1:8080",
  },
};

export default defineConfig({
  build: { rolldownOptions: { input: { main: "index.html", monitorFace: "monitor-face.html" } } },
  server: { host: "127.0.0.1", port: 5174, strictPort: true, proxy: apiProxy },
  preview: { host: "127.0.0.1", port: 5174, strictPort: true, proxy: apiProxy },
});
