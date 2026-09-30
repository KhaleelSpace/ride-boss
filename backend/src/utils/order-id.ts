export const DISPLAY_ORDER_ID_SUFFIX_LENGTH = 8;

export function formatDisplayOrderId(orderId: string | null | undefined): string {
  const raw = (orderId || '').trim();
  if (!raw) return '—';

  const match = raw.match(/([A-Za-z0-9]{8})$/);
  if (!match) return raw;

  return `RB-${match[1].toUpperCase()}`;
}

export function extractShortOrderSuffix(search: string | null | undefined): string | null {
  const value = (search || '').trim();
  if (!value) return null;

  const prefixed = value.match(/^RB-([A-Za-z0-9]{8})$/i);
  if (prefixed) return prefixed[1].toUpperCase();

  const bare = value.match(/^([A-Za-z0-9]{8})$/i);
  return bare ? bare[1].toUpperCase() : null;
}
