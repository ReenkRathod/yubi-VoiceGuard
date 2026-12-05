import http from "node:http";
import fs from "node:fs/promises";
import path from "node:path";
import { execFile } from "node:child_process";
import { promisify } from "node:util";

const execFileAsync = promisify(execFile);
const distDir = path.join(process.cwd(), "dist");
const apiTarget = process.env.API_URL || "http://127.0.0.1:4000";
const port = Number(process.env.WEB_PORT || 5173);

await execFileAsync(process.execPath, [path.join(process.cwd(), "scripts/build.mjs")]);

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".map": "application/json; charset=utf-8"
};

const server = http.createServer(async (req, res) => {
  const urlPath = (req.url || "/").split("?")[0] || "/";

  if (urlPath.startsWith("/api") || urlPath === "/health") {
    try {
      const chunks = [];
      for await (const chunk of req) chunks.push(chunk);
      const body = chunks.length > 0 ? Buffer.concat(chunks) : undefined;
      const upstream = await fetch(`${apiTarget}${req.url}`, {
        method: req.method,
        headers: req.headers,
        body: req.method === "GET" || req.method === "HEAD" ? undefined : body
      });
      res.writeHead(upstream.status, Object.fromEntries(upstream.headers.entries()));
      const buf = Buffer.from(await upstream.arrayBuffer());
      res.end(buf);
    } catch (err) {
      res.writeHead(502, { "content-type": "application/json" });
      res.end(JSON.stringify({ error: "API_UNREACHABLE", message: err.message }));
    }
    return;
  }

  const candidate = urlPath === "/" ? "/index.html" : urlPath;
  const fullPath = path.join(distDir, candidate);

  try {
    const content = await fs.readFile(fullPath);
    const ext = path.extname(fullPath);
    res.writeHead(200, { "content-type": MIME_TYPES[ext] || "application/octet-stream" });
    res.end(content);
  } catch {
    const fallback = await fs.readFile(path.join(distDir, "index.html"));
    res.writeHead(200, { "content-type": "text/html; charset=utf-8" });
    res.end(fallback);
  }
});

server.listen(port, () => {
  console.log(`VoiceGuard Web Dashboard listening on http://127.0.0.1:${port} (proxying API -> ${apiTarget})`);
});
