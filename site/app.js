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

// Interactive screenshot galleries
function wireGallery(tabsId, imgId) {
  const wrap = document.getElementById(tabsId);
  const img = document.getElementById(imgId);
  if (!wrap || !img) return;
  wrap.querySelectorAll(".tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      wrap.querySelectorAll(".tab").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      const src = btn.getAttribute("data-img");
      const cap = btn.getAttribute("data-caption") || "";
      if (src) img.setAttribute("src", src);
      img.setAttribute("data-lightbox", cap);
      img.setAttribute("alt", cap);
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
lightbox?.addEventListener("click", (e) => {
  if (e.target === lightbox) lightbox.hidden = true;
});
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && !lightbox.hidden) lightbox.hidden = true;
});
