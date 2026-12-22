import { defineConfig, devices } from "@playwright/test";

const PORT = 4174;

/** The phone test: plays a modded night on the built page (run `npm run build` first) at phone size. */
export default defineConfig({
  testDir: "tests/e2e",
  forbidOnly: true,
  reporter: "list",
  use: {
    ...devices["Pixel 7"],
    baseURL: `http://localhost:${String(PORT)}/`,
  },
  webServer: {
    command: `npx vite preview --port ${String(PORT)} --strictPort`,
    url: `http://localhost:${String(PORT)}/`,
    reuseExistingServer: true,
  },
});
