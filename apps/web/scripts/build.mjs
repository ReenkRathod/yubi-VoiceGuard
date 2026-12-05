import fs from "node:fs/promises";
import path from "node:path";
import esbuild from "esbuild";
import postcss from "postcss";
import tailwindcss from "tailwindcss";
import autoprefixer from "autoprefixer";

const root = process.cwd();
const distDir = path.join(root, "dist");
const assetsDir = path.join(distDir, "assets");

await fs.rm(distDir, { recursive: true, force: true });
await fs.mkdir(assetsDir, { recursive: true });

await esbuild.build({
  entryPoints: [path.join(root, "src/main.tsx")],
  bundle: true,
  minify: true,
  sourcemap: true,
  format: "esm",
  target: ["es2022"],
  outfile: path.join(assetsDir, "main.js"),
  loader: { ".css": "empty" }
});

const rawCss = await fs.readFile(path.join(root, "src/index.css"), "utf8");
const processed = await postcss([tailwindcss, autoprefixer]).process(rawCss, {
  from: path.join(root, "src/index.css"),
  to: path.join(assetsDir, "style.css")
});
await fs.writeFile(path.join(assetsDir, "style.css"), processed.css, "utf8");

const html = `<!doctype html>
<html lang="en" class="dark">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>VoiceGuard — AI Agent Safety &amp; Invariant Platform</title>
    <link rel="stylesheet" href="/assets/style.css" />
  </head>
  <body class="bg-background text-foreground antialiased">
    <div id="root"></div>
    <script type="module" src="/assets/main.js"></script>
  </body>
</html>
`;

await fs.writeFile(path.join(distDir, "index.html"), html, "utf8");
console.log("Built @voiceguard/web into", distDir);
