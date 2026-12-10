import { DataCache, type Storage } from "./cache.ts";
import { identityResponse } from "./identity.ts";
import { catalogLifetime, loadPoolCatalog, searchLifetime, searchPools } from "./pool-catalog.ts";
import {
  candles, coinCandles, emptyRisk, emptySky, includeTokens, isAddress, largeBuy, MarketClient, networkPath, poolRows, riskInfo, UpstreamError,
  type Building, type Candle, type Env, type MarketSource, type Risk, type Snapshot,
} from "./market.ts";

type Limit = (address: string, endpoint: "city" | "details") => Promise<boolean>;
type Chart = { ohlcv: Candle[]; ohlcvSource: "pool" | "coin" | "unavailable"; ohlcvProvider: MarketSource | null };
type PoolCandles = { ohlcv: Candle[]; ohlcvProvider: MarketSource };
type SourcedRisk = Risk & { riskSource: MarketSource | null };
type SourcedTrade = Pick<Building, "largeBuyUsd" | "largeBuyAt"> & { largeBuySource: MarketSource | null };
const emptyTrade: SourcedTrade = { largeBuyUsd: null, largeBuyAt: null, largeBuySource: null };
const cityLifetime = 90;
const cityStaleLifetime = 6 * 60 * 60;
const metadataLifetime = 30 * 60;
const metadataStaleLifetime = 24 * 60 * 60;
const attribution = "Data by CoinGecko";

