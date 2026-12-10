export interface StoredEntry {
  value: unknown;
  freshUntil: number;
  expiresAt: number;
}

export interface Storage {
  read(key: string): Promise<StoredEntry | undefined>;
  write(key: string, entry: StoredEntry): Promise<void>;
}

interface Hit<T> {
  value: T;
  stale: boolean;
}

export class DataCache {
  private readonly entries = new Map<string, StoredEntry>();
  private readonly inFlight = new Map<string, Promise<StoredEntry>>();
  private readonly retryAt = new Map<string, number>();

  private readonly storage?: Storage;

  constructor(storage?: Storage) {
    this.storage = storage;
  }

  async get<T>(
    key: string, freshSeconds: number, keepSeconds: number, load: () => Promise<T>,
    accept?: (value: T) => boolean,
  ): Promise<Hit<T>> {
    const cached = await this.lookup(key);
    const entry = cached && (!accept || accept(cached.value as T)) ? cached : undefined;
    if (entry && (entry.freshUntil > Date.now() || (this.retryAt.get(key) ?? 0) > Date.now())) {
      return { value: entry.value as T, stale: entry.freshUntil <= Date.now() };
    }

    let pending = this.inFlight.get(key);
    if (!pending) {
      pending = this.load(key, freshSeconds, keepSeconds, load);
      this.inFlight.set(key, pending);
    }
    try {
      const fresh = await pending;
      return { value: fresh.value as T, stale: false };
    } catch (error) {
      if (!entry || entry.expiresAt <= Date.now()) throw error;
      this.retryAt.set(key, Date.now() + 30_000);
      return { value: entry.value as T, stale: true };
    } finally {
      if (this.inFlight.get(key) === pending) this.inFlight.delete(key);
    }
  }

  async peek<T>(key: string): Promise<T | undefined> {
    return (await this.lookup(key))?.value as T | undefined;
  }

  private async lookup(key: string): Promise<StoredEntry | undefined> {
    const memory = this.entries.get(key);
    if (memory && memory.expiresAt > Date.now()) return memory;
    this.entries.delete(key);
    this.retryAt.delete(key);
    const stored = await this.storage?.read(key).catch(() => undefined);
    if (stored && stored.expiresAt > Date.now()) {
      this.storeInMemory(key, stored);
      return stored;
    }
  }

  private async load<T>(key: string, freshSeconds: number, keepSeconds: number, loader: () => Promise<T>) {
    const value = await loader();
    const now = Date.now();
    const entry = { value, freshUntil: now + freshSeconds * 1000, expiresAt: now + keepSeconds * 1000 };
    this.storeInMemory(key, entry);
    this.retryAt.delete(key);
    await this.storage?.write(key, entry).catch(() => undefined);
    return entry;
  }

  private storeInMemory(key: string, entry: StoredEntry) {
    if (this.entries.size >= 768 && !this.entries.has(key)) {
      const oldest = this.entries.keys().next().value!;
      this.entries.delete(oldest);
      this.retryAt.delete(oldest);
    }
    this.entries.set(key, entry);
  }
}
