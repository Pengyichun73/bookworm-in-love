import { defineConfig } from "vite";
import { resolve } from "node:path";
import uni from "@dcloudio/vite-plugin-uni";

process.env.UNI_INPUT_DIR = resolve(process.env.UNI_INPUT_DIR || ".");

export default defineConfig({
  plugins: [uni()],
});
