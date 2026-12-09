import {
  emptySky, includeTokens, isAddress, networkPath, poolRows, UpstreamError,
  type Building, type MarketClient, type MarketSource, type Snapshot,
} from "./market.ts";

export const catalogLifetime = 180;
export const searchLifetime = 120;

const pageSize = 20;
const catalogPages = [
  { path: `${networkPath}/pools`, page: 1 },
  { path: `${networkPath}/pools`, page: 2 },
  { path: `${networkPath}/pools`, page: 3 },
  { path: `${networkPath}/new_pools`, page: 1 },
  { path: `${networkPath}/new_pools`, page: 2 },
  { path: `${networkPath}/trending_pools`, page: 1 },
];

export async function loadPoolCatalog(market: MarketClient): Promise<Snapshot> {
  const pages = await Promise.allSettled(catalogPages.map(({ path, page }) => market.onchain(path, {
    ...includeTokens, page: String(page),
  })));
  const buildings = uniquePools(pages.flatMap((result) => result.status === "fulfilled"
    ? withProvider(poolRows(result.value.data), result.value.source).slice(0, pageSize)
    : []));
  const source = buildings[0]?.source;
  if (!source) {
    const failure = pages.find((page) => page.status === "rejected");
    throw failure?.reason ?? new UpstreamError(503);
  }
  return snapshot(buildings, source);
}

export async function searchPools(market: MarketClient, query: string): Promise<Snapshot> {
  const parameters = { ...includeTokens, network: "solana", query };
  const first = await market.onchain("/onchain/search/pools", { ...parameters, page: "1" });
  const firstRows = poolRows(first.data).slice(0, pageSize);
  const second = firstRows.length === pageSize
    ? await market.onchain("/onchain/search/pools", { ...parameters, page: "2" }).catch(() => undefined)
    : undefined;
  const address = isAddress(query) ? query : undefined;
  const results = [first, second].flatMap((page) => {
    if (!page) return [];
    const rows = poolRows(page.data).slice(0, pageSize);
    // When a mint is on the quote side, open that mint's detail for the matched pool.
    const matching = address
      ? [...rows.filter((pool) => pool.pool === address), ...poolRows(page.data, address).slice(0, pageSize)]
      : rows;
    return withProvider(matching, page.source);
  });
  return snapshot(uniquePools(results).slice(0, pageSize * 2), first.source);
}

function withProvider(buildings: Building[], source: MarketSource): Building[] {
  return buildings.map((building) => ({ ...building, source }));
}

function uniquePools(buildings: Building[]): Building[] {
  const seen = new Set<string>();
  return buildings.filter(({ pool }) => {
    if (seen.has(pool)) return false;
    seen.add(pool);
    return true;
  });
}

function snapshot(buildings: Building[], source: MarketSource): Snapshot {
  const providers = new Set(buildings.map((building) => building.source));
  return {
    updatedAt: new Date().toISOString(),
    source: providers.size > 1 ? "mixed" : buildings[0]?.source ?? source,
    sky: emptySky,
    buildings,
  };
}
