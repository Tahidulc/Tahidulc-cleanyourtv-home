import { defineConfig } from "vite";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL(".", import.meta.url));

export default defineConfig({
  root,
  base: "./",
  build: {
    outDir: fileURLToPath(new URL("../dist/app", import.meta.url)),
    emptyOutDir: true,
    chunkSizeWarningLimit: 1200,
  },
  server: {
    // `npm run dev`: the UI from Vite, the API from a running `npm run serve`.
    proxy: {
      "/api": "http://127.0.0.1:8686",
      "/proxy": "http://127.0.0.1:8686",
    },
  },
});
