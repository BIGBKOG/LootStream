(() => {
  const state = {
    view: "home",
    filter: "ALL",
    search: "",
    selectedShowKey: null,
    selectedSeason: null,
    host: null,
    items: [],
    activeVideo: null,
    videoQueue: [],
    activeTrack: null,
    audioQueue: [],
    activeDetailItem: null,
    activeMetaItem: null,
    metaTab: "search",
    browseCurrentPath: "",
    browseParentPath: null,
    progressTimer: null,
  };

  const viewEl = document.getElementById("view-container");
  const searchInput = document.getElementById("search-input");
  const toastEl = document.getElementById("toast");
  const btnUpdatesTop = document.getElementById("btn-updates-top");
  const updateBanner = document.getElementById("update-banner");
  const updateBannerTitle = document.getElementById("update-banner-title");
  const updateBannerSub = document.getElementById("update-banner-sub");
  const updateBannerInstall = document.getElementById("update-banner-install");
  const updateBannerNotes = document.getElementById("update-banner-notes");
  const updateBannerDismiss = document.getElementById("update-banner-dismiss");

  // Video elements
  const theaterModal = document.getElementById("theater-modal");
  const videoEl = document.getElementById("video-player");
  const theaterTitle = document.getElementById("theater-title");
  const theaterSubtitle = document.getElementById("theater-subtitle");
  const theaterFavBtn = document.getElementById("theater-fav-btn");
  const theaterWatchedBtn = document.getElementById("theater-watched-btn");
  const theaterSpeed = document.getElementById("theater-speed");
  const theaterFitBtn = document.getElementById("theater-fit-btn");
  const theaterSyncStatus = document.getElementById("theater-sync-status");

  // Audio elements
  const musicDock = document.getElementById("music-dock");
  const audioEl = document.getElementById("audio-player");
  const musicDockTitle = document.getElementById("music-dock-title");
  const musicDockSub = document.getElementById("music-dock-sub");
  const musicPlayPause = document.getElementById("music-play-pause");
  const musicSeek = document.getElementById("music-seek");
  const musicTimeCur = document.getElementById("music-time-cur");
  const musicTimeDur = document.getElementById("music-time-dur");
  const musicVolume = document.getElementById("music-volume");

  // Folder modal
  const folderModal = document.getElementById("folder-modal");
  const folderManualInput = document.getElementById("folder-manual-input");
  const dirCurrentLabel = document.getElementById("dir-current-label");
  const dirListEl = document.getElementById("dir-list");

  // Detail modal
  const detailModal = document.getElementById("detail-modal");
  const detailBackdropImg = document.getElementById("detail-backdrop-img");
  const detailPosterImg = document.getElementById("detail-poster-img");
  const detailPosterFallback = document.getElementById("detail-poster-fallback");
  const detailBadges = document.getElementById("detail-badges");
  const detailTitle = document.getElementById("detail-title");
  const detailMetaLine = document.getElementById("detail-meta-line");
  const detailDirector = document.getElementById("detail-director");
  const detailPlayBtn = document.getElementById("detail-play-btn");
  const detailFavBtn = document.getElementById("detail-fav-btn");
  const detailWatchedBtn = document.getElementById("detail-watched-btn");
  const detailFixMatchBtn = document.getElementById("detail-fix-match-btn");
  const detailAutoPickBtn = document.getElementById("detail-auto-pick-btn");
  const detailGenres = document.getElementById("detail-genres");
  const detailOverview = document.getElementById("detail-overview");
  const detailCastSection = document.getElementById("detail-cast-section");
  const detailCast = document.getElementById("detail-cast");
  const detailFootnote = document.getElementById("detail-footnote");

  // Fix Match / Edit Metadata modal
  const metadataModal = document.getElementById("metadata-modal");
  const metaModalSubtitle = document.getElementById("meta-modal-subtitle");
  const metaTabSearchBtn = document.getElementById("meta-tab-search-btn");
  const metaTabManualBtn = document.getElementById("meta-tab-manual-btn");
  const metaPaneSearch = document.getElementById("meta-pane-search");
  const metaPaneManual = document.getElementById("meta-pane-manual");
  const metaSearchTitle = document.getElementById("meta-search-title");
  const metaSearchYear = document.getElementById("meta-search-year");
  const metaSearchType = document.getElementById("meta-search-type");
  const metaSearchImdb = document.getElementById("meta-search-imdb");
  const metaSearchStatus = document.getElementById("meta-search-status");
  const metaCandidateList = document.getElementById("meta-candidate-list");
  const metaEditTitle = document.getElementById("meta-edit-title");
  const metaEditYear = document.getElementById("meta-edit-year");
  const metaEditType = document.getElementById("meta-edit-type");
  const metaEditPoster = document.getElementById("meta-edit-poster");
  const metaEditDirector = document.getElementById("meta-edit-director");
  const metaEditRating = document.getElementById("meta-edit-rating");
  const metaEditGenres = document.getElementById("meta-edit-genres");
  const metaEditCast = document.getElementById("meta-edit-cast");
  const metaEditOverview = document.getElementById("meta-edit-overview");

  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.remove("hidden");
    clearTimeout(toastEl._timer);
    toastEl._timer = setTimeout(() => toastEl.classList.add("hidden"), 2900);
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function formatDuration(ms) {
    if (!ms || ms <= 0) return "";
    const sec = Math.floor(ms / 1000);
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    if (h > 0) return `${h}h ${String(m).padStart(2, "0")}m`;
    if (m > 0) return `${m}m ${String(s).padStart(2, "0")}s`;
    return `${s}s`;
  }

  function formatClock(seconds) {
    const sec = Math.max(0, Math.floor(seconds || 0));
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  }

  function formatSize(bytes) {
    if (!bytes || bytes <= 0) return "";
    const mb = bytes / (1024 * 1024);
    const gb = mb / 1024;
    return gb >= 1 ? `${gb.toFixed(2)} GB` : `${Math.round(mb)} MB`;
  }

  function isGenericOverview(text) {
    if (!text) return true;
    const t = text.trim();
    return !t || t.startsWith("Hosted from ") || t.startsWith("Streamed directly from ");
  }

  function cleanQueryTitle(item) {
    let raw = item.mediaType === "EPISODE" && item.seriesName ? item.seriesName : (item.originalTitle || item.title || "");
    raw = raw.replace(/[\s._-]*(?:S\d{1,2}\s*E\d{1,3}|\d{1,2}x\d{1,3})\b.*$/i, " ");
    raw = raw.replace(/[._]+/g, " ");
    raw = raw.replace(/\b(2160p|1080p|720p|480p|4k|uhd|bluray|blu-ray|web-dl|webdl|webrip|hdtv|x264|x265|hevc|av1)\b.*$/i, " ");
    raw = raw.replace(/\[[^\]]*\]|\([^)]*\)/g, " ");
    return raw.replace(/\s+/g, " ").trim() || item.title || "";
  }

  // Standard ISO/IEC 18004 Byte-mode QR Code Generator (ECC Level M, Versions 1-9)
  const QR_SPEC_M = [
    null,
    { size: 21, dataCw: 16, eccPerBlock: 10, g1Blocks: 1, g1Data: 16, g2Blocks: 0, g2Data: 0, align: [] },
    { size: 25, dataCw: 28, eccPerBlock: 16, g1Blocks: 1, g1Data: 28, g2Blocks: 0, g2Data: 0, align: [6, 18] },
    { size: 29, dataCw: 44, eccPerBlock: 26, g1Blocks: 1, g1Data: 44, g2Blocks: 0, g2Data: 0, align: [6, 22] },
    { size: 33, dataCw: 64, eccPerBlock: 18, g1Blocks: 2, g1Data: 32, g2Blocks: 0, g2Data: 0, align: [6, 26] },
    { size: 37, dataCw: 86, eccPerBlock: 24, g1Blocks: 2, g1Data: 43, g2Blocks: 0, g2Data: 0, align: [6, 30] },
    { size: 41, dataCw: 108, eccPerBlock: 16, g1Blocks: 4, g1Data: 27, g2Blocks: 0, g2Data: 0, align: [6, 34] },
    { size: 45, dataCw: 124, eccPerBlock: 18, g1Blocks: 4, g1Data: 31, g2Blocks: 0, g2Data: 0, align: [6, 22, 38] },
    { size: 49, dataCw: 154, eccPerBlock: 22, g1Blocks: 2, g1Data: 38, g2Blocks: 2, g2Data: 39, align: [6, 24, 42] },
    { size: 53, dataCw: 182, eccPerBlock: 22, g1Blocks: 3, g1Data: 36, g2Blocks: 2, g2Data: 37, align: [6, 26, 46] },
  ];

  const GF_EXP = new Uint8Array(512);
  const GF_LOG = new Uint8Array(256);
  (() => {
    let x = 1;
    for (let i = 0; i < 255; i++) {
      GF_EXP[i] = x;
      GF_LOG[x] = i;
      x <<= 1;
      if (x & 0x100) x ^= 0x11d;
    }
    for (let i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
  })();

  function gfMul(a, b) {
    return a === 0 || b === 0 ? 0 : GF_EXP[GF_LOG[a] + GF_LOG[b]];
  }

  function rsGenerator(deg) {
    let poly = [1];
    for (let i = 0; i < deg; i++) {
      const next = new Array(poly.length + 1).fill(0);
      const factor = GF_EXP[i];
      for (let j = 0; j < poly.length; j++) {
        next[j] ^= poly[j];
        next[j + 1] ^= gfMul(poly[j], factor);
      }
      poly = next;
    }
    return poly;
  }

  function rsRemainder(data, eccLen) {
    const gen = rsGenerator(eccLen);
    const res = data.concat(new Array(eccLen).fill(0));
    for (let i = 0; i < data.length; i++) {
      const coef = res[i];
      if (coef !== 0) {
        for (let j = 0; j < gen.length; j++) {
          res[i + j] ^= gfMul(gen[j], coef);
        }
      }
    }
    return res.slice(data.length);
  }

  function buildQrMatrix(text) {
    const bytes = Array.from(new TextEncoder().encode(text || ""));
    let ver = 1;
    while (ver < QR_SPEC_M.length && bytes.length + 2 > QR_SPEC_M[ver].dataCw) ver++;
    if (ver >= QR_SPEC_M.length) ver = QR_SPEC_M.length - 1;
    const spec = QR_SPEC_M[ver];
    const maxBytes = spec.dataCw - 2;
    const payload = bytes.slice(0, maxBytes);

    const bits = [];
    const pushBits = (val, len) => {
      for (let i = len - 1; i >= 0; i--) bits.push((val >> i) & 1);
    };
    pushBits(0b0100, 4);
    pushBits(payload.length, 8);
    payload.forEach((b) => pushBits(b, 8));
    const capBits = spec.dataCw * 8;
    pushBits(0, Math.min(4, capBits - bits.length));
    while (bits.length % 8 !== 0) bits.push(0);
    const dataCw = [];
    for (let i = 0; i < bits.length; i += 8) {
      let v = 0;
      for (let j = 0; j < 8; j++) v = (v << 1) | bits[i + j];
      dataCw.push(v);
    }
    const pads = [0xec, 0x11];
    let pi = 0;
    while (dataCw.length < spec.dataCw) {
      dataCw.push(pads[pi % 2]);
      pi++;
    }

    const blocks = [];
    const eccBlocks = [];
    let offset = 0;
    for (let b = 0; b < spec.g1Blocks; b++) {
      const slice = dataCw.slice(offset, offset + spec.g1Data);
      offset += spec.g1Data;
      blocks.push(slice);
      eccBlocks.push(rsRemainder(slice, spec.eccPerBlock));
    }
    for (let b = 0; b < spec.g2Blocks; b++) {
      const slice = dataCw.slice(offset, offset + spec.g2Data);
      offset += spec.g2Data;
      blocks.push(slice);
      eccBlocks.push(rsRemainder(slice, spec.eccPerBlock));
    }

    const interleaved = [];
    const maxDataLen = Math.max(spec.g1Data, spec.g2Data);
    for (let i = 0; i < maxDataLen; i++) {
      for (const bl of blocks) if (i < bl.length) interleaved.push(bl[i]);
    }
    for (let i = 0; i < spec.eccPerBlock; i++) {
      for (const eb of eccBlocks) if (i < eb.length) interleaved.push(eb[i]);
    }

    const N = spec.size;
    const mod = Array.from({ length: N }, () => new Array(N).fill(false));
    const isFunc = Array.from({ length: N }, () => new Array(N).fill(false));
    const setFn = (r, c, val) => {
      if (r >= 0 && r < N && c >= 0 && c < N) {
        mod[r][c] = !!val;
        isFunc[r][c] = true;
      }
    };

    const drawFinder = (top, left) => {
      for (let dr = -1; dr <= 7; dr++) {
        for (let dc = -1; dc <= 7; dc++) {
          const r = top + dr;
          const c = left + dc;
          if (r < 0 || r >= N || c < 0 || c >= N) continue;
          const on =
            dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6 &&
            (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
          setFn(r, c, on);
        }
      }
    };
    drawFinder(0, 0);
    drawFinder(0, N - 7);
    drawFinder(N - 7, 0);

    for (let i = 8; i < N - 8; i++) {
      setFn(6, i, i % 2 === 0);
      setFn(i, 6, i % 2 === 0);
    }

    for (const r0 of spec.align) {
      for (const c0 of spec.align) {
        if (isFunc[r0][c0]) continue;
        for (let dr = -2; dr <= 2; dr++) {
          for (let dc = -2; dc <= 2; dc++) {
            setFn(r0 + dr, c0 + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1);
          }
        }
      }
    }

    for (let i = 0; i < 9; i++) {
      if (i !== 6) {
        isFunc[8][i] = true;
        isFunc[i][8] = true;
      }
    }
    for (let i = 0; i < 8; i++) {
      isFunc[8][N - 1 - i] = true;
      isFunc[N - 1 - i][8] = true;
    }
    setFn(N - 8, 8, true);

    if (ver >= 7) {
      let rem = ver;
      for (let i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >> 11) * 0x1f25);
      const verBits = (ver << 12) | rem;
      for (let i = 0; i < 18; i++) {
        const bit = ((verBits >> i) & 1) === 1;
        const a = Math.floor(i / 3);
        const b = (N - 11) + (i % 3);
        setFn(a, b, bit);
        setFn(b, a, bit);
      }
    }

    const codeBits = [];
    for (const cw of interleaved) {
      for (let b = 7; b >= 0; b--) codeBits.push(((cw >> b) & 1) === 1);
    }
    let bitIdx = 0;
    for (let right = N - 1; right >= 1; right -= 2) {
      if (right === 6) right = 5;
      for (let vert = 0; vert < N; vert++) {
        for (let j = 0; j < 2; j++) {
          const c = right - j;
          const upward = ((right + 1) & 2) === 0;
          const r = upward ? N - 1 - vert : vert;
          if (!isFunc[r][c] && bitIdx < codeBits.length) {
            mod[r][c] = codeBits[bitIdx++];
          }
        }
      }
    }

    const maskPreds = [
      (r, c) => (r + c) % 2 === 0,
      (r, c) => r % 2 === 0,
      (r, c) => c % 3 === 0,
      (r, c) => (r + c) % 3 === 0,
      (r, c) => (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0,
      (r, c) => ((r * c) % 2) + ((r * c) % 3) === 0,
      (r, c) => (((r * c) % 2) + ((r * c) % 3)) % 2 === 0,
      (r, c) => (((r + c) % 2) + ((r * c) % 3)) % 2 === 0,
    ];

    const applyMaskAndFormat = (maskId) => {
      const m = mod.map((row) => row.slice());
      const pred = maskPreds[maskId];
      for (let r = 0; r < N; r++) {
        for (let c = 0; c < N; c++) {
          if (!isFunc[r][c] && pred(r, c)) m[r][c] = !m[r][c];
        }
      }
      const data5 = (0b00 << 3) | maskId;
      let rem = data5;
      for (let i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
      const fmt = ((data5 << 10) | rem) ^ 0x5412;
      for (let i = 0; i < 6; i++) m[8][i] = ((fmt >> (14 - i)) & 1) === 1;
      m[8][7] = ((fmt >> 8) & 1) === 1;
      m[8][8] = ((fmt >> 7) & 1) === 1;
      m[7][8] = ((fmt >> 6) & 1) === 1;
      for (let i = 0; i < 6; i++) m[i][8] = ((fmt >> i) & 1) === 1;
      for (let i = 0; i < 8; i++) m[8][N - 1 - i] = ((fmt >> i) & 1) === 1;
      for (let i = 8; i < 15; i++) m[N - 15 + i][8] = ((fmt >> i) & 1) === 1;
      return m;
    };

    const scorePenalty = (m) => {
      let pen = 0;
      for (let r = 0; r < N; r++) {
        let run = 1;
        for (let c = 1; c < N; c++) {
          if (m[r][c] === m[r][c - 1]) run++;
          else { if (run >= 5) pen += run - 2; run = 1; }
        }
        if (run >= 5) pen += run - 2;
      }
      for (let c = 0; c < N; c++) {
        let run = 1;
        for (let r = 1; r < N; r++) {
          if (m[r][c] === m[r - 1][c]) run++;
          else { if (run >= 5) pen += run - 2; run = 1; }
        }
        if (run >= 5) pen += run - 2;
      }
      for (let r = 0; r < N - 1; r++) {
        for (let c = 0; c < N - 1; c++) {
          if (m[r][c] === m[r][c + 1] && m[r][c] === m[r + 1][c] && m[r][c] === m[r + 1][c + 1]) pen += 3;
        }
      }
      return pen;
    };

    let best = applyMaskAndFormat(0);
    let bestPen = scorePenalty(best);
    for (let mid = 1; mid < 8; mid++) {
      const cand = applyMaskAndFormat(mid);
      const p = scorePenalty(cand);
      if (p < bestPen) {
        bestPen = p;
        best = cand;
      }
    }
    return best;
  }

  function renderQrSvg(text, pxSize = 132) {
    const matrix = buildQrMatrix(text);
    const n = matrix.length;
    const quiet = 2;
    const total = n + quiet * 2;
    const rects = [];
    for (let r = 0; r < n; r++) {
      for (let c = 0; c < n; c++) {
        if (matrix[r][c]) {
          rects.push(`<rect x="${c + quiet}" y="${r + quiet}" width="1" height="1"/>`);
        }
      }
    }
    return `<svg xmlns="http://www.w3.org/2000/svg" width="${pxSize}" height="${pxSize}" viewBox="0 0 ${total} ${total}" shape-rendering="crispEdges"><rect width="${total}" height="${total}" fill="#ffffff"/><g fill="#090d16">${rects.join("")}</g></svg>`;
  }

  function formatSixDigit(code) {
    const s = String(code || "").replace(/\D/g, "").padStart(6, "0").slice(0, 6);
    return `${s.slice(0, 3)} ${s.slice(3, 6)}`;
  }

  async function refreshQuickCode() {
    try {
      const res = await apiJson("/api/host/quick-code/refresh", { method: "POST", body: "{}" });
      if (state.host) {
        state.host.quickCode = res.quickCode;
        state.host.quickPairUri = res.quickPairUri;
      }
      updateSidebarCounters();
      renderCurrentView();
      showToast(`New Easy Login code: ${res.quickCode}`);
    } catch (_) {
      showToast("Could not refresh code");
    }
  }

  async function apiJson(url, options = {}) {
    const res = await fetch(url, {
      headers: { "Content-Type": "application/json", ...(options.headers || {}) },
      ...options,
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  }

  async function refreshState() {
    try {
      const data = await apiJson("/api/host/state");
      state.host = data;
      state.items = data.items || [];
      updateSidebarCounters();
      renderUpdateBanner();
      renderCurrentView();
      if (state.activeDetailItem) {
        const updated = state.items.find((x) => x.id === state.activeDetailItem.id);
        if (updated) {
          state.activeDetailItem = updated;
          populateDetailModal(updated);
        }
      }
    } catch (err) {
      showToast("Failed to load host state");
    }
  }

  function formatRelativeCheck(epochSec) {
    if (!epochSec) return "Never checked";
    try {
      return new Date(epochSec * 1000).toLocaleString();
    } catch (_) {
      return "Recently";
    }
  }

  function renderUpdateBanner() {
    const upd = state.host && state.host.updateInfo;
    if (btnUpdatesTop) {
      if (upd && upd.updateAvailable) {
        btnUpdatesTop.classList.add("has-update");
        btnUpdatesTop.innerHTML = "&#8679; Update Ready";
      } else {
        btnUpdatesTop.classList.remove("has-update");
        btnUpdatesTop.innerHTML = `&#8679; Updates v${escapeHtml((state.host && state.host.version) || "1.1.0")}`;
      }
    }
    if (!updateBanner) return;
    if (upd && upd.updateAvailable && !upd.dismissed) {
      const label = upd.releaseName || upd.latestTag || "Latest Release";
      updateBannerTitle.textContent = `Update Available: ${label}`;
      updateBannerSub.textContent = upd.assetName
        ? `Ready to install ${upd.assetName} from GitHub Releases.`
        : "A newer version is available on GitHub Releases.";
      if (upd.releaseUrl) updateBannerNotes.href = upd.releaseUrl;
      updateBanner.classList.remove("hidden");
    } else {
      updateBanner.classList.add("hidden");
    }
  }

  async function checkUpdatesNow() {
    try {
      if (btnUpdatesTop) btnUpdatesTop.disabled = true;
      showToast("Checking GitHub Releases...");
      const res = await apiJson("/api/host/updates/check", { method: "POST", body: "{}" });
      if (state.host) state.host.updateInfo = res;
      renderUpdateBanner();
      if (state.view === "host") renderHostView();
      showToast(res.message || (res.updateAvailable ? "Update available!" : "You are up to date"));
    } catch (_) {
      showToast("Could not reach GitHub Releases");
    } finally {
      if (btnUpdatesTop) btnUpdatesTop.disabled = false;
    }
  }

  async function installUpdateNow() {
    const cardInstallBtn = document.getElementById("cfg-install-update-btn");
    const origBannerHtml = updateBannerInstall ? updateBannerInstall.innerHTML : "";
    const origCardHtml = cardInstallBtn ? cardInstallBtn.innerHTML : "";
    try {
      if (updateBannerInstall) {
        updateBannerInstall.disabled = true;
        updateBannerInstall.textContent = "Downloading & Installing...";
      }
      if (cardInstallBtn) {
        cardInstallBtn.disabled = true;
        cardInstallBtn.textContent = "Downloading & Installing...";
      }
      showToast("Downloading & installing update from GitHub...");
      const res = await apiJson("/api/host/updates/install", { method: "POST", body: "{}" });
      showToast(res.message || "Update installed!");
      if (res.restarting) {
        setTimeout(() => location.reload(), 2500);
      } else {
        refreshState();
      }
    } catch (err) {
      showToast("Update installation failed — try View Releases to download manually");
    } finally {
      if (updateBannerInstall) {
        updateBannerInstall.disabled = false;
        updateBannerInstall.innerHTML = origBannerHtml;
      }
      if (cardInstallBtn) {
        cardInstallBtn.disabled = false;
        cardInstallBtn.innerHTML = origCardHtml;
      }
    }
  }

  function matchesCategoryFilter(item) {
    if (state.filter === "FAV") return !!item.isFavorite;
    if (state.filter === "UNWATCHED") return item.watchStatus !== "WATCHED";
    if (state.filter === "UNMATCHED") return !isAudio(item) && (!item.posterUrl || isGenericOverview(item.overview));
    return true;
  }

  function filteredItems(predicate, applyFilter = false) {
    const q = state.search.trim().toLowerCase();
    return state.items.filter((item) => {
      if (predicate && !predicate(item)) return false;
      if (applyFilter && !matchesCategoryFilter(item)) return false;
      if (!q) return true;
      return (
        (item.title || "").toLowerCase().includes(q) ||
        (item.subtitle || "").toLowerCase().includes(q) ||
        (item.seriesName || "").toLowerCase().includes(q) ||
        (item.director || "").toLowerCase().includes(q) ||
        (item.overview || "").toLowerCase().includes(q) ||
        (item.genres || []).some((g) => g.toLowerCase().includes(q)) ||
        (item.cast || []).some((c) => c.toLowerCase().includes(q))
      );
    });
  }

  function isMovieOrVideo(item) {
    return item.mediaType === "MOVIE" || item.mediaType === "VIDEO";
  }

  function isShowOrEpisode(item) {
    return item.mediaType === "SERIES" || item.mediaType === "EPISODE";
  }

  function isGame(item) {
    return item.mediaType === "GAME";
  }

  function isAudio(item) {
    return item.mediaType === "AUDIO";
  }

  function buildShowGroups(episodes) {
    const grouped = new Map();
    episodes.forEach((ep) => {
      const seriesLabel = (ep.seriesName || ep.subtitle || ep.title || "TV Series").trim();
      const key = seriesLabel.toLowerCase();
      if (!grouped.has(key)) {
        grouped.set(key, {
          key,
          title: seriesLabel,
          posterUrl: "",
          backdropUrl: "",
          overview: "",
          genres: [],
          cast: [],
          communityRating: null,
          releaseYear: null,
          imdbId: "",
          items: [],
          seasons: new Map(),
        });
      }
      const g = grouped.get(key);
      g.items.push(ep);
      const sPoster = ep.seriesPosterUrl || ep.posterUrl || "";
      if (!g.posterUrl && sPoster) g.posterUrl = sPoster;
      if (!g.backdropUrl && (ep.backdropUrl || ep.posterUrl)) g.backdropUrl = ep.backdropUrl || ep.posterUrl;
      if (!g.overview && (ep.seriesOverview || (!isGenericOverview(ep.overview) ? ep.overview : ""))) {
        g.overview = ep.seriesOverview || ep.overview;
      }
      if (!g.genres.length && ep.genres && ep.genres.length) g.genres = ep.genres;
      if (!g.cast.length && ep.cast && ep.cast.length) g.cast = ep.cast;
      if (!g.communityRating && ep.communityRating) g.communityRating = ep.communityRating;
      if (!g.releaseYear && ep.releaseYear) g.releaseYear = ep.releaseYear;
      if (!g.imdbId && ep.imdbId) g.imdbId = ep.imdbId;

      const sNum = ep.seasonNumber != null ? Number(ep.seasonNumber) : 1;
      if (!g.seasons.has(sNum)) g.seasons.set(sNum, []);
      g.seasons.get(sNum).push(ep);
    });

    const out = [];
    grouped.forEach((g) => {
      g.items.sort((a, b) => (a.seasonNumber || 0) - (b.seasonNumber || 0) || (a.episodeNumber || 0) - (b.episodeNumber || 0));
      const sortedSeasons = new Map([...g.seasons.entries()].sort((a, b) => a[0] - b[0]));
      sortedSeasons.forEach((list) => {
        list.sort((a, b) => (a.episodeNumber || 0) - (b.episodeNumber || 0) || (a.title || "").localeCompare(b.title || ""));
      });
      g.seasons = sortedSeasons;
      out.push(g);
    });
    return out.sort((a, b) => a.title.localeCompare(b.title));
  }

  function updateSidebarCounters() {
    document.getElementById("count-movies").textContent = state.items.filter(isMovieOrVideo).length;
    const allShowEps = state.items.filter(isShowOrEpisode);
    const showGroups = buildShowGroups(allShowEps);
    document.getElementById("count-shows").textContent = showGroups.length || allShowEps.length;
    document.getElementById("count-music").textContent = state.items.filter(isAudio).length;
    const gamesEl = document.getElementById("count-games");
    if (gamesEl) gamesEl.textContent = state.items.filter(isGame).length;
    const platformLabel = ((state.host && state.host.hostPlatform) || "PC").toUpperCase();
    const subEl = document.getElementById("brand-platform-sub");
    if (subEl) subEl.textContent = `${platformLabel} MEDIA HOST`;
    const lan = (state.host && state.host.lanUrls && state.host.lanUrls[0]) || "http://127.0.0.1:8765";
    document.getElementById("sidebar-lan-url").textContent = lan;
    const qCodeEl = document.getElementById("sidebar-quick-code");
    if (qCodeEl) {
      qCodeEl.textContent = state.host && state.host.quickCode ? formatSixDigit(state.host.quickCode) : "------";
    }
  }

  function buildFilterBar() {
    const wrap = document.createElement("div");
    wrap.className = "filter-pills";
    const tabs = [
      { id: "ALL", label: "All" },
      { id: "UNWATCHED", label: "Unwatched" },
      { id: "FAV", label: "Favorites" },
      { id: "UNMATCHED", label: "Needs Metadata" },
    ];
    tabs.forEach((t) => {
      const btn = document.createElement("button");
      btn.className = `filter-pill ${state.filter === t.id ? "active" : ""}`;
      btn.textContent = t.label;
      btn.addEventListener("click", () => {
        state.filter = t.id;
        renderCurrentView();
      });
      wrap.appendChild(btn);
    });
    return wrap;
  }

  function renderMediaCard(item, queueList) {
    const prog = item.durationMs > 0 && item.playbackPositionMs > 0
      ? Math.min(100, Math.round((item.playbackPositionMs / item.durationMs) * 100))
      : 0;
    const typeIcon = isAudio(item) ? "&#9835;" : isGame(item) ? "&#127918;" : isShowOrEpisode(item) ? "&#128250;" : "&#127909;";
    const genreLabel = (item.genres || []).filter(Boolean).slice(0, 2).join(", ");
    const subParts = [
      item.releaseYear,
      genreLabel || item.subtitle,
      formatDuration(item.durationMs),
    ].filter(Boolean);
    const hasOverview = !isGenericOverview(item.overview);

    const card = document.createElement("div");
    card.className = "media-card";
    card.dataset.mediaType = item.mediaType || "MOVIE";
    card.innerHTML = `
      <div class="card-thumb">
        ${item.posterUrl ? `<img src="${escapeHtml(item.posterUrl)}" alt="${escapeHtml(item.title)}" />` : `<div class="card-thumb-icon">${typeIcon}</div>`}
        <div class="card-thumb-scrim"></div>
        <span class="card-badge-tl">${escapeHtml(item.codecBadge || item.mediaType)}${item.isMetadataManual ? " • EDITED" : ""}</span>
        ${item.watchStatus === "WATCHED" ? `<span class="card-badge-tr">&#10003; WATCHED</span>` : ""}
        ${item.communityRating ? `<span class="card-rating-pill">&#9733; ${Number(item.communityRating).toFixed(1)}</span>` : ""}
        <div class="card-play-overlay">&#9654;</div>
        ${prog > 1 ? `<div class="card-progress-bar"><div class="card-progress-fill" style="width:${prog}%"></div></div>` : ""}
      </div>
      <div class="card-body">
        <div class="card-title" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
        <div class="card-sub">${escapeHtml(subParts.join(" • ") || formatSize(item.fileSizeBytes) || "Media Host")}</div>
        <div class="card-overview-mini">${escapeHtml(hasOverview ? item.overview : (item.director ? `Dir. ${item.director}` : (formatSize(item.fileSizeBytes) || "Tap Info or Fix Match to load details")))}</div>
        <div class="card-actions">
          <button class="btn-primary btn-play">${prog > 2 && item.watchStatus !== "WATCHED" ? "Resume" : "Play"}</button>
          ${!isAudio(item) ? `<button class="icon-square-btn btn-info" title="Movie/Show Details">&#9432;</button>` : ""}
          ${!isAudio(item) ? `<button class="icon-square-btn btn-fix" title="Fix Match / Edit Metadata">&#9998;</button>` : ""}
          <button class="icon-square-btn btn-fav ${item.isFavorite ? "active" : ""}" title="Toggle Favorite">${item.isFavorite ? "&#9829;" : "&#9825;"}</button>
        </div>
      </div>
    `;

    const playFn = () => playMedia(item, queueList);
    card.querySelector(".card-thumb").addEventListener("click", () => {
      if (isAudio(item)) playFn();
      else openDetailModal(item, queueList);
    });
    card.querySelector(".card-title").addEventListener("click", () => {
      if (isAudio(item)) playFn();
      else openDetailModal(item, queueList);
    });
    card.querySelector(".btn-play").addEventListener("click", playFn);
    const infoBtn = card.querySelector(".btn-info");
    if (infoBtn) infoBtn.addEventListener("click", () => openDetailModal(item, queueList));
    const fixBtn = card.querySelector(".btn-fix");
    if (fixBtn) fixBtn.addEventListener("click", () => openMetadataModal(item, "search"));
    card.querySelector(".btn-fav").addEventListener("click", () => toggleFavorite(item));
    return card;
  }

  function renderHomeView() {
    const movies = filteredItems(isMovieOrVideo);
    const shows = filteredItems(isShowOrEpisode);
    const games = filteredItems(isGame);
    const music = filteredItems(isAudio);
    const continueList = filteredItems(
      (i) => i.playbackPositionMs > 5000 && i.watchStatus !== "WATCHED"
    ).sort((a, b) => (b.lastPlayedAt || 0) - (a.lastPlayedAt || 0));
    const recentList = filteredItems().sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0)).slice(0, 12);
    const lanUrl = (state.host && state.host.lanUrls && state.host.lanUrls[0]) || "http://127.0.0.1:8765";
    const quickCode = (state.host && state.host.quickCode) || "000000";
    const pairUri = (state.host && state.host.quickPairUri) || `lootstream://pair?url=${encodeURIComponent(lanUrl)}&code=${quickCode}`;

    viewEl.innerHTML = "";

    const hero = document.createElement("section");
    hero.className = "hero-banner";
    hero.innerHTML = `
      <div>
        <span class="hero-badge">PERSONAL MEDIA CENTER &amp; ANDROID LAN HOST</span>
        <h1 class="hero-title">${escapeHtml((state.host && state.host.serverName) || "LootStream Media Host")}</h1>
        <p class="hero-desc">
          Watch Movies &amp; TV Shows with rich posters, plots, ratings &amp; cast info, fix any mistitled matches in one click, and pair Android over Wi-Fi.
        </p>
        <div class="hero-cta-row">
          <button class="btn-primary btn-pill" id="hero-open-folders">+ Manage Media Folders</button>
          <button class="btn-outline btn-pill" id="hero-enrich-btn">&#10024; Auto-Fetch Metadata</button>
          <button class="btn-outline btn-pill" id="hero-new-code">&#8635; New 6-Digit Code</button>
        </div>
      </div>
      <div class="easy-pair-widget">
        <div class="qr-frame">${renderQrSvg(pairUri, 128)}</div>
        <div class="easy-pair-meta">
          <span class="easy-pair-label">EASY WI-FI LOGIN</span>
          <div class="quick-code-display">${escapeHtml(formatSixDigit(quickCode))}</div>
          <div class="quick-code-hint">Scan QR or enter this 6-digit code in LootStream Android on the same Wi-Fi.</div>
        </div>
      </div>
    `;
    hero.querySelector("#hero-open-folders").addEventListener("click", () => switchView("host"));
    hero.querySelector("#hero-enrich-btn").addEventListener("click", triggerEnrichAll);
    hero.querySelector("#hero-new-code").addEventListener("click", refreshQuickCode);
    viewEl.appendChild(hero);

    const stats = document.createElement("section");
    stats.className = "stats-grid";
    stats.innerHTML = `
      <div class="stat-card" data-nav="movies"><div class="stat-value">${movies.length}</div><div class="stat-label">Movies &amp; Videos</div></div>
      <div class="stat-card" data-nav="shows"><div class="stat-value" style="color:var(--purple)">${shows.length}</div><div class="stat-label">TV Episodes</div></div>
      <div class="stat-card" data-nav="games"><div class="stat-value" style="color:var(--gold)">${games.length}</div><div class="stat-label">Games</div></div>
      <div class="stat-card" data-nav="music"><div class="stat-value" style="color:var(--green)">${music.length}</div><div class="stat-label">Music Tracks</div></div>
      <div class="stat-card" data-nav="host"><div class="stat-value" style="color:var(--coral)">${(state.host && state.host.pairedDevices && state.host.pairedDevices.length) || 0}</div><div class="stat-label">Paired Android Devices</div></div>
    `;
    stats.querySelectorAll(".stat-card").forEach((c) => {
      c.addEventListener("click", () => switchView(c.dataset.nav));
    });
    viewEl.appendChild(stats);

    if (continueList.length > 0) {
      const sec = document.createElement("section");
      sec.innerHTML = `<div class="section-header"><h2 class="section-title">Continue Watching</h2></div>`;
      const grid = document.createElement("div");
      grid.className = "media-grid";
      continueList.slice(0, 8).forEach((item) => grid.appendChild(renderMediaCard(item, continueList)));
      sec.appendChild(grid);
      viewEl.appendChild(sec);
    }

    const recentSec = document.createElement("section");
    recentSec.innerHTML = `<div class="section-header"><h2 class="section-title">Recently Added</h2></div>`;
    if (recentList.length === 0) {
      recentSec.innerHTML += `<div class="empty-card">No media files found in your shared folders yet. Click <strong>+ Add Folder</strong> above to share Movies, TV Shows, or Music.</div>`;
    } else {
      const grid = document.createElement("div");
      grid.className = "media-grid";
      recentList.forEach((item) => grid.appendChild(renderMediaCard(item, recentList)));
      recentSec.appendChild(grid);
    }
    viewEl.appendChild(recentSec);
  }

  function renderMoviesView() {
    const movies = filteredItems(isMovieOrVideo, true);
    viewEl.innerHTML = "";
    const hdr = document.createElement("div");
    hdr.className = "section-header";
    hdr.innerHTML = `<h2 class="section-title">Movies &amp; Videos (${movies.length})</h2>`;
    hdr.appendChild(buildFilterBar());
    viewEl.appendChild(hdr);

    if (movies.length === 0) {
      const emp = document.createElement("div");
      emp.className = "empty-card";
      emp.textContent = "No movies or videos found matching this filter.";
      viewEl.appendChild(emp);
      return;
    }
    const grid = document.createElement("div");
    grid.className = "media-grid";
    movies.forEach((m) => grid.appendChild(renderMediaCard(m, movies)));
    viewEl.appendChild(grid);
  }

  function renderShowPosterCard(show) {
    const seasonCount = show.seasons.size;
    const epCount = show.items.length;
    const card = document.createElement("div");
    card.className = "media-card show-poster-card";
    card.dataset.mediaType = "SERIES";
    card.innerHTML = `
      <div class="card-thumb">
        ${show.posterUrl ? `<img src="${escapeHtml(show.posterUrl)}" alt="${escapeHtml(show.title)}" />` : `<div class="card-thumb-icon">&#128250;</div>`}
        <div class="card-thumb-scrim"></div>
        <span class="card-badge-tl">SERIES</span>
        ${show.communityRating ? `<span class="card-rating-pill">&#9733; ${Number(show.communityRating).toFixed(1)}</span>` : ""}
        <span class="show-poster-badge">${seasonCount} ${seasonCount === 1 ? "Season" : "Seasons"} &bull; ${epCount} Eps</span>
        <div class="card-play-overlay">&#9654;</div>
      </div>
      <div class="card-body">
        <div class="card-title" title="${escapeHtml(show.title)}">${escapeHtml(show.title)}</div>
        <div class="card-sub">${escapeHtml([show.releaseYear, show.genres.slice(0, 2).join(", "), `${seasonCount} Seasons`].filter(Boolean).join(" • "))}</div>
        <div class="card-overview-mini">${escapeHtml(show.overview || "Click poster icon to browse seasons & IMDb episode names.")}</div>
        <div class="card-actions">
          <button class="btn-primary btn-play">Seasons &amp; Episodes</button>
          ${show.items[0] ? `<button class="icon-square-btn btn-fix" title="Fix Show Match">&#9998;</button>` : ""}
        </div>
      </div>
    `;
    const openShow = () => {
      state.selectedShowKey = show.key;
      const firstSeason = Array.from(show.seasons.keys())[0];
      state.selectedSeason = firstSeason != null ? firstSeason : 1;
      renderShowsView();
    };
    card.querySelector(".card-thumb").addEventListener("click", openShow);
    card.querySelector(".card-title").addEventListener("click", openShow);
    card.querySelector(".btn-play").addEventListener("click", openShow);
    const fixBtn = card.querySelector(".btn-fix");
    if (fixBtn && show.items[0]) {
      fixBtn.addEventListener("click", () => openMetadataModal(show.items[0], "search"));
    }
    return card;
  }

  function renderShowsView() {
    const episodes = filteredItems(isShowOrEpisode, true);
    viewEl.innerHTML = "";

    const showGroups = buildShowGroups(episodes);
    const activeShow = state.selectedShowKey
      ? showGroups.find((g) => g.key === state.selectedShowKey) || null
      : null;

    if (activeShow) {
      const seasonNums = Array.from(activeShow.seasons.keys());
      if (!activeShow.seasons.has(state.selectedSeason)) {
        state.selectedSeason = seasonNums[0] != null ? seasonNums[0] : 1;
      }
      const seasonEps = activeShow.seasons.get(state.selectedSeason) || activeShow.items;

      const topRow = document.createElement("div");
      topRow.className = "section-header";
      topRow.innerHTML = `
        <button class="btn-outline btn-pill" id="btn-back-all-shows">&#8592; All Shows</button>
        <div style="font-size:12px;color:var(--text-sec)">${seasonNums.length} Seasons &bull; ${activeShow.items.length} Episodes</div>
      `;
      topRow.querySelector("#btn-back-all-shows").addEventListener("click", () => {
        state.selectedShowKey = null;
        state.selectedSeason = null;
        renderShowsView();
      });
      viewEl.appendChild(topRow);

      const shell = document.createElement("div");
      shell.className = "show-detail-shell";
      const rep = activeShow.items[0];
      shell.innerHTML = `
        <div class="show-detail-hero">
          <div class="show-detail-poster">
            ${activeShow.posterUrl ? `<img src="${escapeHtml(activeShow.posterUrl)}" alt="${escapeHtml(activeShow.title)}" />` : "&#128250;"}
          </div>
          <div class="show-detail-info">
            <div class="detail-badges">
              <span class="detail-badge purple">TV SERIES</span>
              ${activeShow.communityRating ? `<span class="detail-badge gold">&#9733; ${Number(activeShow.communityRating).toFixed(1)} IMDb</span>` : ""}
              ${activeShow.releaseYear ? `<span class="detail-badge">${activeShow.releaseYear}</span>` : ""}
            </div>
            <h2 class="show-detail-title">${escapeHtml(activeShow.title)}</h2>
            <div class="detail-chips">${activeShow.genres.map((g) => `<span class="detail-chip">${escapeHtml(g)}</span>`).join("")}</div>
            <p style="font-size:13.5px;color:var(--text-sec);line-height:1.55">${escapeHtml(activeShow.overview || "Select a season below to play episodes.")}</p>
            <div class="detail-action-row">
              <button class="btn-primary btn-pill" id="btn-play-season">&#9654; Play Season ${state.selectedSeason}</button>
              ${rep ? `<button class="btn-secondary btn-pill btn-sm" id="btn-fix-show-match">&#9998; Fix Show Match</button>` : ""}
            </div>
          </div>
        </div>
      `;
      shell.querySelector("#btn-play-season").addEventListener("click", () => {
        if (seasonEps.length) playMedia(seasonEps[0], seasonEps);
      });
      const fixShowBtn = shell.querySelector("#btn-fix-show-match");
      if (fixShowBtn && rep) {
        fixShowBtn.addEventListener("click", () => openMetadataModal(rep, "search"));
      }

      const seasonBar = document.createElement("div");
      seasonBar.className = "season-pills-bar";
      seasonNums.forEach((sNum) => {
        const sList = activeShow.seasons.get(sNum) || [];
        const pill = document.createElement("button");
        pill.className = `season-pill ${sNum === state.selectedSeason ? "active" : ""}`;
        pill.textContent = sNum === 0 ? `Specials (${sList.length})` : `Season ${sNum} (${sList.length})`;
        pill.addEventListener("click", () => {
          state.selectedSeason = sNum;
          renderShowsView();
        });
        seasonBar.appendChild(pill);
      });
      shell.appendChild(seasonBar);

      const epListEl = document.createElement("div");
      epListEl.className = "episode-list";
      seasonEps.forEach((ep, idx) => {
        const epNum = ep.episodeNumber != null ? ep.episodeNumber : idx + 1;
        const epThumb = ep.backdropUrl || ep.posterUrl || activeShow.posterUrl;
        const prog = ep.durationMs > 0 && ep.playbackPositionMs > 0
          ? Math.min(100, Math.round((ep.playbackPositionMs / ep.durationMs) * 100))
          : 0;
        const row = document.createElement("div");
        row.className = "episode-row";
        row.innerHTML = `
          <div class="ep-thumb">
            ${epThumb ? `<img src="${escapeHtml(epThumb)}" alt="${escapeHtml(ep.title)}" />` : "&#128250;"}
            <span class="ep-num-badge">E${String(epNum).padStart(2, "0")}</span>
            ${prog > 1 ? `<div class="card-progress-bar"><div class="card-progress-fill" style="width:${prog}%"></div></div>` : ""}
          </div>
          <div class="ep-body">
            <div class="ep-title">${escapeHtml(ep.title || `Episode ${epNum}`)}</div>
            <div class="ep-meta">${escapeHtml([`S${String(state.selectedSeason).padStart(2, "0")}E${String(epNum).padStart(2, "0")}`, formatDuration(ep.durationMs), ep.communityRating ? `★ ${Number(ep.communityRating).toFixed(1)}` : "", ep.watchStatus === "WATCHED" ? "✓ Watched" : ""].filter(Boolean).join(" • "))}</div>
            <div class="ep-overview">${escapeHtml(!isGenericOverview(ep.overview) ? ep.overview : "Click Play or Fix Match to refresh IMDb episode info.")}</div>
          </div>
          <div class="ep-actions">
            <button class="btn-primary btn-pill btn-sm ep-play-btn">&#9654; ${prog > 2 && ep.watchStatus !== "WATCHED" ? "Resume" : "Play"}</button>
            <button class="icon-square-btn ep-info-btn" title="Episode Details">&#9432;</button>
            <button class="icon-square-btn ep-fix-btn" title="Fix Episode Match">&#9998;</button>
          </div>
        `;
        row.querySelector(".ep-thumb").addEventListener("click", () => playMedia(ep, seasonEps));
        row.querySelector(".ep-play-btn").addEventListener("click", () => playMedia(ep, seasonEps));
        row.querySelector(".ep-title").addEventListener("click", () => openDetailModal(ep, seasonEps));
        row.querySelector(".ep-info-btn").addEventListener("click", () => openDetailModal(ep, seasonEps));
        row.querySelector(".ep-fix-btn").addEventListener("click", () => openMetadataModal(ep, "search"));
        epListEl.appendChild(row);
      });
      shell.appendChild(epListEl);
      viewEl.appendChild(shell);
      return;
    }

    const hdr = document.createElement("div");
    hdr.className = "section-header";
    hdr.innerHTML = `<h2 class="section-title">TV Shows (${showGroups.length} series &bull; ${episodes.length} episodes)</h2>`;
    hdr.appendChild(buildFilterBar());
    viewEl.appendChild(hdr);

    if (showGroups.length === 0) {
      const emp = document.createElement("div");
      emp.className = "empty-card";
      emp.innerHTML = `No TV shows found. Organize files like <code>The Walking Dead/Season 1/01.mkv</code> or <code>Show.S01E02.mkv</code>.`;
      viewEl.appendChild(emp);
      return;
    }

    const grid = document.createElement("div");
    grid.className = "media-grid";
    showGroups.forEach((show) => grid.appendChild(renderShowPosterCard(show)));
    viewEl.appendChild(grid);
  }

  function renderGamesView() {
    const games = filteredItems(isGame, true);
    viewEl.innerHTML = "";
    const hdr = document.createElement("div");
    hdr.className = "section-header";
    hdr.innerHTML = `<h2 class="section-title">Games Library (${games.length})</h2>`;
    hdr.appendChild(buildFilterBar());
    viewEl.appendChild(hdr);

    if (games.length === 0) {
      const emp = document.createElement("div");
      emp.className = "empty-card";
      emp.innerHTML = `No games found. Place videos inside a <code>Games/</code> folder or set Media Type to <strong>Game</strong> via Fix Match.`;
      viewEl.appendChild(emp);
      return;
    }
    const grid = document.createElement("div");
    grid.className = "media-grid";
    games.forEach((g) => grid.appendChild(renderMediaCard(g, games)));
    viewEl.appendChild(grid);
  }

  function renderMusicView() {
    const tracks = filteredItems(isAudio);
    viewEl.innerHTML = `
      <div class="section-header">
        <h2 class="section-title">Music Library (${tracks.length} tracks)</h2>
        ${tracks.length > 0 ? `<button class="btn-primary btn-pill btn-sm" id="btn-play-all-music">&#9654; Play All</button>` : ""}
      </div>
    `;
    if (tracks.length === 0) {
      viewEl.innerHTML += `<div class="empty-card">No music files found (.mp3, .flac, .wav, .m4a, .aac, .ogg, .opus).</div>`;
      return;
    }
    const playAllBtn = viewEl.querySelector("#btn-play-all-music");
    if (playAllBtn) playAllBtn.addEventListener("click", () => playAudioTrack(tracks[0], tracks));

    const list = document.createElement("div");
    list.className = "track-list";
    tracks.forEach((tr) => {
      const row = document.createElement("div");
      row.className = "track-row";
      row.innerHTML = `
        <div class="track-icon">${tr.posterUrl ? `<img src="${escapeHtml(tr.posterUrl)}" alt="" />` : "&#9835;"}</div>
        <div class="track-meta">
          <div class="track-title">${escapeHtml(tr.title)}</div>
          <div class="track-sub">${escapeHtml([tr.subtitle, tr.codecBadge, formatDuration(tr.durationMs), formatSize(tr.fileSizeBytes)].filter(Boolean).join(" • "))}</div>
        </div>
        <button class="icon-square-btn ${tr.isFavorite ? "active" : ""}">${tr.isFavorite ? "&#9829;" : "&#9825;"}</button>
        <button class="btn-primary btn-pill btn-sm">&#9654; Listen</button>
      `;
      row.querySelector(".icon-square-btn").addEventListener("click", () => toggleFavorite(tr));
      row.querySelector(".btn-primary").addEventListener("click", () => playAudioTrack(tr, tracks));
      list.appendChild(row);
    });
    viewEl.appendChild(list);
  }

  function renderHostView() {
    const host = state.host || {};
    const lanUrls = host.lanUrls || [];
    const folders = host.folders || [];
    const logs = (host.activityLog || []).slice().reverse();
    const quickCode = host.quickCode || "000000";
    const pairUri = host.quickPairUri || `lootstream://pair?url=${encodeURIComponent(lanUrls[0] || "http://127.0.0.1:8765")}&code=${quickCode}`;

    viewEl.innerHTML = "";
    const grid = document.createElement("div");
    grid.className = "panel-grid";

    // Easy Wi-Fi Login Card
    const pairCard = document.createElement("div");
    pairCard.className = "panel-card";
    pairCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Easy Wi-Fi Android Login</h3>
        <button class="btn-outline btn-pill btn-sm" id="host-refresh-code-btn">&#8635; New Code</button>
      </div>
      <div class="easy-pair-widget" style="background:var(--surface-var)">
        <div class="qr-frame">${renderQrSvg(pairUri, 148)}</div>
        <div class="easy-pair-meta">
          <span class="easy-pair-label">6-DIGIT QUICK CODE</span>
          <div class="quick-code-display">${escapeHtml(formatSixDigit(quickCode))}</div>
          <div class="quick-code-hint">Open LootStream Android on the same Wi-Fi, tap <strong>Connect Host</strong>, and scan this QR or enter the 6-digit code.</div>
        </div>
      </div>
    `;
    pairCard.querySelector("#host-refresh-code-btn").addEventListener("click", refreshQuickCode);
    grid.appendChild(pairCard);

    // Server Configuration Card
    const cfgCard = document.createElement("div");
    cfgCard.className = "panel-card";
    cfgCard.innerHTML = `
      <h3>Host Server Settings</h3>
      <div class="field-group">
        <label>Host Display Name</label>
        <input id="cfg-server-name" value="${escapeHtml(host.serverName || "LootStream Host")}" />
      </div>
      <div class="field-group">
        <label>Static Manual PIN (optional; QR &amp; 6-digit code always work)</label>
        <div style="display:flex;gap:8px;align-items:center">
          <input id="cfg-pin" type="password" autocomplete="off" value="" placeholder="${host.requiresPin ? "PIN active (leave blank to keep)" : "e.g. 1234"}" style="flex:1" />
          ${host.requiresPin ? `<button class="btn-outline btn-pill btn-sm" id="cfg-clear-pin-btn" type="button">Clear PIN</button>` : ""}
        </div>
      </div>
      <button class="btn-primary btn-pill" id="cfg-save-btn">Save Host Settings</button>
      <div class="field-group">
        <label>Android App LAN Endpoints</label>
        ${lanUrls.map((u) => `<div class="folder-item"><code>${escapeHtml(u)}</code><button class="btn-outline btn-pill btn-sm copy-btn" data-url="${escapeHtml(u)}">Copy</button></div>`).join("")}
      </div>
    `;
    cfgCard.querySelector("#cfg-save-btn").addEventListener("click", async () => {
      const serverName = cfgCard.querySelector("#cfg-server-name").value;
      const pinVal = cfgCard.querySelector("#cfg-pin").value.trim();
      const body = pinVal ? { serverName, pin: pinVal } : { serverName };
      await apiJson("/api/host/config", { method: "POST", body: JSON.stringify(body) });
      showToast("Saved host settings");
      refreshState();
    });
    const clearPinBtn = cfgCard.querySelector("#cfg-clear-pin-btn");
    if (clearPinBtn) {
      clearPinBtn.addEventListener("click", async () => {
        await apiJson("/api/host/config", { method: "POST", body: JSON.stringify({ clearPin: true }) });
        showToast("Cleared manual pairing PIN");
        refreshState();
      });
    }
    cfgCard.querySelectorAll(".copy-btn").forEach((b) => {
      b.addEventListener("click", () => copyText(b.dataset.url));
    });
    grid.appendChild(cfgCard);

    // Private TMDb / OMDb Metadata Provider Keys Card
    const metaKeyCard = document.createElement("div");
    metaKeyCard.className = "panel-card";
    metaKeyCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Movie &amp; Show Metadata (TMDb / OMDb)</h3>
        <button class="btn-secondary btn-pill btn-sm" id="cfg-enrich-all-btn">&#10024; Auto-Match Library</button>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Keys are saved strictly in owner-only local <code>secrets.env</code> (mode 0600) on this PC and are never sent over LAN or embedded in APKs.
      </div>
      <div class="field-group">
        <label>TMDb API Key — <strong style="color:${host.tmdbConfigured ? "var(--green)" : "var(--gold)"}">${host.tmdbConfigured ? "Configured privately" : "Not set"}</strong></label>
        <input id="cfg-tmdb-key" type="password" autocomplete="off" value="" placeholder="${host.tmdbConfigured ? "Saved privately (enter new key to replace)" : "Paste TMDb v3 API key"}" />
      </div>
      <div class="field-group">
        <label>OMDb API Key — <strong style="color:${host.omdbConfigured ? "var(--green)" : "var(--gold)"}">${host.omdbConfigured ? "Configured privately" : "Not set"}</strong></label>
        <input id="cfg-omdb-key" type="password" autocomplete="off" value="" placeholder="${host.omdbConfigured ? "Saved privately (enter new key to replace)" : "Paste OMDb API key"}" />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill" id="cfg-save-keys-btn">Save Keys Privately</button>
        <button class="btn-outline btn-pill btn-sm" id="cfg-clear-keys-btn">Clear Stored Keys</button>
      </div>
    `;
    metaKeyCard.querySelector("#cfg-save-keys-btn").addEventListener("click", async () => {
      const tmdbVal = metaKeyCard.querySelector("#cfg-tmdb-key").value.trim();
      const omdbVal = metaKeyCard.querySelector("#cfg-omdb-key").value.trim();
      const payload = {};
      if (tmdbVal) payload.tmdbApiKey = tmdbVal;
      if (omdbVal) payload.omdbApiKey = omdbVal;
      if (!Object.keys(payload).length) {
        showToast("Enter a TMDb or OMDb key to update");
        return;
      }
      await apiJson("/api/host/metadata-keys", { method: "POST", body: JSON.stringify(payload) });
      showToast("Saved keys privately in secrets.env & auto-matching...");
      refreshState();
      setTimeout(refreshState, 2400);
    });
    metaKeyCard.querySelector("#cfg-clear-keys-btn").addEventListener("click", async () => {
      await apiJson("/api/host/metadata-keys", {
        method: "POST",
        body: JSON.stringify({ tmdbApiKey: "", omdbApiKey: "" }),
      });
      showToast("Cleared stored TMDb / OMDb keys");
      refreshState();
    });
    metaKeyCard.querySelector("#cfg-enrich-all-btn").addEventListener("click", triggerEnrichAll);
    grid.appendChild(metaKeyCard);

    // Shared Folders Card
    const foldersCard = document.createElement("div");
    foldersCard.className = "panel-card";
    foldersCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Shared Media Folders</h3>
        <button class="btn-primary btn-pill btn-sm" id="host-add-folder-btn">+ Add Folder</button>
      </div>
      <div class="track-list" id="host-folders-list">
        ${folders.length === 0 ? `<div class="empty-card">No folders shared yet.</div>` : folders.map((f) => `
          <div class="folder-item">
            <span style="overflow:hidden;text-overflow:ellipsis">${escapeHtml(f)}</span>
            <button class="btn-danger btn-pill btn-sm remove-folder-btn" data-path="${escapeHtml(f)}">Remove</button>
          </div>
        `).join("")}
      </div>
      ${host.hostPlatform === "Linux" ? `<div style="font-size:12px;color:var(--text-sec)">
        Duration metadata probe (ffprobe): <strong style="color:${host.ffprobeAvailable ? "var(--green)" : "var(--gold)"}">${host.ffprobeAvailable ? "Available" : "Not installed (install ffmpeg for runtimes)"}</strong>
      </div>` : ""}
    `;
    foldersCard.querySelector("#host-add-folder-btn").addEventListener("click", openFolderModal);
    foldersCard.querySelectorAll(".remove-folder-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        await apiJson("/api/host/folders/remove", { method: "POST", body: JSON.stringify({ path: b.dataset.path }) });
        showToast("Removed folder");
        refreshState();
      });
    });
    grid.appendChild(foldersCard);

    // App Version & GitHub Auto-Updater Card
    const upd = host.updateInfo || {};
    const updCard = document.createElement("div");
    updCard.className = "panel-card";
    updCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>App Version &amp; GitHub Auto-Updater</h3>
        <div class="version-pill-row">
          <span class="version-pill">v${escapeHtml(host.version || upd.currentVersion || "1.1.0")} (${escapeHtml(upd.installKind || "run")})</span>
          ${upd.updateAvailable ? `<span class="version-pill ready">Update Ready</span>` : ""}
        </div>
      </div>
      <div style="font-size:12.5px;color:var(--text-sec);line-height:1.45">
        ${escapeHtml(upd.message || "Checks BIGBKOG/LootStream releases on GitHub automatically.")}
        <br><span style="color:var(--text-muted);font-size:11.5px">Last checked: ${escapeHtml(formatRelativeCheck(upd.lastCheckedAt))}</span>
      </div>
      <div class="switch-row">
        <label for="cfg-auto-updates">Automatically check GitHub Releases on launch</label>
        <input type="checkbox" id="cfg-auto-updates" ${upd.autoCheckUpdates !== false ? "checked" : ""} />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-check-updates-btn">&#8635; Check GitHub Releases</button>
        <button class="${upd.updateAvailable ? "btn-success" : "btn-secondary"} btn-pill btn-sm" id="cfg-install-update-btn">&#8679; ${upd.updateAvailable ? "Download &amp; Install Update" : "Download &amp; Install Latest"}</button>
        <a class="btn-outline btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(upd.releaseUrl || "https://github.com/BIGBKOG/LootStream/releases")}" target="_blank" rel="noopener">View Releases</a>
      </div>
    `;
    updCard.querySelector("#cfg-auto-updates").addEventListener("change", async (e) => {
      const enabled = !!e.target.checked;
      const res = await apiJson("/api/host/updates/prefs", {
        method: "POST",
        body: JSON.stringify({ autoCheckUpdates: enabled }),
      });
      if (state.host) state.host.updateInfo = res;
      showToast(enabled ? "Enabled automatic GitHub update checks" : "Disabled automatic update checks");
    });
    updCard.querySelector("#cfg-check-updates-btn").addEventListener("click", checkUpdatesNow);
    const installCardBtn = updCard.querySelector("#cfg-install-update-btn");
    if (installCardBtn) installCardBtn.addEventListener("click", installUpdateNow);
    grid.appendChild(updCard);

    // Activity Log Card
    const logCard = document.createElement("div");
    logCard.className = "panel-card";
    logCard.innerHTML = `
      <h3>Activity &amp; Sync Log</h3>
      <div class="activity-box">${logs.length ? logs.map(escapeHtml).join("<br>") : "Waiting for activity..."}</div>
    `;
    grid.appendChild(logCard);

    viewEl.appendChild(grid);
  }

  async function triggerEnrichAll() {
    try {
      await apiJson("/api/host/metadata/enrich-all", { method: "POST", body: JSON.stringify({ force: false }) });
      showToast("Auto-matching library metadata via TMDb/OMDb...");
      setTimeout(refreshState, 1800);
      setTimeout(refreshState, 4200);
    } catch (_) {
      showToast("Add a TMDb or OMDb key in Host & Folders first");
    }
  }

  function populateDetailModal(item) {
    if (!item) return;
    const bgSrc = item.backdropUrl || item.posterUrl || "";
    if (bgSrc) {
      detailBackdropImg.src = bgSrc;
      detailBackdropImg.classList.remove("hidden");
    } else {
      detailBackdropImg.classList.add("hidden");
    }
    if (item.posterUrl) {
      detailPosterImg.src = item.posterUrl;
      detailPosterImg.classList.remove("hidden");
      detailPosterFallback.classList.add("hidden");
    } else {
      detailPosterImg.classList.add("hidden");
      detailPosterFallback.classList.remove("hidden");
    }

    const badges = [];
    badges.push(`<span class="detail-badge">${escapeHtml(item.mediaType || "MOVIE")}</span>`);
    if (item.codecBadge) badges.push(`<span class="detail-badge purple">${escapeHtml(item.codecBadge)}</span>`);
    if (item.communityRating) badges.push(`<span class="detail-badge gold">&#9733; ${Number(item.communityRating).toFixed(1)}</span>`);
    if (item.metadataProvider) {
      badges.push(`<span class="detail-badge">${escapeHtml(item.isMetadataManual ? `${item.metadataProvider} (Fixed)` : item.metadataProvider)}</span>`);
    }
    detailBadges.innerHTML = badges.join("");

    detailTitle.textContent = item.title || "Untitled";
    detailMetaLine.textContent = [
      item.releaseYear,
      item.subtitle,
      formatDuration(item.durationMs),
      formatSize(item.fileSizeBytes),
      item.imdbId,
    ].filter(Boolean).join(" • ");
    detailDirector.textContent = item.director ? `Director / Creator: ${item.director}` : "";

    detailGenres.innerHTML = (item.genres || [])
      .filter(Boolean)
      .map((g) => `<span class="detail-chip">${escapeHtml(g)}</span>`)
      .join("");

    detailOverview.textContent = !isGenericOverview(item.overview)
      ? item.overview
      : "No plot synopsis matched yet. Click 'Fix Match / Edit' to search TMDb/OMDb or enter details manually.";

    const cast = item.cast || [];
    if (cast.length > 0) {
      detailCastSection.classList.remove("hidden");
      detailCast.innerHTML = cast.map((c) => `<span class="detail-chip">${escapeHtml(c)}</span>`).join("");
    } else {
      detailCastSection.classList.add("hidden");
      detailCast.innerHTML = "";
    }

    const prog = item.durationMs > 0 && item.playbackPositionMs > 5000 && item.watchStatus !== "WATCHED";
    detailPlayBtn.innerHTML = prog ? "&#9654; Resume" : "&#9654; Play";
    detailFavBtn.innerHTML = item.isFavorite ? "&#9829; Favorited" : "&#9734; Favorite";
    detailWatchedBtn.innerHTML = item.watchStatus === "WATCHED" ? "&#10003; Watched" : "Mark Watched";
    detailFootnote.textContent = item.originalTitle && item.originalTitle !== item.title
      ? `Original filename: ${item.originalTitle}`
      : "";
  }

  function openDetailModal(item, queueList) {
    state.activeDetailItem = item;
    state.detailQueue = queueList || state.items;
    populateDetailModal(item);
    detailModal.classList.remove("hidden");
  }

  function closeDetailModal() {
    detailModal.classList.add("hidden");
    state.activeDetailItem = null;
  }

  function setMetaTab(tabName) {
    state.metaTab = tabName;
    metaTabSearchBtn.classList.toggle("active", tabName === "search");
    metaTabManualBtn.classList.toggle("active", tabName === "manual");
    metaPaneSearch.classList.toggle("hidden", tabName !== "search");
    metaPaneManual.classList.toggle("hidden", tabName !== "manual");
  }

  function openMetadataModal(item, initialTab = "search") {
    state.activeMetaItem = item;
    setMetaTab(initialTab);
    metaModalSubtitle.textContent = item.originalTitle || item.title;

    metaSearchTitle.value = cleanQueryTitle(item);
    metaSearchYear.value = item.releaseYear ? String(item.releaseYear) : "";
    metaSearchType.value = isGame(item) ? "game" : isShowOrEpisode(item) ? "tv" : "movie";
    metaSearchImdb.value = item.imdbId || "";
    metaCandidateList.innerHTML = "";
    metaSearchStatus.textContent = "Searching IMDb / TMDb / OMDb candidates...";

    metaEditTitle.value = item.title || "";
    metaEditYear.value = item.releaseYear ? String(item.releaseYear) : "";
    metaEditType.value = item.mediaType || "MOVIE";
    metaEditPoster.value = item.posterUrl || "";
    metaEditDirector.value = item.director || "";
    metaEditRating.value = item.communityRating ? String(item.communityRating) : "";
    metaEditGenres.value = (item.genres || []).join(", ");
    metaEditCast.value = (item.cast || []).join(", ");
    metaEditOverview.value = isGenericOverview(item.overview) ? "" : (item.overview || "");

    metadataModal.classList.remove("hidden");
    runMetadataSearch();
  }

  function closeMetadataModal() {
    metadataModal.classList.add("hidden");
    state.activeMetaItem = null;
  }

  async function runMetadataSearch() {
    const title = metaSearchTitle.value.trim();
    const year = metaSearchYear.value.trim();
    const type = metaSearchType.value;
    const imdbId = metaSearchImdb.value.trim();
    if (!title && !imdbId) {
      metaSearchStatus.textContent = "Enter a title or IMDb ID (tt...) to search.";
      return;
    }
    metaSearchStatus.textContent = "Searching IMDb / TMDb / OMDb...";
    metaCandidateList.innerHTML = "";
    try {
      const qs = new URLSearchParams({ title, type });
      if (year) qs.set("year", year);
      if (imdbId) qs.set("imdbId", imdbId);
      const res = await apiJson(`/api/metadata/search?${qs.toString()}`);
      const list = res.candidates || [];
      metaSearchStatus.textContent = list.length
        ? `Found ${list.length} possible matches — pick the right one:`
        : "No matches found. Try shortening the title, removing the year, or editing manually.";

      list.forEach((cand) => {
        const row = document.createElement("div");
        row.className = "candidate-row";
        row.innerHTML = `
          ${cand.posterUrl ? `<img class="candidate-poster" src="${escapeHtml(cand.posterUrl)}" alt="" />` : `<div class="candidate-poster">&#127909;</div>`}
          <div class="candidate-info">
            <div class="candidate-title">${escapeHtml(cand.title || "Untitled")}</div>
            <div class="candidate-meta">${escapeHtml([cand.releaseYear, cand.mediaType, cand.providerName, cand.communityRating ? `★ ${cand.communityRating}` : "", cand.imdbId].filter(Boolean).join(" • "))}</div>
            <div class="candidate-overview">${escapeHtml(cand.overview || "Click Apply Match to load full IMDb/TMDb details.")}</div>
          </div>
          <button class="btn-primary btn-pill btn-sm apply-match-btn">Apply Match</button>
        `;
        row.querySelector(".apply-match-btn").addEventListener("click", async () => {
          const item = state.activeMetaItem;
          if (!item) return;
          try {
            await apiJson(`/api/host/items/${encodeURIComponent(item.id)}/metadata`, {
              method: "POST",
              body: JSON.stringify({ ...cand, fetchFullDetails: true, manual: true }),
            });
            showToast(`Matched "${cand.title}"`);
            closeMetadataModal();
            await refreshState();
          } catch (_) {
            showToast("Failed to apply match");
          }
        });
        metaCandidateList.appendChild(row);
      });
    } catch (_) {
      metaSearchStatus.textContent = "Metadata search error. Check host network connectivity.";
    }
  }

  function renderCurrentView() {
    if (state.view === "home") renderHomeView();
    else if (state.view === "movies") renderMoviesView();
    else if (state.view === "shows") renderShowsView();
    else if (state.view === "games") renderGamesView();
    else if (state.view === "music") renderMusicView();
    else if (state.view === "host") renderHostView();
  }

  function switchView(view) {
    if (view !== state.view) {
      state.selectedShowKey = null;
      state.selectedSeason = null;
    }
    state.view = view;
    document.querySelectorAll(".nav-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.view === view);
    });
    renderCurrentView();
  }

  // Playback: Video vs Music
  function playMedia(item, queueList) {
    if (isAudio(item)) {
      playAudioTrack(item, (queueList || state.items).filter(isAudio));
      return;
    }
    state.activeVideo = item;
    state.videoQueue = (queueList || state.items).filter((i) => !isAudio(i));
    theaterTitle.textContent = item.title;
    theaterSubtitle.textContent = [item.releaseYear, item.subtitle, item.codecBadge, formatSize(item.fileSizeBytes)].filter(Boolean).join(" • ");
    theaterFavBtn.innerHTML = item.isFavorite ? "&#9829; Favorited" : "&#9734; Favorite";
    theaterModal.classList.remove("hidden");

    videoEl.src = item.streamUrl;
    videoEl.playbackRate = Number(theaterSpeed.value) || 1;
    videoEl.onloadedmetadata = () => {
      if (item.playbackPositionMs > 5000 && item.watchStatus !== "WATCHED") {
        const resumeSec = item.playbackPositionMs / 1000;
        if (!videoEl.duration || resumeSec < videoEl.duration - 5) {
          videoEl.currentTime = resumeSec;
        }
      }
      videoEl.play().catch(() => {});
    };

    clearInterval(state.progressTimer);
    state.progressTimer = setInterval(() => saveVideoProgress(false), 4000);
  }

  async function saveVideoProgress(isEnded) {
    const item = state.activeVideo;
    if (!item || !videoEl.duration) return;
    const posMs = isEnded ? Math.round(videoEl.duration * 1000) : Math.round(videoEl.currentTime * 1000);
    const durMs = Math.round(videoEl.duration * 1000);
    const status = isEnded || (durMs > 0 && posMs / durMs > 0.94) ? "WATCHED" : posMs > 4000 ? "IN_PROGRESS" : "UNWATCHED";
    item.playbackPositionMs = posMs;
    item.durationMs = durMs;
    item.watchStatus = status;
    try {
      await apiJson(`/api/items/${encodeURIComponent(item.id)}/progress`, {
        method: "POST",
        body: JSON.stringify({ positionMs: posMs, durationMs: durMs, watchStatus: status }),
      });
      theaterSyncStatus.textContent = `Synced ${formatClock(posMs / 1000)} with host & Android`;
    } catch (_) {}
  }

  function closeTheater() {
    saveVideoProgress(false);
    clearInterval(state.progressTimer);
    videoEl.pause();
    videoEl.removeAttribute("src");
    videoEl.load();
    theaterModal.classList.add("hidden");
    state.activeVideo = null;
    refreshState();
  }

  function playAudioTrack(track, queue) {
    state.activeTrack = track;
    state.audioQueue = queue && queue.length ? queue : [track];
    musicDock.classList.remove("hidden");
    musicDockTitle.textContent = track.title;
    musicDockSub.textContent = [track.subtitle, track.codecBadge].filter(Boolean).join(" • ");
    audioEl.src = track.streamUrl;
    audioEl.volume = Number(musicVolume.value);
    audioEl.play().catch(() => {});
    musicPlayPause.innerHTML = "&#10074;&#10074;";
  }

  function stepAudioTrack(delta) {
    if (!state.activeTrack || !state.audioQueue.length) return;
    const idx = state.audioQueue.findIndex((t) => t.id === state.activeTrack.id);
    const nextIdx = (idx + delta + state.audioQueue.length) % state.audioQueue.length;
    playAudioTrack(state.audioQueue[nextIdx], state.audioQueue);
  }

  async function toggleFavorite(item) {
    const next = !item.isFavorite;
    item.isFavorite = next;
    await apiJson(`/api/items/${encodeURIComponent(item.id)}/favorite`, {
      method: "POST",
      body: JSON.stringify({ isFavorite: next }),
    });
    if (state.activeVideo && state.activeVideo.id === item.id) {
      theaterFavBtn.innerHTML = next ? "&#9829; Favorited" : "&#9734; Favorite";
    }
    if (state.activeDetailItem && state.activeDetailItem.id === item.id) {
      populateDetailModal(item);
    }
    renderCurrentView();
    showToast(next ? `Added "${item.title}" to Favorites` : `Removed "${item.title}" from Favorites`);
  }

  async function toggleWatched(item) {
    const nextStatus = item.watchStatus === "WATCHED" ? "UNWATCHED" : "WATCHED";
    item.watchStatus = nextStatus;
    await apiJson(`/api/items/${encodeURIComponent(item.id)}/watched`, {
      method: "POST",
      body: JSON.stringify({ watchStatus: nextStatus }),
    });
    if (state.activeDetailItem && state.activeDetailItem.id === item.id) {
      populateDetailModal(item);
    }
    renderCurrentView();
    showToast(nextStatus === "WATCHED" ? `Marked "${item.title}" watched` : `Marked "${item.title}" unwatched`);
  }

  function copyText(text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(() => showToast(`Copied ${text}`)).catch(() => showToast(text));
    } else {
      showToast(text);
    }
  }

  // Folder Browser Modal
  async function loadBrowseDirs(path) {
    const data = await apiJson(`/api/host/browse-dirs?path=${encodeURIComponent(path || "")}`);
    state.browseCurrentPath = data.currentPath;
    state.browseParentPath = data.parentPath;
    dirCurrentLabel.textContent = data.currentPath;
    folderManualInput.value = data.currentPath;
    dirListEl.innerHTML = "";
    (data.directories || []).forEach((d) => {
      const row = document.createElement("div");
      row.className = "dir-row";
      row.innerHTML = `<span>&#128193;</span><span>${escapeHtml(d.name)}</span>`;
      row.addEventListener("click", () => loadBrowseDirs(d.path));
      dirListEl.appendChild(row);
    });
  }

  function openFolderModal() {
    folderModal.classList.remove("hidden");
    loadBrowseDirs(state.browseCurrentPath || "");
  }

  // Event Bindings
  document.querySelectorAll(".nav-btn").forEach((btn) => {
    btn.addEventListener("click", () => switchView(btn.dataset.view));
  });

  searchInput.addEventListener("input", () => {
    state.search = searchInput.value;
    renderCurrentView();
  });

  document.getElementById("btn-copy-lan").addEventListener("click", () => {
    const lan = document.getElementById("sidebar-lan-url").textContent;
    copyText(lan);
  });

  const refreshCodeBtn = document.getElementById("btn-refresh-code");
  if (refreshCodeBtn) refreshCodeBtn.addEventListener("click", refreshQuickCode);

  document.getElementById("btn-enrich-top").addEventListener("click", triggerEnrichAll);

  document.getElementById("btn-rescan").addEventListener("click", async () => {
    const res = await apiJson("/api/host/rescan", { method: "POST", body: "{}" });
    showToast(`Rescanned library (${res.itemCount} items)`);
    refreshState();
  });

  document.getElementById("btn-quick-add-folder").addEventListener("click", openFolderModal);
  document.getElementById("folder-modal-close").addEventListener("click", () => folderModal.classList.add("hidden"));
  document.getElementById("btn-dir-up").addEventListener("click", () => {
    if (state.browseParentPath) loadBrowseDirs(state.browseParentPath);
  });
  document.getElementById("btn-add-current-dir").addEventListener("click", async () => {
    const target = folderManualInput.value.trim();
    if (!target) return;
    const res = await apiJson("/api/host/folders", { method: "POST", body: JSON.stringify({ path: target }) });
    if (res.ok) {
      folderModal.classList.add("hidden");
      showToast(`Added ${res.message}`);
      refreshState();
    } else {
      showToast(res.message || "Invalid directory");
    }
  });
  document.getElementById("btn-native-picker").addEventListener("click", async () => {
    const res = await apiJson("/api/host/pick-folder", { method: "POST", body: "{}" });
    if (res.ok) {
      folderModal.classList.add("hidden");
      showToast(`Added ${res.path}`);
      refreshState();
    } else if (res.cancelled) {
      showToast("Native OS picker unavailable or cancelled");
    }
  });

  // Detail modal bindings
  document.getElementById("detail-modal-close").addEventListener("click", closeDetailModal);
  detailModal.addEventListener("click", (e) => {
    if (e.target === detailModal) closeDetailModal();
  });
  detailPlayBtn.addEventListener("click", () => {
    const it = state.activeDetailItem;
    if (!it) return;
    closeDetailModal();
    playMedia(it, state.detailQueue);
  });
  detailFavBtn.addEventListener("click", () => {
    if (state.activeDetailItem) toggleFavorite(state.activeDetailItem);
  });
  detailWatchedBtn.addEventListener("click", () => {
    if (state.activeDetailItem) toggleWatched(state.activeDetailItem);
  });
  detailFixMatchBtn.addEventListener("click", () => {
    const it = state.activeDetailItem;
    if (!it) return;
    closeDetailModal();
    openMetadataModal(it, "search");
  });
  detailAutoPickBtn.addEventListener("click", async () => {
    const it = state.activeDetailItem;
    if (!it) return;
    try {
      const res = await apiJson(`/api/host/items/${encodeURIComponent(it.id)}/metadata`, {
        method: "POST",
        body: JSON.stringify({ action: "auto" }),
      });
      if (!res.providerConfigured) {
        showToast("Set a TMDb or OMDb key in Host & Folders first");
        return;
      }
      showToast(res.ok ? `Re-matched "${it.title}"` : "No auto match found; try Fix Match");
      await refreshState();
    } catch (_) {
      showToast("Auto-pick failed");
    }
  });

  // Fix Match modal bindings
  document.getElementById("metadata-modal-close").addEventListener("click", closeMetadataModal);
  metadataModal.addEventListener("click", (e) => {
    if (e.target === metadataModal) closeMetadataModal();
  });
  metaTabSearchBtn.addEventListener("click", () => setMetaTab("search"));
  metaTabManualBtn.addEventListener("click", () => setMetaTab("manual"));
  document.getElementById("meta-run-search-btn").addEventListener("click", runMetadataSearch);
  metaSearchTitle.addEventListener("keydown", (e) => {
    if (e.key === "Enter") runMetadataSearch();
  });

  async function resetCurrentMetaItem() {
    const it = state.activeMetaItem;
    if (!it) return;
    await apiJson(`/api/host/items/${encodeURIComponent(it.id)}/metadata`, {
      method: "POST",
      body: JSON.stringify({ action: "reset" }),
    });
    showToast("Reset override & re-ran auto match");
    closeMetadataModal();
    refreshState();
  }
  document.getElementById("meta-reset-auto-btn").addEventListener("click", resetCurrentMetaItem);
  document.getElementById("meta-manual-reset-btn").addEventListener("click", resetCurrentMetaItem);

  document.getElementById("meta-save-manual-btn").addEventListener("click", async () => {
    const it = state.activeMetaItem;
    if (!it) return;
    const payload = {
      manual: true,
      providerName: "Manual Edit",
      title: metaEditTitle.value.trim(),
      releaseYear: metaEditYear.value.trim() || null,
      mediaType: metaEditType.value,
      posterUrl: metaEditPoster.value.trim(),
      director: metaEditDirector.value.trim(),
      communityRating: metaEditRating.value.trim() || null,
      genres: metaEditGenres.value,
      cast: metaEditCast.value,
      overview: metaEditOverview.value.trim(),
    };
    await apiJson(`/api/host/items/${encodeURIComponent(it.id)}/metadata`, {
      method: "POST",
      body: JSON.stringify(payload),
    });
    showToast(`Saved metadata for "${payload.title || it.title}"`);
    closeMetadataModal();
    refreshState();
  });

  // Theater controls
  document.getElementById("theater-close-btn").addEventListener("click", closeTheater);
  document.getElementById("theater-rew-btn").addEventListener("click", () => {
    videoEl.currentTime = Math.max(0, videoEl.currentTime - 10);
  });
  document.getElementById("theater-fwd-btn").addEventListener("click", () => {
    videoEl.currentTime = Math.min(videoEl.duration || videoEl.currentTime + 10, videoEl.currentTime + 10);
  });
  theaterSpeed.addEventListener("change", () => {
    videoEl.playbackRate = Number(theaterSpeed.value) || 1;
  });
  theaterFitBtn.addEventListener("click", () => {
    const fill = videoEl.classList.toggle("fill-mode");
    theaterFitBtn.textContent = fill ? "Fill" : "Fit";
  });
  theaterFavBtn.addEventListener("click", () => {
    if (state.activeVideo) toggleFavorite(state.activeVideo);
  });
  theaterWatchedBtn.addEventListener("click", async () => {
    if (!state.activeVideo) return;
    await toggleWatched(state.activeVideo);
  });
  document.getElementById("theater-next-btn").addEventListener("click", () => {
    if (!state.activeVideo || !state.videoQueue.length) return;
    const idx = state.videoQueue.findIndex((i) => i.id === state.activeVideo.id);
    const next = state.videoQueue[(idx + 1) % state.videoQueue.length];
    playMedia(next, state.videoQueue);
  });
  videoEl.addEventListener("ended", () => saveVideoProgress(true));

  // Audio controls
  musicPlayPause.addEventListener("click", () => {
    if (audioEl.paused) {
      audioEl.play().catch(() => {});
      musicPlayPause.innerHTML = "&#10074;&#10074;";
    } else {
      audioEl.pause();
      musicPlayPause.innerHTML = "&#9654;";
    }
  });
  document.getElementById("music-prev").addEventListener("click", () => stepAudioTrack(-1));
  document.getElementById("music-next").addEventListener("click", () => stepAudioTrack(1));
  document.getElementById("music-close").addEventListener("click", () => {
    audioEl.pause();
    audioEl.removeAttribute("src");
    musicDock.classList.add("hidden");
  });
  musicVolume.addEventListener("input", () => {
    audioEl.volume = Number(musicVolume.value);
  });
  audioEl.addEventListener("timeupdate", () => {
    if (!audioEl.duration) return;
    musicTimeCur.textContent = formatClock(audioEl.currentTime);
    musicTimeDur.textContent = formatClock(audioEl.duration);
    musicSeek.value = Math.round((audioEl.currentTime / audioEl.duration) * 1000);
  });
  audioEl.addEventListener("ended", () => stepAudioTrack(1));
  musicSeek.addEventListener("input", () => {
    if (!audioEl.duration) return;
    audioEl.currentTime = (Number(musicSeek.value) / 1000) * audioEl.duration;
  });

  if (btnUpdatesTop) {
    btnUpdatesTop.addEventListener("click", () => {
      const upd = state.host && state.host.updateInfo;
      if (upd && upd.updateAvailable) {
        switchView("host");
      }
      checkUpdatesNow();
    });
  }
  if (updateBannerInstall) updateBannerInstall.addEventListener("click", installUpdateNow);
  if (updateBannerDismiss) {
    updateBannerDismiss.addEventListener("click", async () => {
      const stamp = (state.host && state.host.updateInfo && state.host.updateInfo.releaseStamp) || "";
      if (stamp) {
        const res = await apiJson("/api/host/updates/prefs", {
          method: "POST",
          body: JSON.stringify({ dismissStamp: stamp }),
        });
        if (state.host) state.host.updateInfo = res;
      }
      renderUpdateBanner();
    });
  }

  async function pollStartupUpdateStatus() {
    try {
      const res = await apiJson("/api/host/updates");
      if (state.host) {
        state.host.updateInfo = res;
        renderUpdateBanner();
        if (state.view === "host") renderHostView();
      }
      return res;
    } catch (_) {
      return null;
    }
  }

  refreshState();
  setTimeout(async () => {
    const res = await pollStartupUpdateStatus();
    if (!res || res.status === "checking" || res.status === "idle") {
      setTimeout(pollStartupUpdateStatus, 3500);
    }
  }, 2600);
})();
