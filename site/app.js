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

// Live GitHub total downloads + direct asset download lists (Android + Windows)
function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "";
  const mb = bytes / (1024 * 1024);
  return mb >= 100 ? `${mb.toFixed(0)} MB` : `${mb.toFixed(1)} MB`;
}

function describeAsset(name, platform) {
  const low = name.toLowerCase();
  if (platform === "android") {
    if (low.includes("arm64")) return { label: "ARM64 APK", badge: "Recommended" };
    if (low.includes("universal")) return { label: "Universal APK", badge: "All Phones" };
    if (low.includes("armeabi") || low.includes("armv7")) return { label: "ARMv7 32-bit APK", badge: "" };
    if (low.includes("x86_64")) return { label: "x86_64 APK", badge: "Emulator / PC" };
    if (low.includes("x86")) return { label: "x86 APK", badge: "" };
    return { label: "Android APK", badge: "" };
  }
  if (low.endsWith(".msi")) return { label: "MSI Installer", badge: "Recommended" };
  if (low.includes("setup") && low.endsWith(".exe")) return { label: "Setup Installer (.exe)", badge: "Easy" };
  if (low.endsWith(".exe")) return { label: "Windows Executable (.exe)", badge: "" };
  if (low.includes("portable") || low.endsWith(".zip")) return { label: "Portable ZIP", badge: "No Install" };
  return { label: name, badge: "" };
}

function renderAssetList(containerId, verId, heroVerId, releases, platform, fallbackUrl) {
  const box = document.getElementById(containerId);
  if (!box) return;
  const latest = Array.isArray(releases)
    ? releases.find((r) => !r.draft && Array.isArray(r.assets) && r.assets.length > 0) || releases[0]
    : null;
  if (!latest) {
    box.innerHTML = `<div class="dl-loading"><a class="dl-more" href="${fallbackUrl}" target="_blank" rel="noopener">Open GitHub Releases →</a></div>`;
    return;
  }
  const tag = latest.tag_name || "Latest";
  const verEl = document.getElementById(verId);
  if (verEl) verEl.textContent = tag;
  const heroEl = document.getElementById(heroVerId);
  if (heroEl) heroEl.textContent = tag;

  const allowedExt = platform === "android" ? [".apk"] : [".msi", ".exe", ".zip"];
  const assets = (latest.assets || []).filter((a) => {
    const low = String(a.name || "").toLowerCase();
    return allowedExt.some((ext) => low.endsWith(ext)) && !low.includes("source");
  });

  if (assets.length === 0) {
    box.innerHTML = `<div class="dl-loading"><a class="dl-more" href="${latest.html_url || fallbackUrl}" target="_blank" rel="noopener">View files on GitHub →</a></div>`;
    return;
  }

  assets.sort((a, b) => {
    const score = (x) => {
      const n = String(x.name || "").toLowerCase();
      if (platform === "android") {
        if (n.includes("arm64")) return 0;
        if (n.includes("universal")) return 1;
        if (n.includes("armeabi") || n.includes("armv7")) return 2;
        if (n.includes("x86_64")) return 3;
        return 4;
      }
      if (n.endsWith(".msi")) return 0;
      if (n.includes("setup") && n.endsWith(".exe")) return 1;
      if (n.endsWith(".zip")) return 2;
      return 3;
    };
    return score(a) - score(b);
  });

  box.innerHTML = assets
    .map((a) => {
      const meta = describeAsset(a.name, platform);
      const size = formatBytes(a.size);
      const dls = Number(a.download_count || 0).toLocaleString("en-US");
      const subParts = [a.name, size, `${dls} dl`].filter(Boolean).join(" · ");
      const badgeHtml = meta.badge ? `<span class="dl-pill">${meta.badge}</span>` : "";
      return `<div class="dl-row">
        <div class="dl-row-info">
          <div class="dl-row-title">${meta.label}${badgeHtml}</div>
          <div class="dl-row-sub" title="${a.name}">${subParts}</div>
        </div>
        <a class="dl-btn" href="${a.browser_download_url}" download="${a.name}">
          <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12"/><path d="m7 10 5 5 5-5"/><path d="M5 21h14"/></svg>
          <span>Download</span>
        </a>
      </div>`;
    })
    .join("");
}

async function fetchRepoReleases(repo) {
  const res = await fetch(`https://api.github.com/repos/priyanshuujoshi/${repo}/releases?per_page=100`);
  if (!res.ok) return [];
  return res.json();
}

function sumReleases(releases) {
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
    const [androidRels, pcRels] = await Promise.all([
      fetchRepoReleases("VetroWave"),
      fetchRepoReleases("VetroWave-Desktop"),
    ]);
    const androidDl = sumReleases(androidRels);
    const pcDl = sumReleases(pcRels);
    const total = androidDl + pcDl;
    const fmt = (n) => n.toLocaleString("en-US");
    const elTotal = document.getElementById("dl-total");
    const elSplit = document.getElementById("dl-split");
    if (elTotal) elTotal.textContent = fmt(total);
    if (elSplit) elSplit.textContent = `Downloads · Android ${fmt(androidDl)} · PC ${fmt(pcDl)}`;

    renderAssetList("android-assets", "android-ver", "hero-android-ver", androidRels, "android", "https://github.com/priyanshuujoshi/VetroWave/releases");
    renderAssetList("pc-assets", "pc-ver", "hero-pc-ver", pcRels, "pc", "https://github.com/priyanshuujoshi/VetroWave-Desktop/releases");
  } catch {
    renderAssetList("android-assets", "android-ver", "hero-android-ver", [], "android", "https://github.com/priyanshuujoshi/VetroWave/releases");
    renderAssetList("pc-assets", "pc-ver", "hero-pc-ver", [], "pc", "https://github.com/priyanshuujoshi/VetroWave-Desktop/releases");
  }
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

// Thank You Download Modal
const dlModal = document.getElementById("dl-modal");
const dlModalClose = document.getElementById("dl-modal-close");
const dlModalSupport = document.getElementById("dl-modal-support");

function openDlModal() {
  if (!dlModal) return;
  dlModal.hidden = false;
}
function closeDlModal() {
  if (!dlModal) return;
  dlModal.hidden = true;
}

document.addEventListener("click", (e) => {
  const target = e.target;
  if (!(target instanceof Element)) return;
  const dlLink = target.closest(".dl-btn");
  if (!dlLink) return;
  // Let the browser start downloading normally before presenting the popup.
  setTimeout(openDlModal, 180);
});
dlModalClose?.addEventListener("click", closeDlModal);
dlModalSupport?.addEventListener("click", closeDlModal);
dlModal?.addEventListener("click", (e) => {
  if (e.target === dlModal) closeDlModal();
});
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape" && dlModal && !dlModal.hidden) closeDlModal();
});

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
