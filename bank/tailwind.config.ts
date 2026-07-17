import type { Config } from "tailwindcss";

const config: Config = {
  content: [
    "./app/**/*.{js,ts,jsx,tsx,mdx}",
    "./components/**/*.{js,ts,jsx,tsx,mdx}",
  ],
  theme: {
    extend: {
      colors: {
        sbi: {
          navy: "#0b1f3a",
          blue: "#1b4b8a",
          accent: "#2f6fd0",
        },
      },
    },
  },
  plugins: [],
};

export default config;
