export function escapeHtml(value) {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function hours(value) {
  return `${Number(value).toFixed(1)}h`;
}

export function points(value) {
  return Number(value).toFixed(2);
}
