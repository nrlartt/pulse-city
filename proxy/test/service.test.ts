import assert from "node:assert/strict";
import test from "node:test";
import type { Storage } from "../src/cache.ts";
import { isAddress, poolRows, type Snapshot } from "../src/market.ts";
import { createHandler } from "../src/service.ts";

const pool = "Fe7bpDYCs74GqiCUF14HwgUMToPKV1d9mDYVX5BTohFr";
const token = "2j5SaS7xy776qCBpyPQbZjyQSAtKiFgrwjfErthnW2ZM";
const quote = "So11111111111111111111111111111111111111112";
const now = new Date().toISOString();
const poolRow = {
  id: `solana_${pool}`,
  attributes: {
    address: pool, name: "Test / SOL", base_token_price_usd: "0.012",
    price_change_percentage: { h24: "-4.2" }, volume_usd: { h1: "1550", h24: "12500" },
    reserve_in_usd: "8900", pool_created_at: now, transactions: { h1: { buys: 4, sells: 2 } },
  },
  relationships: {
    base_token: { data: { id: `solana_${token}` } },
    quote_token: { data: { id: `solana_${quote}` } },
  },
};
const tokens = [{ id: `solana_${token}`, attributes: { name: "Test Coin", symbol: "TEST", coingecko_coin_id: "test-coin" } }];
const risk = { gt_score: 38, mint_authority: "yes", freeze_authority: "no" };

function request(path: string, init?: RequestInit) {
  return new Request(`http://localhost${path}`, init);
}

function marketMock(visit?: (url: URL, headers: Headers) => Response | undefined): typeof fetch {
  return async (input, init) => {
    const url = new URL(String(input));
    const overridden = visit?.(url, new Headers(init?.headers));
    if (overridden) return overridden;
    if (url.pathname.endsWith("/global")) {
      return Response.json({ data: { fear_and_greed_index: { value: 41 }, market_cap_change_percentage_24h_usd: -3.1 } });
    }
    if (url.pathname.endsWith("/info")) return Response.json({ data: { attributes: risk } });
    if (url.pathname.endsWith("/ohlcv/hour")) {
      return Response.json({ data: { attributes: { ohlcv_list: [[2, 2, 3, 1, 3, 5], [1, 2, 3, 1, 2, 4], [3, null, 1, 2, 2, 5]] } } });
    }
    if (url.pathname.endsWith("/trades")) {
      return Response.json({ data: [
        { attributes: { to_token_address: token, block_timestamp: now, volume_in_usd: "1200", is_anomalous: false } },
        { attributes: { to_token_address: token, block_timestamp: now, volume_in_usd: "12000", is_anomalous: true } },
      ] });
    }
    return Response.json({ data: [poolRow], included: tokens });
  };
}

test("uses live fields and supplies a compact city, chart and district schema", async () => {
  let trendingCalls = 0;
  const handler = createHandler({}, undefined, undefined, marketMock((url, headers) => {
    assert.equal(headers.has("x-cg-pro-api-key"), false);
    assert.equal(headers.has("x-cg-demo-api-key"), false);
    if (url.pathname.endsWith("/trending_pools")) trendingCalls++;
    return undefined;
  }));
  const [first, second] = await Promise.all([handler(request("/city")), handler(request("/city"))]);
  assert.equal(trendingCalls, 1);
  assert.equal(first.status, 200);
  assert.equal(second.headers.get("X-Pulse-Cache"), "fresh");
  const city = await first.json();
  assert.equal(city.buildings.length, 1);
  assert.equal(city.source, "geckoterminal");
  assert.equal(city.attribution, "Data by CoinGecko");
  assert.equal(city.sky.mood, "fear");
  assert.equal(city.buildings[0].priceChange24h, -4.2);
  assert.equal(city.buildings[0].volume24h, 12500);
  assert.equal(city.buildings[0].name, "Test Coin");
  assert.equal(city.buildings[0].mintAuthority, true);
  assert.equal(city.buildings[0].freezeAuthority, false);
  assert.equal(city.buildings[0].riskSource, "geckoterminal");
  assert.equal(city.buildings[0].largeBuyUsd, 1200);
  assert.equal(city.buildings[0].largeBuySource, "geckoterminal");
  assert.equal(city.buildings[0].isNew, true);
  const detail = await (await handler(request(`/token/${token}?pool=${pool}`))).json();
  assert.equal(detail.token.pool, pool);
  assert.deepEqual(detail.ohlcv.map((candle: number[]) => candle[0]), [1, 2]);
  assert.equal(detail.ohlcvCurrency, "usd");
  assert.equal(detail.ohlcvSource, "pool");
  assert.equal(detail.ohlcvProvider, "geckoterminal");
  const district = await (await handler(request(`/district?tokens=${token},${token}`))).json();
  assert.equal(district.buildings.length, 1);
  assert.equal(district.buildings[0].token, token);
});

