export type Env = {
  COINGECKO_API_KEY?: string;
  COINGECKO_DEMO_API_KEY?: string;
};

export type MarketSource = "coingecko" | "geckoterminal";
type ProviderName = "pro" | "demo" | "geckoterminal" | "public-global";
type JsonObject = Record<string, unknown>;

export interface Risk {
  gtScore: number | null;
  mintAuthority: boolean | null;
  freezeAuthority: boolean | null;
}

export interface Building extends Risk {
  source?: MarketSource;
  riskSource?: MarketSource | null;
  largeBuySource?: MarketSource | null;
  id: string;
  pool: string;
  token: string;
  symbol: string;
  name: string;
  coingeckoId: string | null;
  volume1h?: number | null;
  volume24h: number | null;
  liquidityUsd: number | null;
  priceUsd: number | null;
  priceChange24h: number | null;
  buys1h: number | null;
  sells1h: number | null;
  isNew: boolean;
  ageHours: number | null;
  poolCreatedAt: string | null;
  largeBuyUsd: number | null;
  largeBuyAt: string | null;
}

export interface Sky {
  fearGreed: number | null;
  mood: "fear" | "neutral" | "greed";
  source: "fear-greed" | "market-change" | "unavailable";
  marketChange24h: number | null;
}

export interface Snapshot {
  updatedAt: string;
  source: MarketSource | "mixed";
  sky: Sky;
  buildings: Building[];
}

export type Candle = [number, number, number, number, number, number | null];

export const networkPath = "/onchain/networks/solana";
export const includeTokens = { include: "base_token,quote_token" };
export const emptyRisk: Risk = { gtScore: null, mintAuthority: null, freezeAuthority: null };
export const emptySky: Sky = { fearGreed: null, mood: "neutral", source: "unavailable", marketChange24h: null };

const base58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
const dayHours = 24;
const hourMillis = 3_600_000;
const defaultTimeout = 5_000;

export function isAddress(value: string): boolean {
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(value)) return false;
  let decoded = 0n;
  for (const character of value) decoded = decoded * 58n + BigInt(base58.indexOf(character));
  const leadingZeros = value.match(/^1*/)?.[0].length ?? 0;
  const bytes = decoded ? Math.ceil(decoded.toString(16).length / 2) : 0;
  return leadingZeros + bytes === 32;
}

export class UpstreamError extends Error {
  readonly status: number;
  readonly retryAfter?: number;

  constructor(status: number, retryAfter?: number) {
    super("The market data provider is unavailable.");
    this.status = status;
    this.retryAfter = retryAfter;
  }
}

interface Provider {
  name: ProviderName;
  base: string;
  auth?: [string, string];
}

const geckoterminal: Provider = { name: "geckoterminal", base: "https://api.geckoterminal.com/api/v2" };
const publicGlobal: Provider = { name: "public-global", base: "https://api.coingecko.com/api/v3" };

export class MarketClient {
  readonly mode: ProviderName;
  private readonly pro?: Provider;
  private readonly demo?: Provider;
  private readonly blockedUntil = new Map<ProviderName, number>();
  private readonly deniedUntil = new Map<string, number>();
  private readonly fetcher: typeof fetch;

  constructor(env: Env, fetcher: typeof fetch) {
    this.fetcher = fetcher;
    const proKey = env.COINGECKO_API_KEY?.trim();
    const demoKey = env.COINGECKO_DEMO_API_KEY?.trim();
    if (proKey) {
      this.pro = { name: "pro", base: "https://pro-api.coingecko.com/api/v3", auth: ["x-cg-pro-api-key", proKey] };
    }
    if (demoKey) {
      this.demo = { name: "demo", base: "https://api.coingecko.com/api/v3", auth: ["x-cg-demo-api-key", demoKey] };
    }
    this.mode = this.pro?.name ?? this.demo?.name ?? geckoterminal.name;
  }

  async onchain(path: string, parameters: Record<string, string> = {}, optional = false) {
    const providers = [this.pro, this.demo, geckoterminal].filter((provider): provider is Provider => !!provider);
    const result = await this.fetchFirst(optional ? providers.slice(0, 1) : providers, path, parameters, optional);
    const source: MarketSource = result.provider === "geckoterminal" ? "geckoterminal" : "coingecko";
    return { data: result.data, source };
  }

  async analyst(path: string, parameters: Record<string, string>): Promise<unknown> {
    if (!this.pro) return undefined;
    if ((this.deniedUntil.get(path) ?? 0) > Date.now()) return undefined;
    try {
      return (await this.fetchFirst([this.pro], path, parameters, true)).data;
    } catch (error) {
      if (error instanceof UpstreamError && [400, 401, 403, 404].includes(error.status)) {
        this.deniedUntil.set(path, Date.now() + hourMillis);
      }
      return undefined;
    }
  }

