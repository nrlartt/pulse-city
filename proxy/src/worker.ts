import type { Storage, StoredEntry } from "./cache.ts";
import type { Env } from "./market.ts";
import { createHandler } from "./service.ts";

interface RateLimit {
  limit(options: { key: string }): Promise<{ success: boolean }>;
}

interface Bindings extends Env {
  CITY_READ_LIMIT?: RateLimit;
  DETAIL_READ_LIMIT?: RateLimit;
}

interface EdgeCache {
  match(key: Request): Promise<Response | undefined>;
  put(key: Request, value: Response): Promise<void>;
}

let handler: ReturnType<typeof createHandler> | undefined;
let currentEnv: Bindings | undefined;

export default {
  fetch(request: Request, env: Bindings): Promise<Response> {
    if (!handler || currentEnv?.COINGECKO_API_KEY !== env.COINGECKO_API_KEY
      || currentEnv?.COINGECKO_DEMO_API_KEY !== env.COINGECKO_DEMO_API_KEY) {
      const edge = (globalThis.caches as (CacheStorage & { default?: EdgeCache }) | undefined)?.default;
      const storage = edge && edgeStorage(edge, new URL(request.url).origin);
      handler = createHandler(env, storage, async (address, endpoint) => {
        const bucket = endpoint === "city" ? env.CITY_READ_LIMIT : env.DETAIL_READ_LIMIT;
        return (await bucket?.limit({ key: address }))?.success ?? true;
      });
      currentEnv = env;
    }
    return handler(request, request.headers.get("CF-Connecting-IP") ?? undefined);
  },
};

function edgeStorage(cache: EdgeCache, origin: string): Storage {
  const keyRequest = (key: string) => new Request(new URL(`/__pulsecity_cache/${encodeURIComponent(key)}`, origin));
  return {
    async read(key) {
      const response = await cache.match(keyRequest(key));
      return response?.json() as Promise<StoredEntry> | undefined;
    },
    async write(key, entry) {
      const maxAge = Math.max(0, Math.ceil((entry.expiresAt - Date.now()) / 1_000));
      await cache.put(keyRequest(key), Response.json(entry, { headers: { "Cache-Control": `public, max-age=${maxAge}` } }));
    },
  };
}