test("keeps risk and trade providers independent of a fallback pool provider", async () => {
  const handler = createHandler({ COINGECKO_API_KEY: "fixture-pro" }, undefined, undefined, marketMock((url) => {
    if (url.hostname !== "pro-api.coingecko.com") return undefined;
    if (url.pathname.endsWith("/trending_pools") || url.pathname.endsWith("/new_pools")) {
      return new Response(null, { status: 503 });
    }
    if (url.pathname.endsWith("/megafilter")) return Response.json({ data: [] });
    return undefined;
  }));
  const city = await (await handler(request("/city"))).json();
  const detail = await (await handler(request(`/token/${token}?pool=${pool}`))).json();
  const district = await (await handler(request(`/district?tokens=${token}`))).json();
  for (const building of [city.buildings[0], detail.token, district.buildings[0]]) {
    assert.equal(building.source, "geckoterminal");
    assert.equal(building.riskSource, "coingecko");
    assert.equal(building.mintAuthority, true);
    assert.equal(building.freezeAuthority, false);
    assert.equal(building.largeBuySource, "coingecko");
    assert.equal(building.largeBuyUsd, 1200);
  }
});

test("leaves unavailable risk and trade providers unset", async () => {
  const handler = createHandler({}, undefined, undefined, marketMock((url) => {
    if (url.pathname.endsWith("/info")) return Response.json({ data: { attributes: {} } });
    if (url.pathname.endsWith("/trades")) return Response.json({ data: [] });
    return undefined;
  }));
  const city = await (await handler(request("/city"))).json();
  assert.equal(city.buildings[0].riskSource, null);
  assert.equal(city.buildings[0].largeBuySource, null);
});

test("catalog combines real upstream pages, removes duplicate pools and leaves city at 40", async () => {
  const uniqueRow = (index: number) => {
    const alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    const value = 256 + index;
    const address = "1".repeat(30) + alphabet[Math.floor(value / 58)] + alphabet[value % 58];
    return { ...poolRow, id: `solana_${address}`, attributes: { ...poolRow.attributes, address } };
  };
  const pages: string[] = [];
  let metadataCalls = 0;
  const handler = createHandler({}, undefined, undefined, marketMock((url) => {
    const kind = url.pathname.split("/").at(-1);
    if (kind === "info" || kind === "trades") metadataCalls++;
    if (kind !== "pools" && kind !== "new_pools" && kind !== "trending_pools") return undefined;
    const page = Number(url.searchParams.get("page") ?? 1);
    pages.push(`${kind}:${page}`);
    const offset = (kind === "pools" ? 0 : kind === "new_pools" ? 59 : 99) + ((page - 1) * 20);
    return Response.json({ data: Array.from({ length: 20 }, (_, index) => uniqueRow(offset + index)), included: tokens });
  }));
  const [first, cached] = await Promise.all([handler(request("/pools")), handler(request("/pools"))]);
  assert.equal(first.status, 200);
  const catalog = await first.json();
  assert.deepEqual(pages, ["pools:1", "pools:2", "pools:3", "new_pools:1", "new_pools:2", "trending_pools:1"]);
  assert.equal(catalog.source, "geckoterminal");
  assert.equal(catalog.buildings.length, 119);
  assert.equal(catalog.buildings[0].volume1h, 1550);
  assert.equal(new Set(catalog.buildings.map((building: { pool: string }) => building.pool)).size, 119);
  assert.deepEqual(await cached.json(), catalog);
  assert.equal(metadataCalls, 0);
  const city = await (await handler(request("/city"))).json();
  assert.equal(city.buildings.length, 40);
  assert.ok(metadataCalls > 0);
});