  async sky(): Promise<Sky> {
    const global = await this.global("/global", {}).catch(() => undefined);
    const data = object(object(global?.data).data);
    const change = numeric(data.market_cap_change_percentage_24h_usd);
    const currentIndex = validIndex(object(data.fear_and_greed_index).value);
    if (currentIndex !== null) return indexSky(currentIndex, change);

    const historical = await this.analyst("/global/fear_and_greed_chart", { days: "1" });
    const points = array(object(historical).fear_and_greed).filter(Array.isArray);
    points.sort((a, b) => (numeric(b[0]) ?? 0) - (numeric(a[0]) ?? 0));
    const previousIndex = validIndex(points[0]?.[1]);
    if (previousIndex !== null) return indexSky(previousIndex, change);
    if (change === null) return emptySky;
    return { fearGreed: null, marketChange24h: change, source: "market-change", mood: change <= -1.5 ? "fear" : change >= 1.5 ? "greed" : "neutral" };
  }

  async coinOhlc(coinId: string): Promise<unknown> {
    return (await this.global(`/coins/${coinId}/ohlc`, { vs_currency: "usd", days: "1" })).data;
  }

  private async global(path: string, parameters: Record<string, string>) {
    const providers = [this.pro, this.demo, publicGlobal].filter((provider): provider is Provider => !!provider);
    return this.fetchFirst(providers, path, parameters, false);
  }

  private async fetchFirst(
    providers: Provider[],
    path: string,
    parameters: Record<string, string>,
    optional: boolean,
  ): Promise<{ data: unknown; provider: ProviderName }> {
    let failure = new UpstreamError(503);
    for (const provider of providers) {
      const remaining = (this.blockedUntil.get(provider.name) ?? 0) - Date.now();
      if (remaining > 0) {
        failure = new UpstreamError(429, Math.ceil(remaining / 1000));
        continue;
      }
      try {
        const data = await this.get(provider, path, parameters, optional ? 2_800 : defaultTimeout);
        return { data, provider: provider.name };
      } catch (error) {
        failure = error instanceof UpstreamError ? error : new UpstreamError(503);
        if (failure.status === 429) {
          this.blockedUntil.set(provider.name, Date.now() + (failure.retryAfter ?? 25) * 1000);
        }
        if (failure.status === 404 && !optional) throw failure;
      }
    }
    throw failure;
  }

  private async get(provider: Provider, path: string, parameters: Record<string, string>, timeout: number): Promise<unknown> {
    const endpoint = provider.name === "geckoterminal" ? path.replace(/^\/onchain/, "") : path;
    const url = new URL(provider.base + endpoint);
    for (const [name, value] of Object.entries(parameters)) url.searchParams.set(name, value);
    const headers = new Headers({ Accept: "application/json" });
    if (provider.auth) headers.set(...provider.auth);
    const fetcher = this.fetcher;
    const response = await fetcher(url, { headers, signal: AbortSignal.timeout(timeout), redirect: "error" });
    if (!response.ok) {
      const retry = retryAfter(response.headers.get("Retry-After"));
      await response.body?.cancel().catch(() => undefined);
      throw new UpstreamError(response.status, retry);
    }
    return response.json();
  }
}

export function poolRows(value: unknown, requestedToken?: string): Building[] {
  const root = object(value);
  const included = new Map<string, JsonObject>();
  for (const entry of array(root.included)) {
    const item = object(entry);
    if (typeof item.id === "string") included.set(item.id, object(item.attributes));
  }

  const rows = Array.isArray(root.data) ? root.data : root.data ? [root.data] : [];
  return rows.flatMap((value) => {
    const pool = object(value);
    const attrs = object(pool.attributes);
    const relationships = object(pool.relationships);
    const baseId = relationshipId(relationships.base_token);
    const quoteId = relationshipId(relationships.quote_token);
    if (!baseId.startsWith("solana_")) return [];
    const base = baseId.replace(/^solana_/, "");
    const quote = quoteId.replace(/^solana_/, "");
    const address = label(attrs.address, 44);
    if (!isAddress(address) || !isAddress(base)) return [];
    if (requestedToken && requestedToken !== base && requestedToken !== quote) return [];

    const useQuote = requestedToken === quote;
    const token = useQuote ? quote : base;
    const info = included.get(useQuote ? quoteId : baseId) ?? {};
    const poolSymbol = label(attrs.name, 64).split(" / ")[useQuote ? 1 : 0] ?? "";
    const symbol = label(info.symbol, 24) || poolSymbol.slice(0, 24) || token.slice(0, 6);
    const coinId = label(info.coingecko_coin_id, 100);
    const createdAt = timestamp(attrs.pool_created_at);
    const ageHours = createdAt === null ? null : Math.max(0, (Date.now() - Date.parse(createdAt)) / hourMillis);
    const transactions = object(object(attrs.transactions).h1);
    const volume = object(attrs.volume_usd);
    return [{
      id: address,
      pool: address,
      token,
      symbol,
      name: label(info.name, 70) || symbol,
      coingeckoId: /^[a-z0-9-]+$/.test(coinId) ? coinId : null,
      volume1h: nonnegative(volume.h1),
      volume24h: nonnegative(volume.h24),
      liquidityUsd: nonnegative(attrs.reserve_in_usd),
      priceUsd: nonnegative(useQuote ? attrs.quote_token_price_usd : attrs.base_token_price_usd),
      priceChange24h: useQuote ? null : numeric(object(attrs.price_change_percentage).h24),
      buys1h: nonnegative(useQuote ? transactions.sells : transactions.buys),
      sells1h: nonnegative(useQuote ? transactions.buys : transactions.sells),
      poolCreatedAt: createdAt,
      ageHours,
      isNew: ageHours !== null && ageHours <= 2 * dayHours,
      largeBuyUsd: null,
      largeBuyAt: null,
      ...emptyRisk,
    }];
  });
}

