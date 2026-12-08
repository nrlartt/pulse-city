import { createServer } from "node:http";
import { createHandler } from "./service.ts";

const port = Number(process.env.PORT ?? "8787");
const host = process.env.PULSE_PROXY_HOST ?? "127.0.0.1";
const buckets = new Map<string, { resetsAt: number; used: number }>();
const handler = createHandler(process.env, undefined, async (address, endpoint) => {
  const now = Date.now();
  const key = `${endpoint}:${address}`;
  let bucket = buckets.get(key);
  if (!bucket || now >= bucket.resetsAt) {
    bucket = { resetsAt: now + 60_000, used: 0 };
    buckets.set(key, bucket);
  }
  bucket.used++;
  return bucket.used <= (endpoint === "city" ? 30 : 20);
});

const cleanup = setInterval(() => {
  const now = Date.now();
  for (const [key, bucket] of buckets) {
    if (now >= bucket.resetsAt) buckets.delete(key);
  }
}, 60_000);
cleanup.unref();

createServer({ headersTimeout: 10_000, requestTimeout: 15_000 }, async (incoming, outgoing) => {
  try {
    const path = incoming.url ?? "/";
    const forwarded = process.env.RAILWAY_ENVIRONMENT_ID ? incoming.headers["x-forwarded-for"] : undefined;
    const address = typeof forwarded === "string" ? forwarded.split(",").at(-1)?.trim() : incoming.socket.remoteAddress;
    const request = new Request(`http://localhost:${port}${path.startsWith("/") ? path : "/"}`, { method: incoming.method });
    const response = await handler(request, address);
    outgoing.writeHead(response.status, Object.fromEntries(response.headers));
    outgoing.end(response.body ? Buffer.from(await response.arrayBuffer()) : undefined);
  } catch {
    if (!outgoing.headersSent) outgoing.writeHead(503, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    outgoing.end(JSON.stringify({ error: "Market data is temporarily unavailable." }));
  }
}).listen(port, host, () => process.stdout.write(`Pulse City proxy listening on ${port}\n`));
