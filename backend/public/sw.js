// Ride Boss Admin PWA Service Worker
const CACHE_NAME = 'rb-admin-v2.14-three-plan-catalog';
const STATIC_ASSETS = [
  '/admin',
  '/admin-time.js?v=20260930-ist-membership',
  '/admin-plan-recovery.js?v=20261102-live-plans',
  '/admin.js?v=20261118-three-plan-catalog',
  '/manifest.json',
  '/icon.svg',
  '/admin-brand-icon.jpg',
  '/admin-icon-192-v2.jpg',
  '/admin-icon-512-v2.jpg',
  '/admin-icon-192-v3.svg',
  '/admin-icon-512-v3.svg',
  'https://cdn.tailwindcss.com',
  'https://unpkg.com/react@18/umd/react.production.min.js',
  'https://unpkg.com/react-dom@18/umd/react-dom.production.min.js',
  'https://unpkg.com/@babel/standalone/babel.min.js',
  'https://unpkg.com/lucide@latest'
];

self.addEventListener('install', (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return cache.addAll(STATIC_ASSETS).catch((err) => {
        console.warn('SW cache add error:', err);
      });
    })
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) => {
      return Promise.all(
        keys.map((key) => {
          if (key !== CACHE_NAME) {
            return caches.delete(key);
          }
        })
      );
    }).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);

  // Do not cache API endpoints (/api/v1/) — always fetch fresh
  if (url.pathname.startsWith('/api/')) {
    return;
  }

  // Network-First for HTML navigation /admin
  if (event.request.mode === 'navigate' || url.pathname.startsWith('/admin')) {
    event.respondWith(
      fetch(event.request)
        .then((response) => {
          if (response && response.status === 200) {
            const responseClone = response.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, responseClone));
          }
          return response;
        })
        .catch(() => caches.match('/admin').then((res) => res || caches.match('/')))
    );
    return;
  }

  // Stale-While-Revalidate for static script / style / icon assets
  event.respondWith(
    caches.match(event.request).then((cachedResponse) => {
      const fetchPromise = fetch(event.request)
        .then((networkResponse) => {
          if (networkResponse && networkResponse.status === 200) {
            const responseClone = networkResponse.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, responseClone));
          }
          return networkResponse;
        })
        .catch(() => cachedResponse);

      return cachedResponse || fetchPromise;
    })
  );
});