test("search uses the Solana endpoint, caches text searches, and preserves the actual fallback provider", async () => {
  const providers: string[] = [];
  const handler = createHandler({ COINGECKO_API_KEY: "fixture-pro" }, undefined, undefined, marketMock((url, headers) => {
    assert.ok(url.pathname.endsWith("/search/pools"));
    assert.equal(url.searchParams.get("query"), "Test Coin");
    assert.equal(url.searchParams.get("network"), "solana");
    assert.equal(url.searchParams.get("page"), "1");
    providers.push(url.hostname);
    if (url.hostname === "pro-api.coingecko.com") return new Response(null, { status: 503 });
    assert.equal(headers.has("x-cg-pro-api-key"), false);
    return undefined;
  }));
  const first = await (await handler(request("/pools?query=%20Test%20Coin%20"))).json();
  const cached = await (await handler(request("/pools?query=test%20coin"))).json();
  assert.equal(first.source, "geckoterminal");
  assert.equal(first.buildings[0].source, "geckoterminal");
  assert.equal(first.buildings[0].token, token);
  assert.deepEqual(cached, first);
  assert.deepEqual(providers, ["pro-api.coingecko.com", "api.geckoterminal.com"]);
});

test("search by mint includes matching quote-side tokens and search by pool opens the exact pool", async () => {
  const handler = createHandler({}, undefined, undefined, marketMock((url) => {
    assert.ok(url.pathname.endsWith("/search/pools"));
    return undefined;
  }));
  const mint = await (await handler(request(`/pools?query=${quote}`))).json();
  const byPool = await (await handler(request(`/pools?query=${pool}`))).json();
  assert.equal(mint.buildings.length, 1);
  assert.equal(mint.buildings[0].token, quote);
  assert.equal(mint.buildings[0].pool, pool);
  assert.equal(byPool.buildings.length, 1);
  assert.equal(byPool.buildings[0].token, token);
  assert.equal(byPool.buildings[0].pool, pool);
});

test("uses listed-coin candles when the pool chart is rate limited and keeps volume absent", async () => {
  const hour = Math.floor(Date.now() / 3_600_000) * 3_600_000;
  const handler = createHandler({}, undefined, undefined, marketMock((url) => {
    if (url.pathname.endsWith("/ohlcv/hour")) return new Response(null, { status: 429 });
    if (url.pathname.endsWith("/coins/test-coin/ohlc")) {
      assert.equal(url.searchParams.get("vs_currency"), "usd");
      assert.equal(url.searchParams.get("days"), "1");
      return Response.json([[hour - 1_800_000, 10, 17, 9, 15], [hour, 15, 18, 12, 16]]);
    }
    return undefined;
  }));
  const detail = await (await handler(request(`/token/${token}?pool=${pool}`))).json();
  assert.equal(detail.ohlcvSource, "coin");
  assert.equal(detail.ohlcvProvider, "coingecko");
  assert.deepEqual(detail.ohlcv, [[hour / 1_000, 10, 18, 9, 16, null]]);
});

test("retains the OHLCV fallback provider independently of the pool provider", async () => {
  let fallbackCalls = 0;
  const handler = createHandler({ COINGECKO_API_KEY: "fixture-pro" }, undefined, undefined, marketMock((url) => {
    if (url.pathname.endsWith("/ohlcv/hour")) {
      if (url.hostname === "pro-api.coingecko.com") return new Response(null, { status: 503 });
      assert.equal(url.hostname, "api.geckoterminal.com");
      fallbackCalls++;
    }
    return undefined;
  }));
  const exactPool = await (await handler(request(`/token/${token}?pool=${pool}`))).json();
  const defaultPool = await (await handler(request(`/token/${token}`))).json();
  for (const detail of [exactPool, defaultPool]) {
    assert.equal(detail.token.source, "coingecko");
    assert.equal(detail.ohlcvSource, "pool");
    assert.equal(detail.ohlcvProvider, "geckoterminal");
  }
  assert.equal(fallbackCalls, 1);
});

