// Keeps the iPhone fortress working without a connection. The Android file is never cached.
const CACHE = "hisn-3";
const skies = ["night", "fajr", "day", "maghrib"].flatMap(s => [0, 1, 2, 3, 4, 5].map(l => `img/${s}${l}.webp`));
const files = ["app/", "app/verses.js", "app/manifest.webmanifest", "style.css", "img/icon.png",
  "fonts/alexandria.woff2", "fonts/alexandria_bold.woff2", "fonts/amiri_quran.woff2",
  ...[0, 1, 2, 3, 4, 5].map(i => `img/view${i}.webp`), ...skies];
self.addEventListener("install", e => e.waitUntil(caches.open(CACHE).then(c => c.addAll(files)).then(() => self.skipWaiting())));
self.addEventListener("activate", e => e.waitUntil(caches.keys().then(k => Promise.all(k.filter(n => n !== CACHE).map(n => caches.delete(n))))));
self.addEventListener("fetch", e => {
  if (e.request.method !== "GET") return;
  e.respondWith(caches.match(e.request).then(hit => hit || fetch(e.request)));
});