export function riskInfo(value: unknown): Risk {
  const attrs = attributes(value);
  return {
    gtScore: validIndex(attrs.gt_score),
    mintAuthority: authority(attrs.mint_authority),
    freezeAuthority: authority(attrs.freeze_authority),
  };
}

export function candles(value: unknown): Candle[] {
  const rows = array(attributes(value).ohlcv_list);
  return rows.flatMap((row) => {
    if (!Array.isArray(row) || row.length !== 6) return [];
    const numbers = row.map(numeric);
    return numbers.every((n) => n !== null && n >= 0) ? [numbers as Candle] : [];
  }).sort((a, b) => a[0] - b[0]);
}

export function coinCandles(value: unknown): Candle[] {
  const points = array(value).flatMap((row) => {
    if (!Array.isArray(row) || row.length !== 5) return [];
    const numbers = row.map(numeric);
    return numbers.every((n) => n !== null && n > 0) ? [numbers as number[]] : [];
  }).sort((a, b) => a[0] - b[0]);
  const hours = new Map<number, { count: number; candle: Candle }>();
  for (const [closedAt, open, high, low, close] of points) {
    const hourEnd = Math.ceil(closedAt / hourMillis) * hourMillis;
    const current = hours.get(hourEnd);
    if (!current) {
      hours.set(hourEnd, { count: 1, candle: [hourEnd / 1_000, open, high, low, close, null] });
      continue;
    }
    current.candle[2] = Math.max(current.candle[2], high);
    current.candle[3] = Math.min(current.candle[3], low);
    current.candle[4] = close;
    current.count++;
  }
  return [...hours.values()].flatMap(({ count, candle }) => count >= 2 ? [candle] : []).slice(-24);
}

export function largeBuy(value: unknown, token: string): Pick<Building, "largeBuyUsd" | "largeBuyAt"> {
  const lookback = Date.now() - 15 * 60_000;
  let selected: Pick<Building, "largeBuyUsd" | "largeBuyAt"> = { largeBuyUsd: null, largeBuyAt: null };
  for (const entry of array(object(value).data)) {
    const trade = object(object(entry).attributes);
    if (trade.to_token_address !== token || trade.is_anomalous === true) continue;
    const at = timestamp(trade.block_timestamp);
    const volume = numeric(trade.volume_in_usd);
    if (at && Date.parse(at) >= lookback && volume !== null && volume >= 1_000 && volume > (selected.largeBuyUsd ?? 0)) {
      selected = { largeBuyUsd: volume, largeBuyAt: at };
    }
  }
  return selected;
}

function indexSky(index: number, change: number | null): Sky {
  return { fearGreed: index, marketChange24h: change, source: "fear-greed", mood: index <= 45 ? "fear" : index >= 56 ? "greed" : "neutral" };
}

function object(value: unknown): JsonObject {
  return value !== null && typeof value === "object" && !Array.isArray(value) ? value as JsonObject : {};
}

function array(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

function attributes(value: unknown): JsonObject {
  return object(object(object(value).data).attributes);
}

function relationshipId(value: unknown): string {
  return label(object(object(value).data).id, 64);
}

function label(value: unknown, limit: number): string {
  return typeof value === "string" ? value.replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, limit) : "";
}

function numeric(value: unknown): number | null {
  const number = typeof value === "string" && value.trim() !== "" ? Number(value) : value;
  return typeof number === "number" && Number.isFinite(number) ? number : null;
}

function nonnegative(value: unknown): number | null {
  const number = numeric(value);
  return number !== null && number >= 0 ? number : null;
}

function timestamp(value: unknown): string | null {
  return typeof value === "string" && Number.isFinite(Date.parse(value)) ? new Date(value).toISOString() : null;
}

function validIndex(value: unknown): number | null {
  const number = numeric(value);
  return number !== null && number >= 0 && number <= 100 ? number : null;
}

function authority(value: unknown): boolean | null {
  if (value === "yes" || value === true) return true;
  if (value === "no" || value === false) return false;
  return null;
}

function retryAfter(value: string | null): number | undefined {
  if (!value) return undefined;
  const seconds = /^\d+$/.test(value) ? Number(value) : Math.ceil((Date.parse(value) - Date.now()) / 1_000);
  return Number.isFinite(seconds) ? Math.min(300, Math.max(1, seconds)) : undefined;
}