test("refreshes old chart data without guessing its provider", async () => {
  const previous = [[1, 2, 3, 1, 2, 4]];
  const storage: Storage = {
    async read(key) {
      if (key.includes(":chart:")) return { value: previous, freshUntil: Date.now() + 60_000, expiresAt: Date.now() + 60_000 };
    },
    async write() {},
  };
  const detailPath = `/token/${token}?pool=${pool}`;
  const handler = createHandler({}, storage, undefined, marketMock());
  const refreshed = await (await handler(request(detailPath))).json();
  assert.deepEqual(refreshed.ohlcv.map((candle: number[]) => candle[0]), [1, 2]);
  assert.equal(refreshed.ohlcvSource, "pool");
  assert.equal(refreshed.ohlcvProvider, "geckoterminal");

  const unavailable = createHandler({}, storage, undefined, marketMock((url) => {
    if (url.pathname.endsWith("/ohlcv/hour") || url.pathname.endsWith("/coins/test-coin/ohlc")) {
      return new Response(null, { status: 503 });
    }
    return undefined;
  }));
  const detail = await (await unavailable(request(detailPath))).json();
  assert.deepEqual(detail.ohlcv, []);
  assert.equal(detail.ohlcvSource, "unavailable");
  assert.equal(detail.ohlcvProvider, null);
});

test("preserves a cached chart with a recorded provider different from the pool provider", async () => {
  const saved = { ohlcv: [[1, 2, 3, 1, 2, 4]], ohlcvProvider: "coingecko" };
  const storage: Storage = {
    async read(key) {
      if (key.includes(":chart:")) return { value: saved, freshUntil: Date.now() + 60_000, expiresAt: Date.now() + 60_000 };
    },
    async write() {},
  };
  let upstreamCharts = 0;
  const handler = createHandler({}, storage, undefined, marketMock((url) => {
    if (url.pathname.endsWith("/ohlcv/hour")) upstreamCharts++;
    return undefined;
  }));
  const detail = await (await handler(request(`/token/${token}?pool=${pool}`))).json();
  assert.deepEqual(detail.ohlcv, saved.ohlcv);
  assert.equal(detail.ohlcvSource, "pool");
  assert.equal(detail.ohlcvProvider, "coingecko");
  assert.equal(detail.token.source, "geckoterminal");
  assert.equal(upstreamCharts, 0);
});

test("sends secrets only to their configured CoinGecko hosts", async () => {
  let demoCalls = 0;
  const handler = createHandler(
    { COINGECKO_API_KEY: "fixture-pro", COINGECKO_DEMO_API_KEY: "fixture-demo" },
    undefined, undefined,
    marketMock((url, headers) => {
      assert.equal(url.search.includes("fixture"), false);
      if (url.hostname === "pro-api.coingecko.com") {
        assert.equal(headers.get("x-cg-pro-api-key"), "fixture-pro");
        assert.equal(headers.has("x-cg-demo-api-key"), false);
        return new Response(null, { status: 403 });
      }
      if (url.hostname === "api.coingecko.com") {
        demoCalls++;
        assert.equal(headers.get("x-cg-demo-api-key"), "fixture-demo");
      } else {
        assert.equal(headers.has("x-cg-demo-api-key"), false);
      }
      assert.equal(headers.has("x-cg-pro-api-key"), false);
      return undefined;
    }),
  );
  const response = await handler(request("/city"));
  assert.equal(response.status, 200);
  assert.ok(demoCalls > 0);
  assert.ok(!(await response.text()).includes("fixture"));
});

