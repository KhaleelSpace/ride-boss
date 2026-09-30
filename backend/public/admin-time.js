(function (root) {
  const ADMIN_TIME_ZONE = 'Asia/Kolkata';

  function parseAdminDate(value) {
    if (value === null || value === undefined || value === '') return null;
    const date = value instanceof Date ? value : new Date(value);
    return Number.isNaN(date.getTime()) ? null : date;
  }

  function part(parts, type) {
    return parts.find((item) => item.type === type)?.value || '';
  }

  function formatAdminDate(value) {
    const date = parseAdminDate(value);
    if (!date) return '—';

    const parts = new Intl.DateTimeFormat('en-US', {
      timeZone: ADMIN_TIME_ZONE,
      day: '2-digit',
      month: 'short',
      year: 'numeric',
    }).formatToParts(date);

    return `${part(parts, 'day')} ${part(parts, 'month')} ${part(parts, 'year')}`;
  }

  function formatAdminDateTime(value) {
    const date = parseAdminDate(value);
    if (!date) return '—';

    const timeParts = new Intl.DateTimeFormat('en-US', {
      timeZone: ADMIN_TIME_ZONE,
      hour: 'numeric',
      minute: '2-digit',
      hour12: true,
    }).formatToParts(date);

    const hour = part(timeParts, 'hour');
    const minute = part(timeParts, 'minute');
    const dayPeriod = part(timeParts, 'dayPeriod').toUpperCase();

    return `${formatAdminDate(date)}, ${hour}:${minute} ${dayPeriod} IST`;
  }

  function formatRemainingMembership(seconds) {
    if (seconds === null || seconds === undefined || !Number.isFinite(Number(seconds))) return '—';
    const safe = Math.max(0, Math.floor(Number(seconds)));
    if (safe <= 0) return 'Expired';

    const days = Math.floor(safe / 86400);
    const hours = Math.floor((safe % 86400) / 3600);
    const minutes = Math.floor((safe % 3600) / 60);

    if (days > 0) {
      return hours > 0 ? `${days} ${days === 1 ? 'Day' : 'Days'} ${hours} ${hours === 1 ? 'Hour' : 'Hours'}` : `${days} ${days === 1 ? 'Day' : 'Days'}`;
    }
    if (hours > 0) {
      return minutes > 0 ? `${hours} ${hours === 1 ? 'Hour' : 'Hours'} ${minutes} ${minutes === 1 ? 'Minute' : 'Minutes'}` : `${hours} ${hours === 1 ? 'Hour' : 'Hours'}`;
    }
    return `${Math.max(1, minutes)} ${minutes === 1 ? 'Minute' : 'Minutes'}`;
  }

  const api = {
    ADMIN_TIME_ZONE,
    formatAdminDate,
    formatAdminDateTime,
    formatRemainingMembership,
  };

  root.RideBossAdminTime = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
