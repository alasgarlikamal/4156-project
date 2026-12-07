export const DEFAULT_BASE_URL = 'http://localhost:8080';
export const DEFAULT_PROFILE = 'default';

const PROFILE_PATTERN = /^[A-Za-z0-9_-]{1,40}$/;
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/**
 * Returns a random version 4 UUID. crypto.randomUUID only exists in secure
 * contexts (https or localhost), so plain-http LAN access needs this fallback.
 */
export function randomUuid(cryptoImpl = globalThis.crypto) {
  if (typeof cryptoImpl.randomUUID === 'function') {
    return cryptoImpl.randomUUID();
  }
  const bytes = cryptoImpl.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export function storageKey(profile, name) {
  return `perihelion.${profile}.${name}`;
}

/** Returns the URL without trailing slashes, or throws if it is not http(s). */
export function normalizeBaseUrl(value) {
  const trimmed = String(value ?? '').trim().replace(/\/+$/, '');
  let url;
  try {
    url = new URL(trimmed);
  } catch {
    throw new Error(`Invalid service URL: ${value}`);
  }
  if (url.protocol !== 'http:' && url.protocol !== 'https:') {
    throw new Error(`Service URL must start with http:// or https://: ${value}`);
  }
  return trimmed;
}

/**
 * Resolves this browser instance's settings.
 *
 * Service URL: ?api= (also saved), then the saved value, then the default.
 * Profile: ?profile=, so one browser can run several instances side by side.
 * Instance id: a UUID created on first use and kept in localStorage.
 */
export function loadConfig({ search = '', storage, randomUUID = randomUuid }) {
  const params = new URLSearchParams(search);
  const requested = params.get('profile');
  const profile = requested && PROFILE_PATTERN.test(requested) ? requested : DEFAULT_PROFILE;

  let baseUrl = DEFAULT_BASE_URL;
  const fromQuery = params.get('api');
  const saved = storage.getItem(storageKey(profile, 'baseUrl'));
  if (fromQuery) {
    baseUrl = normalizeBaseUrl(fromQuery);
    storage.setItem(storageKey(profile, 'baseUrl'), baseUrl);
  } else if (saved) {
    try {
      baseUrl = normalizeBaseUrl(saved);
    } catch {
      storage.removeItem(storageKey(profile, 'baseUrl'));
    }
  }

  let instanceId = storage.getItem(storageKey(profile, 'instanceId'));
  if (!instanceId || !UUID_PATTERN.test(instanceId)) {
    instanceId = randomUUID();
    storage.setItem(storageKey(profile, 'instanceId'), instanceId);
  }
  return { baseUrl, profile, instanceId: instanceId.toLowerCase() };
}

export function saveBaseUrl(storage, profile, value) {
  const baseUrl = normalizeBaseUrl(value);
  storage.setItem(storageKey(profile, 'baseUrl'), baseUrl);
  return baseUrl;
}
