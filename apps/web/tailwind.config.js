/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        background: "#09090b",
        foreground: "#fafafa",
        card: "#111114",
        border: "#27272a",
        muted: "#18181b",
        "muted-foreground": "#a1a1aa",
        primary: "#10b981",
        "primary-foreground": "#022c22",
        destructive: "#ef4444",
        warning: "#f59e0b"
      }
    }
  },
  plugins: []
};
