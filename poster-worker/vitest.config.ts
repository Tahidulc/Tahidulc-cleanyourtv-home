import { defineConfig } from "vitest/config";

export default defineConfig({
  test: {
    include: ["test/**/*.test.ts"],
    environment: "node",
    testTimeout: 30_000,
    // Tests never touch the network: every ESPN or provider call goes through an injected fetch.
    pool: "forks",
  },
});
