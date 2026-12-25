import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const root = import.meta.dirname;

export default defineConfig({
  plugins: [react()],
  resolve: { alias: { "@": root } },
  test: {
    unstubAllEnvs: true,
    unstubAllGlobals: true,
    projects: [
      // Server code runs in Node, screens in a simulated browser.
      { extends: true, test: { name: "server", environment: "node", include: ["{app,lib}/**/*.test.ts", "*.test.ts"] } },
      {
        extends: true,
        test: {
          name: "screens",
          environment: "jsdom",
          include: ["{app,components,lib}/**/*.test.tsx"],
          setupFiles: ["./test/setup.ts"],
        },
      },
    ],
  },
});