export function createHandler(env: Env, storage?: Storage, limit?: Limit, fetcher = fetch) {
  const cache = new DataCache(storage);
  const market = new MarketClient(env, fetcher);
  const cityKey = `v1:${market.mode}:city`;

  async function loadCity(): Promise<Snapshot> {
    const [trending, discovery, filtered, sky] = await Promise.all([
      market.onchain(`${networkPath}/trending_pools`, includeTokens).catch(() => undefined),
      market.onchain(`${networkPath}/new_pools`, includeTokens).catch(() => undefined),
      market.analyst("/onchain/pools/megafilter", {
        ...includeTokens, networks: "solana", reserve_in_usd_min: "15000",
        h24_volume_usd_min: "25000", sort: "h24_volume_usd_desc",
      }),
      cache.get(`v1:${market.mode}:sky`, 300, metadataStaleLifetime, async () => {
        const sky = await market.sky();
        if (sky.source === "unavailable") throw new UpstreamError(503);
        return sky;
      }).then(({ value }) => value).catch(() => emptySky),
    ]);
    const trendingRows = poolRows(trending?.data).map((pool) => ({ ...pool, source: trending?.source }));
    const newRows = poolRows(discovery?.data).map((pool) => ({ ...pool, source: discovery?.source }));
    const filteredRows = poolRows(filtered).map((pool) => ({ ...pool, source: "coingecko" as const }));
    const pools = mergePools(trendingRows, newRows, filteredRows);
    if (pools.length === 0) throw new UpstreamError(503);

    const [risks, trades] = await Promise.all([
      readCityRisk(pools),
      readCityTrades(pools),
    ]);
    const providers = new Set(pools.map((pool) => pool.source));
    const source = providers.size > 1 ? "mixed" : providers.has("coingecko") ? "coingecko" : "geckoterminal";
    return {
      updatedAt: new Date().toISOString(),
      source,
      sky,
      buildings: pools.map((pool) => ({ ...pool, ...risks.get(pool.token), ...trades.get(pool.pool) })),
    };
  }

  async function readCityRisk(pools: Building[]) {
    type RiskRecords = Record<string, { risk: SourcedRisk; refreshedAt: number }>;
    const riskKey = `v2:${market.mode}:risk-batch`;
    const { value } = await cache.get<RiskRecords>(riskKey, cityLifetime, metadataStaleLifetime, async () => {
      const now = Date.now();
      const previous = await cache.peek<RiskRecords>(riskKey) ?? {};
      const addresses = [...new Set(pools.map((pool) => pool.token))];
      const retained = Object.fromEntries(Object.entries(previous)
        .filter(([, entry]) => now - entry.refreshedAt < metadataStaleLifetime * 1_000)
        .sort(([, a], [, b]) => b.refreshedAt - a.refreshedAt)
        .slice(0, 180));
      const budget = market.mode === "geckoterminal" ? 1 : 7;
      const pending = prioritizeMetadata(addresses, retained, now).slice(0, budget);
      const fetched = await mapWithLimit(pending, 3, async (token) => {
        const risk = await getRisk(token).catch(() => undefined);
        return { token, risk };
      });
      for (const { token, risk } of fetched) {
        if (risk) retained[token] = { risk, refreshedAt: now };
      }
      return retained;
    });
    return new Map(Object.entries(value).map(([address, record]) => [address, record.risk]));
  }

  async function readCityTrades(pools: Building[]) {
    const budget = market.mode === "geckoterminal" ? 1 : 3;
    const active = pools.filter((pool) => (pool.buys1h ?? 0) > 0)
      .sort((a, b) => (b.volume24h ?? 0) - (a.volume24h ?? 0)).slice(0, budget);
    const items = await mapWithLimit(active, 2, async (pool) => {
      const key = `v2:${market.mode}:trades:${pool.pool}:${pool.token}`;
      try {
        const result = await cache.get(key, cityLifetime, 300, async () => {
          const { data, source } = await market.onchain(`${networkPath}/pools/${pool.pool}/trades`, {
            trade_volume_in_usd_greater_than: "1000",
          }, true);
          const trade = largeBuy(data, pool.token);
          return { ...trade, largeBuySource: trade.largeBuyUsd === null ? null : source };
        });
        return [pool.pool, result.value] as const;
      } catch {
        return [pool.pool, emptyTrade] as const;
      }
    });
    return new Map(items);
  }

  async function getRisk(address: string): Promise<SourcedRisk> {
    const key = riskCacheKey(address);
    const result = await cache.get(key, metadataLifetime, metadataStaleLifetime, async () => {
      const { data, source } = await market.onchain(`${networkPath}/tokens/${address}/info`, {}, true);
      const risk = riskInfo(data);
      const available = risk.gtScore !== null || risk.mintAuthority !== null || risk.freezeAuthority !== null;
      return { ...risk, riskSource: available ? source : null };
    });
    return result.value;
  }

  async function getPool(address: string, pool?: string): Promise<Building | null> {
    const cachedCity = await cache.peek<Snapshot>(cityKey);
    const cityMatch = cachedCity?.buildings.find((item) => item.token === address && (!pool || item.pool === pool));
    if (cityMatch) return cityMatch;
    return getRemotePool(address, pool);
  }

  async function getRemotePool(address: string, pool?: string): Promise<Building | null> {
    const key = `v1:${market.mode}:pool:${address}:${pool ?? "top"}`;
    const { value } = await cache.get(key, cityLifetime, cityStaleLifetime, async () => {
      const primary = pool ? await market.onchain(`${networkPath}/pools/${pool}`, includeTokens).catch(() => undefined) : undefined;
      const direct = poolRows(primary?.data, address)[0];
      if (direct) return { ...direct, source: primary?.source };
      try {
        const result = await market.onchain(`${networkPath}/tokens/${address}/pools`, includeTokens);
        const match = poolRows(result.data, address).find((item) => !pool || item.pool === pool);
        return match ? { ...match, source: result.source } : null;
      } catch (error) {
        if (error instanceof UpstreamError && error.status === 404) return null;
        throw error;
      }
    });
    return value;
  }

  async function tokenDetail(address: string, pool?: string): Promise<Response> {
    const key = `v1:${market.mode}:detail:${address}:${pool ?? "top"}`;
    const result = await cache.get(key, cityLifetime, cityStaleLifetime, async () => {
      const building = await getPool(address, pool);
      if (!building) return null;
      const [chart, risk] = await Promise.all([
        getChart(building),
        getRisk(address).catch(() => undefined),
      ]);
      return {
        updatedAt: new Date().toISOString(), attribution,
        token: withRisk(building, risk),
        ...chart, ohlcvCurrency: "usd",
      };
    }, (value) => !value || value.ohlcv?.length === 0 || knownProvider(value.ohlcvProvider));
    if (!result.value) return errorJson(404, "No pool was found for this token.");
    return cachedJson({ ...result.value, token: withKnownEnrichment(result.value.token) }, result.stale, 60);
  }

  async function getChart(building: Building): Promise<Chart> {
    const key = `v1:${market.mode}:chart:${building.pool}:${building.token}`;
    const direct = await cache.get<PoolCandles>(key, 300, cityStaleLifetime, async () => {
      const { data, source } = await market.onchain(`${networkPath}/pools/${building.pool}/ohlcv/hour`, {
        currency: "usd", limit: "24", token: building.token, include_empty_intervals: "true",
      });
      const result = candles(data);
      if (result.length === 0) throw new UpstreamError(503);
      return { ohlcv: result, ohlcvProvider: source };
    }, (value) => knownProvider(value?.ohlcvProvider)).then(({ value }) => value).catch(() => undefined);
    if (direct) return { ...direct, ohlcvSource: "pool" };
    if (building.coingeckoId) {
      const coinId = building.coingeckoId;
      const fallback = await cache.get(`v1:${market.mode}:coin-chart:${coinId}`, 900, cityStaleLifetime, async () => {
        const result = coinCandles(await market.coinOhlc(coinId));
        if (result.length === 0) throw new UpstreamError(503);
        return result;
      }).then(({ value }) => value).catch(() => undefined);
      if (fallback) return { ohlcv: fallback, ohlcvSource: "coin", ohlcvProvider: "coingecko" };
    }
    return { ohlcv: [], ohlcvSource: "unavailable", ohlcvProvider: null };
  }

  async function district(addresses: string[]): Promise<Response> {
    const cachedCity = await cache.peek<Snapshot>(cityKey);
    const results = await mapWithLimit(addresses, 3, async (address) => {
      try {
        const pool = cachedCity?.buildings.find((item) => item.token === address) ?? await getRemotePool(address);
        if (!pool) return { pool: null, failed: false };
        const risk = await cache.peek<SourcedRisk>(riskCacheKey(address));
        return { pool: withKnownEnrichment(withRisk(pool, risk)), failed: false };
      } catch {
        return { pool: null, failed: true };
      }
    });
    const buildings = results.flatMap(({ pool }) => pool ? [pool] : []);
    if (buildings.length === 0 && results.some(({ failed }) => failed)) throw new UpstreamError(503);
    return json({ updatedAt: new Date().toISOString(), buildings, attribution }, 200, { "Cache-Control": "private, max-age=30" });
  }

  return async function handle(request: Request, address?: string): Promise<Response> {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return errorJson(405, "Use GET or HEAD.", { Allow: "GET, HEAD" });
    }
    const url = new URL(request.url);
    try {
      const response = await route(url, address);
      return request.method === "HEAD" ? new Response(null, { status: response.status, headers: response.headers }) : response;
    } catch (error) {
      const wait = error instanceof UpstreamError ? error.retryAfter ?? 30 : 30;
      return errorJson(503, "Market data is temporarily unavailable.", { "Retry-After": String(wait) });
    }
  };

  async function route(url: URL, address?: string): Promise<Response> {
    const path = url.pathname;
    if (path === "/health") return json({ ok: true });
    const identity = identityResponse(path);
    if (identity) return identity;
    const isCatalog = path === "/pools";
    const isDetails = path === "/district" || path.startsWith("/token/");
    if (path !== "/city" && !isCatalog && !isDetails) return errorJson(404, "Endpoint not found.");
    const rawQuery = isCatalog ? url.searchParams.get("query") : null;
    const query = rawQuery?.trim();
    if (rawQuery && (rawQuery.length > 80 || /[\u0000-\u001f\u007f]/.test(rawQuery) || (query && query.length < 2))) {
      return errorJson(400, "Enter a pool, token name, or address between 2 and 80 characters.");
    }
    if (limit && address && !await limit(address, isDetails || query ? "details" : "city")) {
      return errorJson(429, "Please wait before requesting more market data.", { "Retry-After": "60" });
    }
    if (path === "/city") {
      const snapshot = await cache.get(cityKey, cityLifetime, cityStaleLifetime, loadCity);
      return cachedJson({
        ...snapshot.value, buildings: snapshot.value.buildings.map(withKnownEnrichment), attribution,
      }, snapshot.stale, cityLifetime);
    }
    if (isCatalog) {
      const key = query
        ? `v1:${market.mode}:search:${isAddress(query) ? `address:${query}` : `text:${query.toLowerCase()}`}`
        : `v1:${market.mode}:catalog`;
      const ttl = query ? searchLifetime : catalogLifetime;
      const snapshot = await cache.get(key, ttl, cityStaleLifetime,
        () => query ? searchPools(market, query) : loadPoolCatalog(market));
      return cachedJson({ ...snapshot.value, attribution }, snapshot.stale, ttl);
    }
    if (path === "/district") {
      const tokens = url.searchParams.get("tokens")?.split(",").filter(Boolean) ?? [];
      if (tokens.length > 12 || tokens.some((token) => !isAddress(token))) {
        return errorJson(400, "Provide up to twelve Solana token addresses.");
      }
      return district([...new Set(tokens)]);
    }
    const token = path.slice("/token/".length);
    const pool = url.searchParams.get("pool") ?? undefined;
    if (!isAddress(token) || (pool !== undefined && !isAddress(pool))) {
      return errorJson(400, "Provide valid Solana token and pool addresses.");
    }
    return tokenDetail(token, pool);
  }

  function riskCacheKey(address: string) {
    return `v2:${market.mode}:risk:${address}`;
  }
}

