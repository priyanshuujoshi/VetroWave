// Theme toggle (persisted)
const root = document.documentElement;
const toggleBtn = document.getElementById("theme-toggle");
const themeIcon = document.getElementById("theme-icon");

function applyTheme(t) {
  root.setAttribute("data-theme", t);
  if (themeIcon) themeIcon.textContent = t === "light" ? "☀" : "☾";
  try { localStorage.setItem("vw-site-theme", t); } catch {}
}
try {
  const saved = localStorage.getItem("vw-site-theme");
  if (saved === "light" || saved === "dark") applyTheme(saved);
} catch {}

toggleBtn?.addEventListener("click", () => {
  applyTheme(root.getAttribute("data-theme") === "light" ? "dark" : "light");
});

// Scroll reveal animations
const observer = new IntersectionObserver(
  (entries) => {
    for (const entry of entries) {
      if (entry.isIntersecting) {
        entry.target.classList.add("in");
        observer.unobserve(entry.target);
      }
    }
  },
  { threshold: 0.12 }
);
document.querySelectorAll(".reveal").forEach((el) => observer.observe(el));

// Live Listening Now stats
async function refreshPresence() {
  try {
    const res = await fetch("https://vetrowave-presence.pages.dev/api/stats/live?format=json", { cache: "no-store" });
    if (!res.ok) return;
    const d = await res.json();
    const total = Number(d.total ?? 0);
    const android = Number(d.android ?? 0);
    const pc = Number(d.pc ?? 0);
    document.getElementById("live-total").textContent = String(total);
    document.getElementById("live-android").textContent = String(android);
    document.getElementById("live-pc").textContent = String(pc);
    document.getElementById("live-label").textContent = total === 1 ? "person listening now" : "people listening now";
    document.getElementById("nav-live-count").textContent = `${total} live`;
  } catch {}
}
refreshPresence();
setInterval(refreshPresence, 30000);

// Live GitHub total downloads (Android + Windows)
async function sumRepoDownloads(repo) {
  const res = await fetch(`https://api.github.com/repos/priyanshuujoshi/${repo}/releases?per_page=100`);
  if (!res.ok) return 0;
  const releases = await res.json();
  let sum = 0;
  for (const rel of releases) {
    for (const asset of rel.assets || []) {
      sum += Number(asset.download_count || 0);
    }
  }
  return sum;
}

async function refreshDownloads() {
  try {
    const [androidDl, pcDl] = await Promise.all([
      sumRepoDownloads("VetroWave"),
      sumRepoDownloads("VetroWave-Desktop"),
    ]);
    const total = androidDl + pcDl;
    const fmt = (n) => n.toLocaleString("en-US");
    const elTotal = document.getElementById("dl-total");
    const elSplit = document.getElementById("dl-split");
    if (elTotal) elTotal.textContent = fmt(total);
    if (elSplit) elSplit.textContent = `Downloads · Android ${fmt(androidDl)} · PC ${fmt(pcDl)}`;
  } catch {}
}
refreshDownloads();

// Smooth crossfade screenshot galleries
function wireGallery(tabsId, imgId) {
  const wrap = document.getElementById(tabsId);
  const img = document.getElementById(imgId);
  if (!wrap || !img) return;
  wrap.querySelectorAll(".tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      const src = btn.getAttribute("data-img");
      const cap = btn.getAttribute("data-caption") || "";
      if (!src || img.getAttribute("src") === src) return;
      wrap.querySelectorAll(".tab").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      img.classList.add("swapping");
      const preload = new Image();
      preload.onload = () => {
        img.setAttribute("src", src);
        img.setAttribute("data-lightbox", cap);
        img.setAttribute("alt", cap);
        requestAnimationFrame(() => img.classList.remove("swapping"));
      };
      preload.onerror = () => {
        img.classList.remove("swapping");
      };
      preload.src = src;
    });
  });
}
wireGallery("mobile-tabs", "mobile-preview");
wireGallery("desktop-tabs", "desktop-preview");
wireGallery("theme-tabs", "theme-preview");

// Lightbox
const lightbox = document.getElementById("lightbox");
const lbImg = document.getElementById("lightbox-img");
const lbCap = document.getElementById("lightbox-cap");
const lbClose = document.getElementById("lightbox-close");

document.addEventListener("click", (e) => {
  const target = e.target;
  if (!(target instanceof HTMLImageElement)) return;
  const cap = target.getAttribute("data-lightbox");
  if (!cap) return;
  lbImg.src = target.currentSrc || target.src;
  lbCap.textContent = cap;
  lightbox.hidden = false;
});
lbClose?.addEventListener("click", () => { lightbox.hidden = true; });
lightbox?.addEventListener("click", (e) => { if (e.target === lightbox) lightbox.hidden = true; });
document.addEventListener("keydown", (e) => { if (e.key === "Escape" && !lightbox.hidden) lightbox.hidden = true; });

// Copy UPI ID button
const copyUpiBtn = document.getElementById("copy-upi");
const copyUpiLabel = document.getElementById("copy-upi-label");
copyUpiBtn?.addEventListener("click", async () => {
  const upi = copyUpiBtn.getAttribute("data-upi") || "";
  if (!upi) return;
  try {
    await navigator.clipboard.writeText(upi);
    if (copyUpiLabel) copyUpiLabel.textContent = "Copied ✓";
    setTimeout(() => { if (copyUpiLabel) copyUpiLabel.textContent = "Copy UPI ID"; }, 2000);
  } catch {}
});
