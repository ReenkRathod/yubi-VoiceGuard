/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        background: "#f5f7fb",
        foreground: "#0f172a",
        card: "#ffffff",
        border: "#e2e8f0",
        muted: "#f1f5f9",
        "muted-foreground": "#64748b",
        primary: "#2563eb",
        "primary-foreground": "#ffffff",
        destructive: "#ef4444",
        warning: "#f59e0b"
      }
    }
  },
  plugins: []
};