function withRisk(pool: Building, risk?: SourcedRisk): Building {
  if (!risk?.riskSource) return pool;
  // Keep complementary fields only when both records name the same provider.
  if (pool.riskSource !== risk.riskSource) return { ...pool, ...risk };
  return {
    ...pool,
    gtScore: risk.gtScore ?? pool.gtScore,
    mintAuthority: risk.mintAuthority ?? pool.mintAuthority,
    freezeAuthority: risk.freezeAuthority ?? pool.freezeAuthority,
  };
}

function withKnownEnrichment(pool: Building): Building {
  return {
    ...pool,
    ...(pool.riskSource ? {} : { ...emptyRisk, riskSource: null }),
    ...(pool.largeBuySource ? {} : emptyTrade),
  };
}

function knownProvider(source: unknown): source is MarketSource {
  return source === "coingecko" || source === "geckoterminal";
}

function mergePools(trending: Building[], discovery: Building[], filtered: Building[]): Building[] {
  const pools = new Map<string, Building>();
  const groups = [trending.slice(0, 20), discovery.slice(0, 12), filtered.slice(0, 8), trending, discovery, filtered];
  for (const group of groups) {
    for (const pool of group) {
      if (!pools.has(pool.pool)) pools.set(pool.pool, pool);
      if (pools.size === 40) return [...pools.values()];
    }
  }
  return [...pools.values()];
}

function prioritizeMetadata<T extends { refreshedAt: number }>(addresses: string[], previous: Record<string, T>, now: number) {
  return addresses.filter((address) => now - (previous[address]?.refreshedAt ?? 0) >= metadataLifetime * 1_000);
}

async function mapWithLimit<Input, Output>(
  items: Input[], concurrency: number, operation: (item: Input) => Promise<Output>,
): Promise<Output[]> {
  const result: Output[] = [];
  for (let start = 0; start < items.length; start += concurrency) {
    result.push(...await Promise.all(items.slice(start, start + concurrency).map(operation)));
  }
  return result;
}

function cachedJson(value: unknown, stale: boolean, seconds: number): Response {
  return json(value, 200, {
    "Cache-Control": `public, max-age=${stale ? 15 : seconds}`,
    "X-Pulse-Cache": stale ? "stale" : "fresh",
  });
}

function errorJson(status: number, error: string, headers: Record<string, string> = {}): Response {
  return json({ error }, status, { "Cache-Control": "no-store", ...headers });
}

function json(value: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return Response.json(value, { status, headers: { "X-Content-Type-Options": "nosniff", ...headers } });
}
