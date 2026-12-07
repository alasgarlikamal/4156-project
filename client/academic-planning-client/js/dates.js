// Calendar days are ISO strings ("2026-11-02"). Arithmetic is done in UTC so
// it never shifts across daylight-saving changes; deadlines are instants that
// are converted to a day in the given (or browser) time zone.

const DAY_MS = 24 * 60 * 60 * 1000;

function pad(value) {
  return String(value).padStart(2, '0');
}

export function toIsoDate(date) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function todayIso() {
  return toIsoDate(new Date());
}

function toUtcMs(iso) {
  const [year, month, day] = iso.split('-').map(Number);
  return Date.UTC(year, month - 1, day);
}

function fromUtcMs(ms) {
  const date = new Date(ms);
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`;
}

export function isIsoDate(value) {
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)
    && fromUtcMs(toUtcMs(value)) === value;
}

export function addDays(iso, days) {
  return fromUtcMs(toUtcMs(iso) + days * DAY_MS);
}

export function daysBetween(from, to) {
  return Math.round((toUtcMs(to) - toUtcMs(from)) / DAY_MS);
}

export function weekStart(iso) {
  const weekday = new Date(toUtcMs(iso)).getUTCDay();
  return addDays(iso, -((weekday + 6) % 7));
}

export function weekdayName(iso) {
  return ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'][new Date(toUtcMs(iso)).getUTCDay()];
}

function parts(instant, timeZone) {
  const formatter = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  });
  const values = {};
  for (const part of formatter.formatToParts(new Date(instant))) {
    values[part.type] = part.value;
  }
  return values;
}

export function localDateOf(instant, timeZone) {
  const p = parts(instant, timeZone);
  return `${p.year}-${p.month}-${p.day}`;
}

export function formatDateTime(instant, timeZone) {
  if (!instant) {
    return 'never';
  }
  const p = parts(instant, timeZone);
  return `${p.year}-${p.month}-${p.day} ${p.hour}:${p.minute}`;
}

/** Converts a day and "HH:MM" in the browser's zone to an ISO instant. */
export function localToInstant(iso, time) {
  return new Date(`${iso}T${time}:00`).toISOString();
}