test("serves saved city data during upstream faults and exposes cache age in a response header", async () => {
  const [building] = poolRows({ data: [poolRow], included: tokens });
  const expiredCity: Snapshot = {
    updatedAt: "2026-12-07T20:00:00.000Z", source: "geckoterminal",
    sky: { mood: "neutral", fearGreed: null, source: "unavailable", marketChange24h: null },
    buildings: [{ ...building, source: "geckoterminal", gtScore: 42, largeBuyUsd: 1200, largeBuyAt: now }],
  };
  const storage: Storage = {
    async read(key) {
      if (key.endsWith(":city")) return { value: expiredCity, freshUntil: Date.now() - 1, expiresAt: Date.now() + 60_000 };
    },
    async write() {},
  };
  const unavailable: typeof fetch = async () => new Response(null, { status: 429, headers: { "Retry-After": "10" } });
  const handler = createHandler({}, storage, undefined, unavailable);
  const response = await handler(request("/city"));
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("X-Pulse-Cache"), "stale");
  const city = await response.json();
  assert.equal(city.updatedAt, expiredCity.updatedAt);
  assert.equal(city.buildings[0].source, "geckoterminal");
  assert.equal(city.buildings[0].priceChange24h, -4.2);
  assert.equal(city.buildings[0].gtScore, null);
  assert.equal(city.buildings[0].largeBuyUsd, null);

  const cold = await createHandler({}, undefined, undefined, unavailable)(request("/city"));
  assert.equal(cold.status, 503);
  assert.ok(cold.headers.get("Retry-After"));
});

test("limits public routes, validates addresses, and implements HEAD without an output body", async () => {
  let requests = 0;
  const handler = createHandler({}, undefined, async (address) => address !== "blocked", marketMock(() => {
    requests++;
    return undefined;
  }));
  assert.equal(isAddress("11111111111111111111111111111111"), true);
  assert.equal(isAddress("z".repeat(44)), false);
  assert.equal((await handler(request("/token/../../global"))).status, 404);
  assert.equal((await handler(request("/token/~invalid"))).status, 400);
  assert.equal((await handler(request(`/token/${token}?pool=invalid`))).status, 400);
  assert.equal((await handler(request(`/district?tokens=${Array(13).fill(token).join(",")}`))).status, 400);
  assert.equal((await handler(request("/pools?query=x"))).status, 400);
  assert.equal((await handler(request(`/pools?query=${"x".repeat(81)}`))).status, 400);
  assert.equal((await handler(request(`/pools?query=${"%20".repeat(81)}`))).status, 400);
  assert.equal((await handler(request("/pools?query=a%0ab"))).status, 400);
  assert.equal((await handler(request("/pools?query=%0Aab"))).status, 400);
  assert.equal((await handler(request("/pools?query=test"), "blocked")).status, 429);
  assert.equal((await handler(request("/pools"), "blocked")).status, 429);
  assert.equal((await handler(request("/city"), "blocked")).status, 429);
  assert.equal((await handler(request("/city", { method: "POST" }))).status, 405);
  const health = await handler(request("/health", { method: "HEAD" }));
  assert.equal(health.status, 200);
  assert.equal(await health.text(), "");
  assert.equal(requests, 0);
});

test("publishes only the release signing certificate and serves the wallet identity icon", async () => {
  const handler = createHandler({});
  const association = await handler(request("/.well-known/assetlinks.json"));
  assert.equal(association.status, 200);
  assert.equal(association.headers.get("content-type"), "application/json");
  const [statement] = await association.json();
  assert.deepEqual(statement.relation, ["delegate_permission/common.handle_all_urls"]);
  assert.equal(statement.target.package_name, "com.pulsecity.app");
  assert.deepEqual(statement.target.sha256_cert_fingerprints, [
    "6B:18:D2:68:3B:29:38:79:2B:B3:E7:3C:8E:C8:60:42:B0:94:6E:DA:18:86:C5:0D:8A:50:FA:5D:17:BE:3F:BE",
  ]);
  const icon = await handler(request("/icon.webp"));
  assert.equal(icon.headers.get("content-type"), "image/webp");
  assert.equal(Buffer.from(await icon.arrayBuffer()).subarray(8, 12).toString(), "WEBP");
});
