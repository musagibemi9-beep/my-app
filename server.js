// Zero-dependency local server: `npm run dev`
// Serves static files from /public and mounts the same API handler that
// Vercel uses in production, so local and deployed behave identically.
import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { loadEnv } from "./lib/env.js";
loadEnv();
const api = (await import("./api/index.js")).default;
const { securityHeaders } = await import("./lib/http.js");

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC = path.join(__dirname, "public");
const PORT = Number(process.env.PORT) || 3000;
const HOST = process.env.HOST || "0.0.0.0";

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".txt": "text/plain; charset=utf-8",
  ".md": "text/plain; charset=utf-8",
  ".woff2": "font/woff2",
  ".ttf": "font/ttf",
  ".pdf": "application/pdf",
};

function safeJoin(root, reqPath) {
  const decoded = decodeURIComponent(reqPath.split("?")[0]);
  const full = path.normalize(path.join(root, decoded));
  if (!full.startsWith(root)) return null;
  return full;
}

function serveFile(res, file, status = 200) {
  const ext = path.extname(file).toLowerCase();
  res.writeHead(status, {
    "content-type": MIME[ext] || "application/octet-stream",
    "cache-control": ext === ".html" ? "no-cache" : "public, max-age=300",
  });
  fs.createReadStream(file).pipe(res);
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  let pathname = url.pathname;

  if (pathname.startsWith("/api/") || pathname.startsWith("/r/")) {
    return api(req, res);
  }

  securityHeaders(res);

  if (pathname === "/") pathname = "/index.html";
  // Clean URLs: /tool -> /tool.html, /app -> /app/index.html
  if (!path.extname(pathname) && pathname !== "/") {
    const asHtml = path.join(PUBLIC, pathname + ".html");
    if (fs.existsSync(asHtml)) pathname = pathname + ".html";
  }
  let file = safeJoin(PUBLIC, pathname);
  if (!file) {
    res.writeHead(400).end("Bad path");
    return;
  }
  if (fs.existsSync(file) && fs.statSync(file).isDirectory()) file = path.join(file, "index.html");
  if (!fs.existsSync(file)) {
    const notFound = path.join(PUBLIC, "404.html");
    if (fs.existsSync(notFound)) return serveFile(res, notFound, 404);
    res.writeHead(404, { "content-type": "text/plain" }).end("Not found");
    return;
  }
  return serveFile(res, file);
});

server.listen(PORT, HOST, () => {
  console.log(`Review Engine running at http://localhost:${PORT}`);
  console.log(`  Free tool:     http://localhost:${PORT}/`);
  console.log(`  Reply Studio:  http://localhost:${PORT}/app`);
  console.log(`  Operator plan: http://localhost:${PORT}/app#operator`);
});
