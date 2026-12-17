(() => {
  const state = {
    view: "home",
    filter: "ALL",
    gamesSystemFilter: "ALL",
    search: "",
    spotlightIdx: 0,
    selectedShowKey: null,
    selectedSeason: null,
    host: null,
    items: [],
    activeVideo: null,
    activeGame: null,
    arcadeMuted: false,
    arcadeGamepadTimer: null,
    arcadeListeningBtn: null,
    videoQueue: [],
    activeTrack: null,
    audioQueue: [],
    activeDetailItem: null,
    activeMetaItem: null,
    activeSubItem: null,
    ccEnabled: true,
    subRecognition: null,
    metaTab: "search",
    browseCurrentPath: "",
    browseParentPath: null,
    progressTimer: null,
    lastAutoPlayHash: "",
    nativeRetroArch: { installed: false, cores: [] },
    arcadeSys: "nes",
    arcadeCoreId: "nestopia",
    arcadeFfActive: false,
    arcadeRewindActive: false,
    arcadeMenuOpen: false,
    arcadeStarted: false,
    arcadeClosing: false,
    arcadeAutoSaveTimer: null,
    profileSetupPrompted: false,
    statsProfileId: "ALL",
    webVideoSessionId: "",
    lastVideoSampleMs: 0,
    webTranscodePreset: "direct",
    webTranscodeOffsetSec: 0,
    webTranscodeAutoRetried: false,
    drcMode: "off",
    idleOptPollTimer: null,
    dvr: null,
    dvrTab: "channels",
    dvrGroupFilter: "ALL",
    hdhrDevices: [],
    activeLiveChannel: null,
    folderPickerMode: "media",
    iptvUploadedText: "",
    iptvUploadedFileName: "",
    iptvUploadedXmltv: "",
    usbCoax: null,
    usbCoaxScanning: false,
    usbCoaxScanFileText: "",
    usbCoaxPreviewId: "",
    usbCoaxPreviewText: "",
    usbCoaxShowConvert: false,
    usbCoaxForm: {
      deviceId: "",
      standard: "ATSC",
      country: "US",
      freqMhz: "",
      channelName: "",
      fileName: "usb_coax_antenna.m3u",
      autoImport: true,
    },
  };

  const CONTENT_RATING_OPTIONS = ["G", "PG", "PG-13", "R", "NC-17"];
  const CONTENT_RATING_RANKS = { G: 1, PG: 2, "PG-13": 3, R: 4, "NC-17": 5 };

  function normalizeContentRating(raw) {
    const s = String(raw || "").trim().toUpperCase();
    if (!s || ["N/A", "NA", "NONE", "UNRATED", "NOT RATED", "NR", "UNKNOWN"].includes(s)) return "";
    const compact = s.replace(/\s+/g, "").replace(/_/g, "-");
    if (["G", "TV-Y", "TV-Y7", "TV-Y7-FV", "TV-G", "APPROVED", "PASSED"].includes(compact)) return "G";
    if (["PG", "TV-PG", "GP", "M/PG"].includes(compact)) return "PG";
    if (["PG-13", "PG13", "TV-14", "TV14"].includes(compact)) return "PG-13";
    if (["R", "TV-MA", "TVMA", "M"].includes(compact)) return "R";
    if (["NC-17", "NC17", "X", "AO"].includes(compact)) return "NC-17";
    return "";
  }

  function getHostProfiles() {
    const list = (state.host && Array.isArray(state.host.profiles) && state.host.profiles.length)
      ? state.host.profiles
      : [{ id: "main", name: "Main", maxRating: "NC-17", avatarColorHex: "#00E5FF", isDefault: true }];
    return list;
  }

  function getActiveProfile() {
    const list = getHostProfiles();
    const activeId = state.host && state.host.activeProfileId;
    return list.find((p) => p.id === activeId) || list[0];
  }

  function isAllowedByActiveProfile(item) {
    const prof = getActiveProfile();
    const maxNorm = normalizeContentRating(prof && prof.maxRating) || "NC-17";
    const limitRank = CONTENT_RATING_RANKS[maxNorm] || 5;
    if (limitRank >= 5) return true;
    const itemNorm = normalizeContentRating(item && item.contentRating);
    if (!itemNorm) return true;
    return (CONTENT_RATING_RANKS[itemNorm] || 0) <= limitRank;
  }

  const viewEl = document.getElementById("view-container");
  const searchInput = document.getElementById("search-input");
  const toastEl = document.getElementById("toast");
  const btnUpdatesTop = document.getElementById("btn-updates-top");
  const btnDvrHdrPill = document.getElementById("btn-dvr-hdr-pill");
  const dvrHdrText = document.getElementById("dvr-hdr-text");
  const btnUnifiedHdrPill = document.getElementById("btn-unified-hdr-pill");
  const unifiedHdrText = document.getElementById("unified-hdr-text");
  const btnOptHdrPill = document.getElementById("btn-opt-hdr-pill");
  const optHdrText = document.getElementById("opt-hdr-text");
  const hostProtoBadge = document.getElementById("host-proto-badge");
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
  const theaterRecBtn = document.getElementById("theater-rec-btn");
  const theaterStageRecPill = document.getElementById("theater-stage-rec-pill");
  const theaterStageRecText = document.getElementById("theater-stage-rec-text");
  const theaterFavBtn = document.getElementById("theater-fav-btn");
  const theaterWatchedBtn = document.getElementById("theater-watched-btn");
  const theaterQuality = document.getElementById("theater-quality");
  const theaterSpeed = document.getElementById("theater-speed");
  const theaterDrc = document.getElementById("theater-drc");
  const theaterCcBtn = document.getElementById("theater-cc-btn");
  const theaterEditSubsBtn = document.getElementById("theater-edit-subs-btn");
  const theaterFitBtn = document.getElementById("theater-fit-btn");
  const theaterNextBtn = document.getElementById("theater-next-btn");
  const theaterSyncStatus = document.getElementById("theater-sync-status");

  // IPTV & DVR modals
  const iptvImportModal = document.getElementById("iptv-import-modal");
  const iptvSrcName = document.getElementById("iptv-src-name");
  const iptvM3uUrl = document.getElementById("iptv-m3u-url");
  const iptvXmltvUrl = document.getElementById("iptv-xmltv-url");
  const iptvFileInput = document.getElementById("iptv-file-input");
  const iptvFileLabel = document.getElementById("iptv-file-label");
  const iptvEpgFileInput = document.getElementById("iptv-epg-file-input");
  const iptvRawContent = document.getElementById("iptv-raw-content");
  const dvrScheduleModal = document.getElementById("dvr-schedule-modal");
  const dvrSchedChannel = document.getElementById("dvr-sched-channel");
  const dvrSchedTitle = document.getElementById("dvr-sched-title");
  const dvrSchedStart = document.getElementById("dvr-sched-start");
  const dvrSchedDuration = document.getElementById("dvr-sched-duration");

  // Arcade emulator elements
  const arcadeModal = document.getElementById("arcade-modal");
  const arcadeSysBadge = document.getElementById("arcade-sys-badge");
  const arcadeEngineBadge = document.getElementById("arcade-engine-badge");
  const arcadeTitleEl = document.getElementById("arcade-title");
  const arcadeSubtitleEl = document.getElementById("arcade-subtitle");
  const arcadeGamepadPill = document.getElementById("arcade-gamepad-pill");
  const arcadeMount = document.getElementById("arcade-mount");
  const arcadeStage = document.getElementById("arcade-stage");
  const arcadeBindsHint = document.getElementById("arcade-binds-hint");
  const arcadeStatusText = document.getElementById("arcade-status-text");
  const arcadeMuteBtn = document.getElementById("arcade-mute-btn");
  const arcadeCoreSelect = document.getElementById("arcade-core-select");
  const arcadeShaderSelect = document.getElementById("arcade-shader-select");
  const arcadeSlotSelect = document.getElementById("arcade-slot-select");
  const arcadeFfBtn = document.getElementById("arcade-ff-btn");
  const arcadeRewindBtn = document.getElementById("arcade-rewind-btn");
  const arcadeCheatsBtn = document.getElementById("arcade-cheats-btn");
  const arcadeMenuBtn = document.getElementById("arcade-menu-btn");
  const arcadeNativeRaBtn = document.getElementById("arcade-native-ra-btn");
  const cheatsModal = document.getElementById("cheats-modal");
  const cheatsListEl = document.getElementById("cheats-list");
  const cheatDescInput = document.getElementById("cheat-desc-input");
  const cheatCodeInput = document.getElementById("cheat-code-input");
  const keybindsModal = document.getElementById("keybinds-modal");
  const keybindsGrid = document.getElementById("keybinds-grid");

  // Audio elements
  const musicDock = document.getElementById("music-dock");
  const musicDockArt = document.getElementById("music-dock-art");
  const audioEl = document.getElementById("audio-player");
  const musicDockTitle = document.getElementById("music-dock-title");
  const musicDockSub = document.getElementById("music-dock-sub");
  const musicPlayPause = document.getElementById("music-play-pause");
  const musicSeek = document.getElementById("music-seek");
  const musicTimeCur = document.getElementById("music-time-cur");
  const musicTimeDur = document.getElementById("music-time-dur");
  const musicVolume = document.getElementById("music-volume");
  const musicDrcBtn = document.getElementById("music-drc-btn");

  // Modals
  const qrModal = document.getElementById("qr-modal");
  const qrModalBody = document.getElementById("qr-modal-body");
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
  const detailCreateSubsBtn = document.getElementById("detail-create-subs-btn");
  const detailHostSources = document.getElementById("detail-host-sources");
  const detailGenres = document.getElementById("detail-genres");

  // Create / Edit Subtitles modal
  const subtitleModal = document.getElementById("subtitle-modal");
  const subModalTitle = document.getElementById("sub-modal-title");
  const subModalSubtitle = document.getElementById("sub-modal-subtitle");
  const subAutoGenBtn = document.getElementById("sub-auto-gen-btn");
  const subDictateBtn = document.getElementById("sub-dictate-btn");
  const subFileInput = document.getElementById("sub-file-input");
  const subUseTimeBtn = document.getElementById("sub-use-time-btn");
  const subStatusText = document.getElementById("sub-status-text");
  const subCueStart = document.getElementById("sub-cue-start");
  const subCueEnd = document.getElementById("sub-cue-end");
  const subCueText = document.getElementById("sub-cue-text");
  const subAddCueBtn = document.getElementById("sub-add-cue-btn");
  const subEditorTextarea = document.getElementById("sub-editor-textarea");
  const subDeleteBtn = document.getElementById("sub-delete-btn");
  const subSaveBtn = document.getElementById("sub-save-btn");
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
  const metaEditContentRating = document.getElementById("meta-edit-content-rating");
  const metaEditGenres = document.getElementById("meta-edit-genres");
  const metaEditCast = document.getElementById("meta-edit-cast");
  const metaEditOverview = document.getElementById("meta-edit-overview");

  // Profiles modal
  const btnProfileTop = document.getElementById("btn-profile-top");
  const topProfileDot = document.getElementById("top-profile-dot");
  const topProfileName = document.getElementById("top-profile-name");
  const topProfileRating = document.getElementById("top-profile-rating");
  const profileModal = document.getElementById("profile-modal");
  const profileModalList = document.getElementById("profile-modal-list");
  const profileNewName = document.getElementById("profile-new-name");
  const profileNewRating = document.getElementById("profile-new-rating");
  const profileCreateBtn = document.getElementById("profile-create-btn");
  const profileQuickPg13Btn = document.getElementById("profile-quick-pg13-btn");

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

  const _prefetchedImgSet = new Set();

  function fastImgUrl(url, width = 480) {
    const raw = String(url || "").trim();
    if (!raw) return "";
    if (!/^https?:\/\//i.test(raw)) return raw;
    let out = raw;
    if (/^http:\/\//i.test(out) && /(media-amazon\.com|imdb\.com|tmdb\.org|tvmaze\.com)/i.test(out)) {
      out = "https://" + out.slice(7);
    }
    if (out.includes("media-amazon.com") || out.includes("._V1_")) {
      return out.replace(/\._V1_[^/]*?(\.\w+)$/i, `._V1_UX${width}_$1`);
    }
    if (width <= 540) {
      out = out.replace(/^(https?:\/\/image\.tmdb\.org\/t\/p\/)(original|w780|w1280)(\/.+)$/i, "$1w500$3");
    }
    return out;
  }

  function prefetchImageUrls(urls, width = 480) {
    (urls || []).slice(0, 28).forEach((raw) => {
      const u = fastImgUrl(raw, width);
      if (!u || _prefetchedImgSet.has(u)) return;
      _prefetchedImgSet.add(u);
      const img = new Image();
      img.decoding = "async";
      img.src = u;
    });
  }

  function getEpisodeImageUrl(item, showPoster) {
    if (!item) return "";
    const sPoster = showPoster || item.seriesPosterUrl || "";
    const sPosterNorm = fastImgUrl(sPoster, 480);
    const bd = (item.backdropUrl || "").trim();
    if (bd && bd !== sPoster && fastImgUrl(bd, 480) !== sPosterNorm) return fastImgUrl(bd, 480);
    const p = (item.posterUrl || "").trim();
    if (p && /^https?:\/\//i.test(p) && p !== sPoster && fastImgUrl(p, 480) !== sPosterNorm) return fastImgUrl(p, 480);
    return "";
  }

  function svgIcon(kind, size = 16) {
    const p = `width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"`;
    switch (kind) {
      case "play":
        return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><polygon points="6 4 20 12 6 20 6 4"/></svg>`;
      case "pause":
        return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>`;
      case "film":
        return `<svg ${p}><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 8h4M3 16h4M17 8h4M17 16h4M7 12h10"/></svg>`;
      case "tv":
        return `<svg ${p}><rect x="2" y="7" width="20" height="14" rx="2.5"/><path d="m17 2-5 5-5-5"/></svg>`;
      case "music":
        return `<svg ${p}><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>`;
      case "game":
        return `<svg ${p}><rect x="2" y="6" width="20" height="12" rx="4"/><path d="M6 12h4M8 10v4"/><circle cx="16" cy="11" r="1"/><circle cx="18" cy="13" r="1"/></svg>`;
      case "heart":
        return `<svg ${p}><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>`;
      case "heartFill":
        return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>`;
      case "edit":
        return `<svg ${p}><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg>`;
      case "info":
        return `<svg ${p}><circle cx="12" cy="12" r="9"/><path d="M12 16v-4M12 8h.01"/></svg>`;
      case "check":
        return `<svg ${p} stroke-width="2.6"><path d="M20 6 9 17l-5-5"/></svg>`;
      case "folder":
        return `<svg ${p}><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/></svg>`;
      case "star":
        return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg>`;
      case "qr":
        return `<svg ${p}><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><path d="M14 14h3v3h-3zM18 18h3v3h-3zM14 20h2"/></svg>`;
      case "cc":
        return `<svg ${p}><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M10 9.5a2 2 0 0 0-3.2 1.5v2a2 2 0 0 0 3.2 1.5"/><path d="M17 9.5a2 2 0 0 0-3.2 1.5v2a2 2 0 0 0 3.2 1.5"/></svg>`;
      default:
        return `<svg ${p}><circle cx="12" cy="12" r="8"/></svg>`;
    }
  }

  function itemIconKind(item) {
    if (!item) return "film";
    if (isAudio(item)) return "music";
    if (isGame(item)) return "game";
    if (isShowOrEpisode(item)) return "tv";
    return "film";
  }

  function posterFallbackHtml(title, kind) {
    return `
      <div class="poster-fallback">
        <div class="poster-fallback-icon">${svgIcon(kind || "film", 22)}</div>
        <div class="poster-fallback-title">${escapeHtml(title || "Media")}</div>
      </div>
    `;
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
    if (!res.ok) {
      let msg = `HTTP ${res.status}`;
      try {
        const errBody = await res.json();
        if (errBody && (errBody.error || errBody.message)) {
          msg = errBody.error || errBody.message;
        }
      } catch (_) {}
      throw new Error(msg);
    }
    return res.json();
  }

  function stopIdleOptPolling() {
    if (state.idleOptPollTimer) {
      clearInterval(state.idleOptPollTimer);
      state.idleOptPollTimer = null;
    }
  }

  function formatOptStateInfo(opt) {
    const st = String((opt && opt.state) || "disabled");
    switch (st) {
      case "transcoding":
        return { label: "Transcoding (Idle)", cls: "ready" };
      case "streaming_paused":
        return { label: "Paused (Stream Active)", cls: "warn" };
      case "cooldown": {
        const rem = Number(opt && opt.cooldownRemainingSec) || 0;
        return { label: rem > 0 ? `Cooldown (${rem}s)` : "Cooldown", cls: "warn" };
      }
      case "scanning":
        return { label: "Scanning Library", cls: "ready" };
      case "idle_complete":
        return { label: "Library Optimized", cls: "ready" };
      case "idle":
        return { label: "Idle Ready", cls: "ready" };
      case "unsupported":
        return { label: "Unsupported", cls: "err" };
      default:
        return { label: "Disabled", cls: "" };
    }
  }

  function renderIdleOptLiveHtml(tc) {
    const opt = (tc && tc.idleOptimize) || {};
    const stInfo = formatOptStateInfo(opt);
    const encName = opt.resolvedEncoder || "";
    const encKind = opt.resolvedKind || "";
    const encCodec = opt.resolvedCodec ? String(opt.resolvedCodec).toUpperCase() : "";
    const encBadge = encName
      ? `${encKind ? `${encKind} · ` : ""}${encCodec ? `${encCodec} ` : ""}(${encName})`
      : "No matching encoder";
    const pct = Math.max(0, Math.min(100, Number(opt.progressPct) || 0));
    const savedBytes = Number(opt.savedBytes) || 0;
    const savedText = savedBytes > 0 ? (formatSize(savedBytes) || `${Math.round(savedBytes / 1024)} KB`) : "0 MB";
    const converted = Number(opt.convertedCount) || 0;
    const queued = Number(opt.h264QueuedCount) || 0;
    const msg = opt.lastError || opt.lastMessage || (opt.disabledReason || "Idle optimization checks for H.264 videos when no streams are active.");

    return `
      <div class="opt-status-top">
        <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
          <span class="version-pill ${stInfo.cls}">${escapeHtml(stInfo.label)}</span>
          <span style="font-size:11.5px;color:var(--text-sec)">Encoder: <strong style="color:var(--text)">${escapeHtml(encBadge)}</strong></span>
        </div>
        <span style="font-size:11px;color:var(--text-muted)">${opt.activeStreams > 0 ? `${opt.activeStreams} stream active` : "0 active streams"}</span>
      </div>
      ${(opt.state === "transcoding" || opt.currentItemTitle) ? `
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;font-size:12px">
          <span style="color:var(--text);font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(opt.currentItemTitle || opt.currentFile || "Encoding...")}</span>
          <span style="color:var(--accent);font-weight:800;flex-shrink:0">${pct.toFixed(1)}%</span>
        </div>
        <div class="opt-progress-track">
          <div class="opt-progress-fill" style="width:${pct}%"></div>
        </div>
      ` : ""}
      <div class="opt-metrics-row">
        <span>Converted: <strong>${converted}</strong></span>
        <span>Space Saved: <strong style="color:var(--accent-2)">${escapeHtml(savedText)}</strong></span>
        <span>H.264 Queue: <strong>${queued}</strong></span>
      </div>
      <div style="font-size:11.5px;color:${opt.lastError ? "var(--coral)" : "var(--text-sec)"};line-height:1.4">
        ${escapeHtml(msg)}
      </div>
    `;
  }

  function isOptimizerCpuEncoder(opt) {
    if (!opt) return false;
    const kind = String(opt.resolvedKind || "").toUpperCase();
    if (kind === "CPU") return true;
    const enc = String(opt.resolvedEncoder || "").toLowerCase();
    return enc.startsWith("libx265") || enc.includes("svtav1") || enc.includes("rav1e") || enc.includes("libaom");
  }

  function updateHeaderOptimizerPill(tc) {
    if (!btnOptHdrPill || !optHdrText) return;
    const t = tc || (state.host && state.host.transcode) || {};
    const opt = t.idleOptimize || {};
    const effSupported = t.efficiencySupported !== undefined
      ? !!t.efficiencySupported
      : !!(t.ffmpegAvailable && (t.supportsHevc || t.supportsAv1));
    const st = String(opt.state || (opt.configuredEnabled ? "idle" : "disabled"));
    const isCpu = isOptimizerCpuEncoder(opt);
    const kindLabel = isCpu ? "CPU" : (opt.resolvedKind ? String(opt.resolvedKind).toUpperCase() : "GPU");
    const codecLabel = opt.resolvedCodec
      ? String(opt.resolvedCodec).toUpperCase()
      : ((opt.targetCodec && opt.targetCodec !== "auto") ? String(opt.targetCodec).toUpperCase() : "AV1/HEVC");
    const pct = Math.max(0, Math.min(100, Math.round(Number(opt.progressPct) || 0)));

    btnOptHdrPill.classList.remove("idle", "active-cpu", "active-gpu", "paused", "unsupported");

    if (st === "transcoding") {
      btnOptHdrPill.classList.add(isCpu ? "active-cpu" : "active-gpu");
      optHdrText.textContent = `${kindLabel} \u2192 ${codecLabel} ${pct}%`;
      const itemLabel = opt.currentItemTitle || opt.currentFile || "video";
      btnOptHdrPill.title = `${kindLabel} background transcoding to ${codecLabel} active: ${itemLabel} (${pct}%)`;
    } else if (st === "streaming_paused") {
      btnOptHdrPill.classList.add("paused");
      optHdrText.textContent = "BG Transcode Paused";
      btnOptHdrPill.title = `Background transcoding paused while ${opt.activeStreams || 1} stream active`;
    } else if (st === "cooldown") {
      btnOptHdrPill.classList.add("paused");
      const rem = Number(opt.cooldownRemainingSec) || 0;
      optHdrText.textContent = rem > 0 ? `BG Cooldown ${rem}s` : "BG Cooldown";
      btnOptHdrPill.title = "Waiting for post-stream cooldown before resuming background optimization";
    } else if (st === "scanning") {
      btnOptHdrPill.classList.add("idle");
      optHdrText.textContent = "Scanning H.264...";
      btnOptHdrPill.title = "Scanning library for H.264 videos to convert";
    } else if (!effSupported || st === "unsupported") {
      btnOptHdrPill.classList.add("unsupported");
      optHdrText.textContent = "AV1/HEVC: N/A";
      btnOptHdrPill.title = t.efficiencyDisabledReason || opt.disabledReason || "HEVC / AV1 encoders unavailable";
    } else if (opt.configuredEnabled || opt.enabled) {
      btnOptHdrPill.classList.add("idle");
      optHdrText.textContent = `${kindLabel} ${codecLabel}: Idle`;
      btnOptHdrPill.title = `Background ${kindLabel} optimizer enabled (${opt.resolvedEncoder || codecLabel}) — active only when not streaming`;
    } else {
      optHdrText.textContent = "BG AV1/HEVC: Off";
      btnOptHdrPill.title = "Background AV1 / HEVC transcoding is off — click to configure in Settings";
    }
  }

  function updateIdleOptLiveDom(tc) {
    if (!tc) return;
    if (state.host) state.host.transcode = tc;
    updateHeaderOptimizerPill(tc);
    const box = document.getElementById("idle-opt-live-box");
    if (box) box.innerHTML = renderIdleOptLiveHtml(tc);
    const stopBtn = document.getElementById("cfg-opt-stop-btn");
    const opt = tc.idleOptimize || {};
    if (stopBtn) {
      stopBtn.classList.toggle("hidden", opt.state !== "transcoding");
    }
  }

  async function loadDvrState(shouldRender = false) {
    try {
      const dvrData = await apiJson("/api/dvr/state");
      state.dvr = dvrData;
      if (dvrData && dvrData.usbTuner) {
        state.usbCoax = dvrData.usbTuner;
        const devs = (dvrData.usbTuner && (dvrData.usbTuner.tuners || dvrData.usbTuner.devices)) || [];
        if (devs.length && !state.usbCoaxForm.deviceId) {
          state.usbCoaxForm.deviceId = devs[0].id || "";
          const defStd = devs[0].defaultStandard || (Array.isArray(devs[0].supportedStandards) && devs[0].supportedStandards[0]) || "";
          if (defStd) state.usbCoaxForm.standard = defStd;
        }
      }
      if (state.host) {
        state.host.dvrSummary = {
          iptvChannelCount: (dvrData.channels || []).length,
          activeDvrCount: dvrData.activeRecordingCount || 0,
          scheduledDvrCount: dvrData.scheduledCount || 0,
          dvrStorage: dvrData.storage || {},
        };
      }
      updateSidebarCounters();
      updateTheaterRecButtonState();
      if (shouldRender && state.view === "dvr") {
        renderDvrView();
      }
    } catch (_) {}
  }

  function startIdleOptPolling() {
    if (state.idleOptPollTimer) return;
    state.idleOptPollTimer = setInterval(async () => {
      if (document.hidden) return;
      try {
        const tc = await apiJson("/api/transcode/capabilities");
        updateIdleOptLiveDom(tc);
      } catch (_) {}
      const dvrActive = (state.dvr && state.dvr.activeRecordingCount > 0)
        || (state.host && state.host.dvrSummary && state.host.dvrSummary.activeDvrCount > 0);
      if (state.view === "dvr" || dvrActive) {
        loadDvrState(state.view === "dvr");
      }
    }, 3000);
  }

  async function refreshNativeRetroArch() {
    try {
      const ra = await apiJson("/api/retroarch/cores");
      if (ra && typeof ra === "object") {
        state.nativeRetroArch = ra;
      }
    } catch (_) {
      state.nativeRetroArch = { installed: false, cores: [] };
    }
  }

  async function refreshState() {
    try {
      const data = await apiJson("/api/host/state");
      state.host = data;
      state.items = data.items || [];
      await refreshNativeRetroArch();
      await loadDvrState(false);
      updateSidebarCounters();
      renderUpdateBanner();
      renderCurrentView();
      if (profileModal && !profileModal.classList.contains("hidden")) {
        renderProfileModalList();
      }
      if (!state.profileSetupPrompted && data && data.profileSetupCompleted === false) {
        state.profileSetupPrompted = true;
        openProfileModal(true);
      }
      if (state.activeDetailItem) {
        const updated = state.items.find((x) => x.id === state.activeDetailItem.id);
        if (updated) {
          state.activeDetailItem = updated;
          populateDetailModal(updated);
        }
      }
      handleHashAutoPlay();
    } catch (err) {
      showToast("Failed to load host state");
    }
  }

  function handleHashAutoPlay() {
    const rawHash = window.location.hash || "";
    const match = rawHash.match(/play=([^&]+)/i);
    if (!match) return;
    if (rawHash === state.lastAutoPlayHash) return;
    const targetId = decodeURIComponent(match[1] || "").trim();
    if (!targetId || !state.items.length) return;
    const item = state.items.find((it) => it.id === targetId);
    if (!item) return;

    state.lastAutoPlayHash = rawHash;
    const timeMatch = rawHash.match(/[?&#]t=([0-9.]+)/i);
    const seekSec = timeMatch ? Number(timeMatch[1]) : NaN;
    const playTarget = { ...item };
    if (!Number.isNaN(seekSec) && seekSec > 2) {
      playTarget.playbackPositionMs = Math.round(seekSec * 1000);
      if (playTarget.watchStatus === "WATCHED") {
        playTarget.watchStatus = "IN_PROGRESS";
      }
    }
    try {
      if (window.history && window.history.replaceState) {
        window.history.replaceState(null, "", window.location.pathname + window.location.search);
      }
    } catch (_) {}
    playMedia(playTarget, state.items);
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
        btnUpdatesTop.textContent = "Update Ready";
      } else {
        btnUpdatesTop.classList.remove("has-update");
        btnUpdatesTop.textContent = `Updates v${(state.host && state.host.version) || "2.2.0"}`;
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
      if (state.view === "settings") renderSettingsView();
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
      if (!isAllowedByActiveProfile(item)) return false;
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

  function isSubtitlable(item) {
    return !!item && (item.mediaType === "MOVIE" || item.mediaType === "EPISODE" || item.mediaType === "VIDEO") && !detectRomSystem(item);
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
      const sPoster = fastImgUrl(ep.seriesPosterUrl || ep.posterUrl || "", 440);
      if (!g.posterUrl && sPoster) g.posterUrl = sPoster;
      if (!g.backdropUrl && (ep.backdropUrl || ep.posterUrl)) g.backdropUrl = fastImgUrl(ep.backdropUrl || ep.posterUrl, 520);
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
    const visibleItems = state.items.filter(isAllowedByActiveProfile);
    document.getElementById("count-movies").textContent = visibleItems.filter(isMovieOrVideo).length;
    const allShowEps = visibleItems.filter(isShowOrEpisode);
    const showGroups = buildShowGroups(allShowEps);
    document.getElementById("count-shows").textContent = showGroups.length || allShowEps.length;
    document.getElementById("count-music").textContent = visibleItems.filter(isAudio).length;
    const gamesEl = document.getElementById("count-games");
    if (gamesEl) gamesEl.textContent = visibleItems.filter(isGame).length;
    const dvrEl = document.getElementById("count-dvr");
    const dvrRecDot = document.getElementById("sidebar-dvr-rec-dot");
    const dvrSum = (state.host && state.host.dvrSummary) || {};
    const dvrChCount = state.dvr ? (state.dvr.channels || []).length : (dvrSum.iptvChannelCount || 0);
    const activeRecs = state.dvr && Array.isArray(state.dvr.recordings)
      ? state.dvr.recordings.filter((r) => String(r.status || "").toUpperCase() === "RECORDING")
      : [];
    const dvrRecCount = state.dvr
      ? Math.max(Number(state.dvr.activeRecordingCount || 0), activeRecs.length)
      : Number(dvrSum.activeDvrCount || 0);
    if (dvrEl) dvrEl.textContent = dvrChCount;
    if (dvrRecDot) {
      dvrRecDot.classList.toggle("hidden", dvrRecCount <= 0);
      dvrRecDot.title = dvrRecCount > 0 ? `${dvrRecCount} active DVR recording(s)` : "DVR Recording Active";
    }
    if (btnDvrHdrPill && dvrHdrText) {
      btnDvrHdrPill.classList.toggle("hidden", dvrRecCount <= 0);
      if (dvrRecCount > 0) {
        dvrHdrText.textContent = dvrRecCount > 1 ? `REC (${dvrRecCount})` : "REC";
        const activeNames = activeRecs
          .map((r) => r.title || r.channelName || "Channel")
          .filter(Boolean)
          .slice(0, 3)
          .join(", ");
        btnDvrHdrPill.title = activeNames
          ? `Recording: ${activeNames} — Click to open DVR`
          : `${dvrRecCount} DVR recording(s) active — Click to open DVR`;
      }
    }
    const platformLabel = ((state.host && state.host.hostPlatform) || "PC").toUpperCase();
    const subEl = document.getElementById("brand-platform-sub");
    if (subEl) subEl.textContent = `${platformLabel} MEDIA STUDIO`;
    if (hostProtoBadge) {
      hostProtoBadge.textContent = state.host && state.host.httpsActive ? "HTTPS" : "HTTP";
    }
    const lan = (state.host && state.host.lanUrls && state.host.lanUrls[0]) || "http://127.0.0.1:8765";
    document.getElementById("sidebar-lan-url").textContent = lan;
    const tsSideEl = document.getElementById("sidebar-tailscale-url");
    if (tsSideEl) {
      if (state.host && state.host.remoteAccessTailscaleEnabled) {
        if (state.host.tailscaleUrl) {
          tsSideEl.textContent = `TS: ${state.host.tailscaleUrl}`;
          tsSideEl.style.color = "var(--accent-2)";
        } else {
          tsSideEl.textContent = state.host.tailscaleInstalled ? "TS: Login required" : "TS: Not installed";
          tsSideEl.style.color = "var(--gold)";
        }
        tsSideEl.classList.remove("hidden");
      } else {
        tsSideEl.classList.add("hidden");
      }
    }
    const qCodeEl = document.getElementById("sidebar-quick-code");
    if (qCodeEl) {
      qCodeEl.textContent = state.host && state.host.quickCode ? formatSixDigit(state.host.quickCode) : "------";
    }
    const prof = getActiveProfile();
    if (topProfileDot) {
      topProfileDot.textContent = (prof.name || "M").trim().charAt(0).toUpperCase();
      if (prof.avatarColorHex) topProfileDot.style.background = prof.avatarColorHex;
    }
    if (topProfileName) topProfileName.textContent = prof.name || "Main";
    if (topProfileRating) {
      const r = normalizeContentRating(prof.maxRating) || "NC-17";
      topProfileRating.textContent = r;
      topProfileRating.classList.toggle("restricted", r !== "NC-17");
    }
    updateHeaderOptimizerPill(state.host && state.host.transcode);
    updateHeaderUnifiedPill(state.host);
  }

  function itemApiActionBase(item) {
    if (item && item.isFederatedPeer && item.originServerId && item.originItemId) {
      return `/api/peer/${encodeURIComponent(item.originServerId)}/items/${encodeURIComponent(item.originItemId)}`;
    }
    return `/api/items/${encodeURIComponent(item ? item.id : "")}`;
  }

  function updateHeaderUnifiedPill(host) {
    if (!btnUnifiedHdrPill || !unifiedHdrText) return;
    const u = (host && host.unified) || {};
    const total = Number((u && u.totalHostCount) || (host && host.unifiedHostCount) || 1);
    const enabled = u.enabled !== false;
    btnUnifiedHdrPill.classList.remove("active-cluster", "single");
    if (enabled && total > 1) {
      btnUnifiedHdrPill.classList.add("active-cluster");
      unifiedHdrText.textContent = `Unified • ${total} Hosts`;
      btnUnifiedHdrPill.title = `Unified Library active across ${total} LootStream hosts — Click to manage LAN & Tailscale peers`;
    } else {
      btnUnifiedHdrPill.classList.add("single");
      unifiedHdrText.textContent = total > 1 ? `1 Host (${total} linked)` : "Unified: 1 Host";
      btnUnifiedHdrPill.title = "Link another LootStream Host over LAN or Tailscale to unify libraries";
    }
  }

  function buildFilterBar() {
    const wrap = document.createElement("div");
    wrap.className = "filter-pills";
    const tabs = [
      { id: "ALL", label: "All" },
      { id: "UNWATCHED", label: "Unwatched" },
      { id: "FAV", label: "Favorites" },
      { id: "UNMATCHED", label: "Needs Match" },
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

  function renderContinueCard(item, queueList) {
    const prog = item.durationMs > 0 && item.playbackPositionMs > 0
      ? Math.min(100, Math.round((item.playbackPositionMs / item.durationMs) * 100))
      : 0;
    const imgSrc = item.mediaType === "EPISODE"
      ? getEpisodeImageUrl(item)
      : fastImgUrl(item.backdropUrl || item.posterUrl || "", 480);
    const subParts = [
      item.mediaType === "EPISODE" && item.seasonNumber != null
        ? `S${String(item.seasonNumber).padStart(2, "0")}E${String(item.episodeNumber || 1).padStart(2, "0")}`
        : item.releaseYear,
      item.seriesName || (item.genres || [])[0] || item.codecBadge,
    ].filter(Boolean);
    const remainMin = item.durationMs > item.playbackPositionMs
      ? Math.max(1, Math.round((item.durationMs - item.playbackPositionMs) / 60000))
      : 0;

    const card = document.createElement("div");
    card.className = "continue-card";
    card.innerHTML = `
      <div class="continue-thumb">
        ${imgSrc ? `<img src="${escapeHtml(imgSrc)}" alt="${escapeHtml(item.title)}" />` : posterFallbackHtml(item.title, itemIconKind(item))}
        <div class="continue-scrim"></div>
        <div class="poster-hover-scrim">
          <button class="poster-play-circle" title="Resume playback">${svgIcon("play", 20)}</button>
        </div>
        <span class="continue-resume-tag">${remainMin > 0 ? `${remainMin}m left` : `${prog}% watched`}</span>
        <div class="card-progress-bar"><div class="card-progress-fill" style="width:${Math.max(4, prog)}%"></div></div>
      </div>
      <div class="poster-caption">
        <div class="poster-title" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
        <div class="poster-sub">${escapeHtml(subParts.join(" · ") || "Resume watching")}</div>
      </div>
    `;
    card.addEventListener("click", () => playMedia(item, queueList));
    return card;
  }

  function renderMediaCard(item, queueList) {
    const prog = item.durationMs > 0 && item.playbackPositionMs > 0
      ? Math.min(100, Math.round((item.playbackPositionMs / item.durationMs) * 100))
      : 0;
    const kind = itemIconKind(item);
    const genreLabel = (item.genres || []).filter(Boolean).slice(0, 2).join(", ");
    const subParts = [
      item.releaseYear,
      genreLabel || item.subtitle || item.codecBadge,
      formatDuration(item.durationMs),
    ].filter(Boolean);

    const card = document.createElement("div");
    card.className = "poster-card";
    card.dataset.mediaType = item.mediaType || "MOVIE";
    const cardImg = item.mediaType === "EPISODE"
      ? getEpisodeImageUrl(item)
      : fastImgUrl(item.posterUrl || "", 440);
    const isRom = !!detectRomSystem(item);
    const hostCount = Number(item.availableHostCount || 1);
    const hostBadgeHtml = hostCount > 1
      ? `<span class="poster-host-pill multi" title="Available on ${hostCount} LootStream hosts">${hostCount} Hosts</span>`
      : (item.isFederatedPeer && item.originServerName
        ? `<span class="poster-host-pill peer" title="Streamed from ${escapeHtml(item.originServerName)} (${escapeHtml(item.peerRouteType || "LAN")})">${escapeHtml(item.originServerName)}</span>`
        : "");
    card.innerHTML = `
      <div class="poster-frame">
        ${cardImg ? `<img decoding="async" src="${escapeHtml(cardImg)}" alt="${escapeHtml(item.title)}" />` : posterFallbackHtml(item.title, kind)}
        ${item.watchStatus === "WATCHED" ? `<span class="poster-watched-dot" title="Watched">${svgIcon("check", 13)}</span>` : ""}
        ${item.communityRating
          ? `<span class="poster-corner-pill star">${svgIcon("star", 10)} ${Number(item.communityRating).toFixed(1)}</span>`
          : (item.codecBadge ? `<span class="poster-corner-pill">${escapeHtml(item.codecBadge)}</span>` : "")}
        ${hostBadgeHtml}
        <div class="poster-hover-scrim">
          <button class="poster-play-circle" title="${prog > 2 && item.watchStatus !== "WATCHED" ? "Resume" : "Play"}">${svgIcon("play", 20)}</button>
        </div>
        <div class="poster-top-actions">
          ${!isAudio(item) ? `<button class="poster-mini-action btn-fix" title="Fix Match / Edit Metadata">${svgIcon("edit", 13)}</button>` : ""}
          <button class="poster-mini-action btn-fav ${item.isFavorite ? "fav-on" : ""}" title="Toggle Favorite">${svgIcon(item.isFavorite ? "heartFill" : "heart", 13)}</button>
        </div>
        ${isRom ? `<button class="retroarch-card-chip" title="Open with RetroArch Libretro Core Loader">RetroArch</button>` : ""}
        ${prog > 1 ? `<div class="card-progress-bar"><div class="card-progress-fill" style="width:${prog}%"></div></div>` : ""}
      </div>
      <div class="poster-caption">
        <div class="poster-title" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
        <div class="poster-sub">${escapeHtml(subParts.join(" · ") || formatSize(item.fileSizeBytes) || (item.mediaType || "Media"))}</div>
      </div>
    `;

    const playFn = () => playMedia(item, queueList);
    card.querySelector(".poster-play-circle").addEventListener("click", (e) => {
      e.stopPropagation();
      playFn();
    });
    const raBtn = card.querySelector(".retroarch-card-chip");
    if (raBtn) {
      raBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        const rSys = detectRomSystem(item);
        openArcadeEmulator(item, rSys, { engineMode: "retroarch" });
      });
    }
    const fixBtn = card.querySelector(".btn-fix");
    if (fixBtn) {
      fixBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        openMetadataModal(item, "search");
      });
    }
    card.querySelector(".btn-fav").addEventListener("click", (e) => {
      e.stopPropagation();
      toggleFavorite(item);
    });
    card.addEventListener("click", () => {
      if (isAudio(item)) playFn();
      else openDetailModal(item, queueList);
    });
    return card;
  }

  function renderShowPosterCard(show) {
    const seasonCount = show.seasons.size;
    const epCount = show.items.length;
    const card = document.createElement("div");
    card.className = "poster-card show-poster-card";
    card.dataset.mediaType = "SERIES";
    card.innerHTML = `
      <div class="poster-frame">
        ${show.posterUrl ? `<img decoding="async" src="${escapeHtml(fastImgUrl(show.posterUrl, 440))}" alt="${escapeHtml(show.title)}" />` : posterFallbackHtml(show.title, "tv")}
        ${show.communityRating ? `<span class="poster-corner-pill star">${svgIcon("star", 10)} ${Number(show.communityRating).toFixed(1)}</span>` : ""}
        <span class="poster-season-pill">${seasonCount} ${seasonCount === 1 ? "Season" : "Seasons"}</span>
        <div class="poster-hover-scrim">
          <button class="poster-play-circle" title="Browse Seasons">${svgIcon("play", 20)}</button>
        </div>
        ${show.items[0] ? `
        <div class="poster-top-actions">
          <button class="poster-mini-action btn-fix" title="Fix Show Match">${svgIcon("edit", 13)}</button>
        </div>` : ""}
      </div>
      <div class="poster-caption">
        <div class="poster-title" title="${escapeHtml(show.title)}">${escapeHtml(show.title)}</div>
        <div class="poster-sub">${escapeHtml([show.releaseYear, `${epCount} Episodes`, show.genres.slice(0, 1).join("")].filter(Boolean).join(" · "))}</div>
      </div>
    `;
    const openShow = () => {
      state.selectedShowKey = show.key;
      const firstSeason = Array.from(show.seasons.keys())[0];
      state.selectedSeason = firstSeason != null ? firstSeason : 1;
      if (state.view !== "shows") {
        state.view = "shows";
        document.querySelectorAll(".nav-btn").forEach((btn) => {
          btn.classList.toggle("active", btn.dataset.view === "shows");
        });
      }
      renderShowsView();
    };
    card.addEventListener("click", openShow);
    const fixBtn = card.querySelector(".btn-fix");
    if (fixBtn && show.items[0]) {
      fixBtn.addEventListener("click", (e) => {
        e.stopPropagation();
        openMetadataModal(show.items[0], "search");
      });
    }
    return card;
  }

  function renderHomeView() {
    const movies = filteredItems(isMovieOrVideo);
    const shows = filteredItems(isShowOrEpisode);
    const showGroups = buildShowGroups(shows);
    const games = filteredItems(isGame);
    const music = filteredItems(isAudio);
    const continueList = filteredItems(
      (i) => i.playbackPositionMs > 5000 && i.watchStatus !== "WATCHED"
    ).sort((a, b) => (b.lastPlayedAt || 0) - (a.lastPlayedAt || 0));
    const recentVideos = filteredItems((i) => !isAudio(i))
      .sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0));

    // Build rotating spotlight pool (prioritize rich backdrop/poster items, in-progress first)
    const spotlightSeen = new Set();
    const spotlightPool = [];
    [...continueList, ...recentVideos].forEach((item) => {
      if (!spotlightSeen.has(item.id)) {
        spotlightSeen.add(item.id);
        spotlightPool.push(item);
      }
    });
    spotlightPool.sort((a, b) => {
      const aArt = (a.backdropUrl || a.posterUrl ? 2 : 0) + (!isGenericOverview(a.overview) ? 1 : 0);
      const bArt = (b.backdropUrl || b.posterUrl ? 2 : 0) + (!isGenericOverview(b.overview) ? 1 : 0);
      return bArt - aArt;
    });
    const featured = spotlightPool.slice(0, 6);

    viewEl.innerHTML = "";

    // 1. Full-Bleed Editorial Spotlight Hero
    const hero = document.createElement("section");
    hero.className = "spotlight-hero";
    if (featured.length > 0) {
      if (state.spotlightIdx >= featured.length) state.spotlightIdx = 0;
      const item = featured[state.spotlightIdx];
      const bgImg = item.backdropUrl || item.posterUrl || "";
      const isResume = item.playbackPositionMs > 5000 && item.watchStatus !== "WATCHED";
      const kickerLabel = isResume ? "CONTINUE WATCHING" : (isShowOrEpisode(item) ? "FEATURED SERIES" : isGame(item) ? "GAME SPOTLIGHT" : "FEATURED IN YOUR LIBRARY");
      const metaBadges = [
        item.communityRating ? `<span class="meta-pill-star">${svgIcon("star", 11)} ${Number(item.communityRating).toFixed(1)} IMDb</span>` : "",
        item.releaseYear ? `<span class="meta-pill-subtle">${escapeHtml(item.releaseYear)}</span>` : "",
        item.codecBadge ? `<span class="meta-pill-subtle">${escapeHtml(item.codecBadge)}</span>` : "",
        ...(item.genres || []).slice(0, 2).map((g) => `<span class="meta-pill-subtle">${escapeHtml(g)}</span>`),
      ].filter(Boolean).join("");
      const overview = !isGenericOverview(item.overview)
        ? item.overview
        : `${item.seriesName ? `${item.seriesName} — ` : ""}Ready for instant direct streaming on desktop theater and paired Android devices.`;

      hero.innerHTML = `
        ${bgImg ? `<img class="spotlight-backdrop" src="${escapeHtml(bgImg)}" alt="" />` : ""}
        <div class="spotlight-scrim"></div>
        <div class="spotlight-content">
          <div class="spotlight-kicker"><span class="spotlight-kicker-dot"></span><span>${kickerLabel}</span></div>
          <h1 class="spotlight-title">${escapeHtml(item.title)}</h1>
          ${metaBadges ? `<div class="spotlight-meta">${metaBadges}</div>` : ""}
          <p class="spotlight-overview">${escapeHtml(overview)}</p>
          <div class="spotlight-actions">
            <button class="btn-primary btn-pill" id="spotlight-play-btn">${svgIcon("play", 15)} ${isResume ? "Resume" : "Play Now"}</button>
            <button class="btn-glass btn-pill" id="spotlight-info-btn">${svgIcon("info", 15)} More Info</button>
            <button class="btn-ghost btn-pill" id="spotlight-pair-btn">${svgIcon("qr", 14)} Pair Android</button>
          </div>
        </div>
        ${featured.length > 1 ? `
        <div class="spotlight-pager">
          <button class="spotlight-arrow" id="spotlight-prev" title="Previous">&lsaquo;</button>
          ${featured.map((_, idx) => `<button class="spotlight-dot ${idx === state.spotlightIdx ? "active" : ""}" data-idx="${idx}" title="Slide ${idx + 1}"></button>`).join("")}
          <button class="spotlight-arrow" id="spotlight-next" title="Next">&rsaquo;</button>
        </div>` : ""}
      `;
      hero.querySelector("#spotlight-play-btn").addEventListener("click", () => playMedia(item, featured));
      hero.querySelector("#spotlight-info-btn").addEventListener("click", () => openDetailModal(item, featured));
      hero.querySelector("#spotlight-pair-btn").addEventListener("click", openQrModal);
      const prevBtn = hero.querySelector("#spotlight-prev");
      const nextBtn = hero.querySelector("#spotlight-next");
      if (prevBtn) prevBtn.addEventListener("click", () => {
        state.spotlightIdx = (state.spotlightIdx - 1 + featured.length) % featured.length;
        renderHomeView();
      });
      if (nextBtn) nextBtn.addEventListener("click", () => {
        state.spotlightIdx = (state.spotlightIdx + 1) % featured.length;
        renderHomeView();
      });
      hero.querySelectorAll(".spotlight-dot").forEach((dot) => {
        dot.addEventListener("click", () => {
          state.spotlightIdx = Number(dot.dataset.idx) || 0;
          renderHomeView();
        });
      });
    } else {
      hero.innerHTML = `
        <div class="spotlight-scrim"></div>
        <div class="spotlight-content">
          <div class="spotlight-kicker"><span class="spotlight-kicker-dot"></span><span>OBSIDIAN CINEMA STUDIO</span></div>
          <h1 class="spotlight-title">${escapeHtml((state.host && state.host.serverName) || "Welcome to LootStream")}</h1>
          <p class="spotlight-overview">Add your Movies, TV Shows, Games, or Music folders to populate posters, season guides, IMDb episode names, and stream seamlessly to Android or Web Theater.</p>
          <div class="spotlight-actions">
            <button class="btn-primary btn-pill" id="hero-open-folders">${svgIcon("folder", 15)} + Add Media Folder</button>
            <button class="btn-glass btn-pill" id="hero-pair-btn">${svgIcon("qr", 15)} Pair Android Device</button>
          </div>
        </div>
      `;
      hero.querySelector("#hero-open-folders").addEventListener("click", openFolderModal);
      hero.querySelector("#hero-pair-btn").addEventListener("click", openQrModal);
    }
    viewEl.appendChild(hero);

    // 2. Compact Library Quick-Jump Chips
    const quickStrip = document.createElement("div");
    quickStrip.className = "quick-strip";
    quickStrip.innerHTML = `
      <button class="quick-chip" data-nav="movies">${svgIcon("film", 14)} <strong>${movies.length}</strong> Movies</button>
      <button class="quick-chip" data-nav="shows">${svgIcon("tv", 14)} <strong>${showGroups.length}</strong> Shows (${shows.length} Eps)</button>
      <button class="quick-chip" data-nav="music">${svgIcon("music", 14)} <strong>${music.length}</strong> Tracks</button>
      <button class="quick-chip" data-nav="games">${svgIcon("game", 14)} <strong>${games.length}</strong> Games</button>
      <button class="quick-chip" id="quick-pair-chip">${svgIcon("qr", 14)} Code: <strong>${escapeHtml(formatSixDigit((state.host && state.host.quickCode) || ""))}</strong></button>
    `;
    quickStrip.querySelectorAll("[data-nav]").forEach((btn) => {
      btn.addEventListener("click", () => switchView(btn.dataset.nav));
    });
    quickStrip.querySelector("#quick-pair-chip").addEventListener("click", openQrModal);
    viewEl.appendChild(quickStrip);

    // 3. Continue Watching 16:9 Landscape Rail
    if (continueList.length > 0) {
      const sec = document.createElement("section");
      sec.innerHTML = `<div class="section-header"><h2 class="section-title">Continue Watching <span class="section-sub-count">${continueList.length}</span></h2></div>`;
      const grid = document.createElement("div");
      grid.className = "continue-grid";
      continueList.slice(0, 8).forEach((item) => grid.appendChild(renderContinueCard(item, continueList)));
      sec.appendChild(grid);
      viewEl.appendChild(sec);
    }

    // 4. Movies Poster Rail
    if (movies.length > 0) {
      const sec = document.createElement("section");
      sec.innerHTML = `
        <div class="section-header">
          <h2 class="section-title">Movies <span class="section-sub-count">${movies.length}</span></h2>
          <button class="btn-ghost btn-pill btn-sm" id="home-see-movies">See All</button>
        </div>
      `;
      sec.querySelector("#home-see-movies").addEventListener("click", () => switchView("movies"));
      const grid = document.createElement("div");
      grid.className = "poster-grid";
      movies.slice(0, 12).forEach((m) => grid.appendChild(renderMediaCard(m, movies)));
      sec.appendChild(grid);
      viewEl.appendChild(sec);
    }

    // 5. TV Shows Poster Rail
    if (showGroups.length > 0) {
      const sec = document.createElement("section");
      sec.innerHTML = `
        <div class="section-header">
          <h2 class="section-title">TV Shows <span class="section-sub-count">${showGroups.length}</span></h2>
          <button class="btn-ghost btn-pill btn-sm" id="home-see-shows">See All</button>
        </div>
      `;
      sec.querySelector("#home-see-shows").addEventListener("click", () => switchView("shows"));
      const grid = document.createElement("div");
      grid.className = "poster-grid";
      showGroups.slice(0, 12).forEach((show) => grid.appendChild(renderShowPosterCard(show)));
      sec.appendChild(grid);
      viewEl.appendChild(sec);
    }

    // 6. Games Poster Rail
    if (games.length > 0) {
      const sec = document.createElement("section");
      sec.innerHTML = `
        <div class="section-header">
          <h2 class="section-title">Games <span class="section-sub-count">${games.length}</span></h2>
          <button class="btn-ghost btn-pill btn-sm" id="home-see-games">See All</button>
        </div>
      `;
      sec.querySelector("#home-see-games").addEventListener("click", () => switchView("games"));
      const grid = document.createElement("div");
      grid.className = "poster-grid";
      games.slice(0, 12).forEach((g) => grid.appendChild(renderMediaCard(g, games)));
      sec.appendChild(grid);
      viewEl.appendChild(sec);
    }

    // 7. Music Recent Rows if library only has audio or audio exists
    if (music.length > 0 && !movies.length && !showGroups.length && !games.length) {
      const sec = document.createElement("section");
      sec.innerHTML = `<div class="section-header"><h2 class="section-title">Music Tracks <span class="section-sub-count">${music.length}</span></h2></div>`;
      const list = document.createElement("div");
      list.className = "track-list";
      music.slice(0, 15).forEach((tr) => {
        const row = document.createElement("div");
        row.className = "track-row";
        row.innerHTML = `
          <div class="track-icon">${tr.posterUrl ? `<img src="${escapeHtml(tr.posterUrl)}" alt="" />` : svgIcon("music", 18)}</div>
          <div class="track-meta">
            <div class="track-title">${escapeHtml(tr.title)}</div>
            <div class="track-sub">${escapeHtml([tr.subtitle, tr.codecBadge, formatDuration(tr.durationMs)].filter(Boolean).join(" · "))}</div>
          </div>
          <button class="btn-primary btn-pill btn-sm">${svgIcon("play", 13)} Play</button>
        `;
        row.querySelector(".btn-primary").addEventListener("click", () => playAudioTrack(tr, music));
        list.appendChild(row);
      });
      sec.appendChild(list);
      viewEl.appendChild(sec);
    }

    if (!movies.length && !showGroups.length && !games.length && !music.length) {
      const emp = document.createElement("div");
      emp.className = "empty-card";
      emp.innerHTML = `No media files found yet. Click <strong>+ Add Folder</strong> in the top bar to share your Movies, TV Shows, Games, or Music folders.`;
      viewEl.appendChild(emp);
    }
  }

  function renderMoviesView() {
    const movies = filteredItems(isMovieOrVideo, true);
    viewEl.innerHTML = "";
    const hdr = document.createElement("div");
    hdr.className = "section-header";
    hdr.innerHTML = `<h2 class="section-title">Movies &amp; Videos <span class="section-sub-count">${movies.length}</span></h2>`;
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
    grid.className = "poster-grid";
    movies.forEach((m) => grid.appendChild(renderMediaCard(m, movies)));
    viewEl.appendChild(grid);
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
        <button class="btn-ghost btn-pill" id="btn-back-all-shows">&larr; All Shows</button>
        <div style="font-size:12.5px;color:var(--text-sec)">${seasonNums.length} Seasons &middot; ${activeShow.items.length} Episodes</div>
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
      const bgHeroSrc = activeShow.backdropUrl || activeShow.posterUrl || "";
      shell.innerHTML = `
        <div class="show-detail-hero">
          ${bgHeroSrc ? `<img class="show-detail-bg" src="${escapeHtml(bgHeroSrc)}" alt="" />` : ""}
          <div class="show-detail-poster">
            ${activeShow.posterUrl ? `<img src="${escapeHtml(activeShow.posterUrl)}" alt="${escapeHtml(activeShow.title)}" />` : posterFallbackHtml(activeShow.title, "tv")}
          </div>
          <div class="show-detail-info">
            <div class="detail-badges">
              <span class="detail-badge purple">TV SERIES</span>
              ${activeShow.communityRating ? `<span class="detail-badge gold">${svgIcon("star", 11)} ${Number(activeShow.communityRating).toFixed(1)} IMDb</span>` : ""}
              ${activeShow.releaseYear ? `<span class="detail-badge">${escapeHtml(activeShow.releaseYear)}</span>` : ""}
            </div>
            <h2 class="show-detail-title">${escapeHtml(activeShow.title)}</h2>
            <div class="detail-chips">${activeShow.genres.map((g) => `<span class="detail-chip">${escapeHtml(g)}</span>`).join("")}</div>
            <p style="font-size:13.5px;color:var(--text-sec);line-height:1.55">${escapeHtml(activeShow.overview || "Select a season below to play episodes.")}</p>
            <div class="detail-action-row">
              <button class="btn-primary btn-pill" id="btn-play-season">${svgIcon("play", 14)} Play Season ${state.selectedSeason}</button>
              ${rep ? `<button class="btn-glass btn-pill btn-sm" id="btn-fix-show-match">${svgIcon("edit", 13)} Fix Show Match</button>` : ""}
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
      prefetchImageUrls(seasonEps.map((ep) => getEpisodeImageUrl(ep, activeShow.posterUrl)), 480);
      seasonEps.forEach((ep, idx) => {
        const epNum = ep.episodeNumber != null ? ep.episodeNumber : idx + 1;
        const epThumb = getEpisodeImageUrl(ep, activeShow.posterUrl);
        const prog = ep.durationMs > 0 && ep.playbackPositionMs > 0
          ? Math.min(100, Math.round((ep.playbackPositionMs / ep.durationMs) * 100))
          : 0;
        const row = document.createElement("div");
        row.className = "episode-row";
        row.innerHTML = `
          <div class="ep-thumb">
            ${epThumb ? `<img decoding="async" src="${escapeHtml(epThumb)}" alt="${escapeHtml(ep.title)}" />` : svgIcon("tv", 22)}
            <span class="ep-num-badge">E${String(epNum).padStart(2, "0")}</span>
            ${prog > 1 ? `<div class="card-progress-bar"><div class="card-progress-fill" style="width:${prog}%"></div></div>` : ""}
          </div>
          <div class="ep-body">
            <div class="ep-title">${escapeHtml(ep.title || `Episode ${epNum}`)}</div>
            <div class="ep-meta">${escapeHtml([`S${String(state.selectedSeason).padStart(2, "0")}E${String(epNum).padStart(2, "0")}`, formatDuration(ep.durationMs), ep.communityRating ? `${Number(ep.communityRating).toFixed(1)} IMDb` : "", ep.watchStatus === "WATCHED" ? "Watched" : ""].filter(Boolean).join(" · "))}</div>
            <div class="ep-overview">${escapeHtml(!isGenericOverview(ep.overview) ? ep.overview : "Click Play or Fix Match to refresh IMDb episode info.")}</div>
          </div>
          <div class="ep-actions">
            <button class="btn-primary btn-pill btn-sm ep-play-btn">${svgIcon("play", 13)} ${prog > 2 && ep.watchStatus !== "WATCHED" ? "Resume" : "Play"}</button>
            <button class="icon-square-btn ep-cc-btn ${ep.hasSubtitles ? "active" : ""}" title="${ep.hasSubtitles ? "Edit Subtitles" : "Create Subtitles"}">${svgIcon("cc", 14)}</button>
            <button class="icon-square-btn ep-info-btn" title="Episode Details">${svgIcon("info", 14)}</button>
            <button class="icon-square-btn ep-fix-btn" title="Fix Episode Match">${svgIcon("edit", 14)}</button>
          </div>
        `;
        row.querySelector(".ep-thumb").addEventListener("click", () => playMedia(ep, seasonEps));
        row.querySelector(".ep-play-btn").addEventListener("click", () => playMedia(ep, seasonEps));
        row.querySelector(".ep-cc-btn").addEventListener("click", () => openSubtitleModal(ep));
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
    hdr.innerHTML = `<h2 class="section-title">TV Shows <span class="section-sub-count">${showGroups.length} series &middot; ${episodes.length} episodes</span></h2>`;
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
    grid.className = "poster-grid";
    showGroups.forEach((show) => grid.appendChild(renderShowPosterCard(show)));
    viewEl.appendChild(grid);
  }

  function detectRomSystem(item) {
    if (!item) return "";
    const sys = String(item.romSystem || "").toLowerCase();
    if (sys === "nes" || sys === "snes") return sys;
    const badge = String(item.codecBadge || "").toUpperCase();
    if (badge === "NES") return "nes";
    if (badge === "SNES" || badge === "SFC" || badge === "SMC") return "snes";
    return "";
  }

  function renderGamesView() {
    let games = filteredItems(isGame, true);
    const allGames = games.slice();
    if (state.gamesSystemFilter === "NES") {
      games = games.filter((g) => detectRomSystem(g) === "nes");
    } else if (state.gamesSystemFilter === "SNES") {
      games = games.filter((g) => detectRomSystem(g) === "snes");
    } else if (state.gamesSystemFilter === "VIDEO") {
      games = games.filter((g) => !detectRomSystem(g));
    }

    const nesCount = allGames.filter((g) => detectRomSystem(g) === "nes").length;
    const snesCount = allGames.filter((g) => detectRomSystem(g) === "snes").length;
    const vidCount = allGames.length - nesCount - snesCount;

    viewEl.innerHTML = "";
    const hdr = document.createElement("div");
    hdr.className = "section-header";
    hdr.innerHTML = `<h2 class="section-title">Games Arcade &amp; Library <span class="section-sub-count">${games.length}</span></h2>`;
    hdr.appendChild(buildFilterBar());
    viewEl.appendChild(hdr);

    const toolbar = document.createElement("div");
    toolbar.className = "games-toolbar";
    toolbar.innerHTML = `
      <div class="games-chip-group">
        <button class="filter-chip ${state.gamesSystemFilter === "ALL" ? "active" : ""}" data-gsys="ALL">All (${allGames.length})</button>
        <button class="filter-chip ${state.gamesSystemFilter === "NES" ? "active" : ""}" data-gsys="NES">NES (${nesCount})</button>
        <button class="filter-chip ${state.gamesSystemFilter === "SNES" ? "active" : ""}" data-gsys="SNES">SNES (${snesCount})</button>
        <button class="filter-chip ${state.gamesSystemFilter === "VIDEO" ? "active" : ""}" data-gsys="VIDEO">Gameplay Videos (${vidCount})</button>
      </div>
      <div class="games-chip-group">
        <button class="btn-primary btn-pill btn-sm" id="games-join-2p-btn">Join 2P Room</button>
        <button class="btn-glass btn-pill btn-sm" id="games-open-keybinds-btn">Keyboard Binds &amp; Controllers</button>
      </div>
    `;
    toolbar.querySelectorAll("[data-gsys]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.gamesSystemFilter = btn.dataset.gsys || "ALL";
        renderGamesView();
      });
    });
    toolbar.querySelector("#games-join-2p-btn").addEventListener("click", () => openNetplayJoinModal(""));
    toolbar.querySelector("#games-open-keybinds-btn").addEventListener("click", openKeybindsModal);
    viewEl.appendChild(toolbar);

    // RetroArch Libretro Core Loader Control Panel
    const prefs = loadRetroArchPrefs();
    const nativeRa = state.nativeRetroArch || { installed: false, cores: [] };
    const nativeNes = (nativeRa.cores || []).filter((c) => c.system === "nes");
    const nativeSnes = (nativeRa.cores || []).filter((c) => c.system === "snes");
    const loaderCard = document.createElement("div");
    loaderCard.className = "retroarch-loader-card";
    loaderCard.innerHTML = `
      <div class="retroarch-loader-head">
        <div class="retroarch-title-group">
          <span class="retroarch-brand-badge">RETROARCH LIBRETRO LOADER</span>
          <span style="font-size:13px;font-weight:700;color:var(--text);">Engine &amp; Core Selection (.nes, .sfc, .smc, .zip)</span>
          ${nativeRa.installed
            ? `<span class="arcade-gamepad-pill connected">Desktop RetroArch Detected (${(nativeRa.cores || []).length} native cores)</span>`
            : `<span class="arcade-gamepad-pill">Built-in Offline Libretro WASM Active</span>`}
        </div>
        <div class="retroarch-mode-toggle">
          <button class="retroarch-mode-btn ${prefs.engineMode === "basic" ? "active" : ""}" data-eng="basic">Basic Emulation</button>
          <button class="retroarch-mode-btn ${prefs.engineMode === "retroarch" ? "active" : ""}" data-eng="retroarch">RetroArch Core Loader</button>
        </div>
      </div>
      <div class="retroarch-loader-grid ${prefs.engineMode === "basic" ? "hidden" : ""}" id="games-ra-options">
        <div class="retroarch-field">
          <label for="ra-nes-core-sel">NES Core</label>
          <select id="ra-nes-core-sel" class="arcade-select">
            <option value="nestopia" ${prefs.nesCore === "nestopia" ? "selected" : ""}>Nestopia UE (Libretro WASM - High Accuracy)</option>
            <option value="fceumm" ${prefs.nesCore === "fceumm" ? "selected" : ""}>FCEUmm (Libretro WASM - Balanced)</option>
            ${nativeNes.map((c) => `<option value="native:${escapeHtml(c.id)}" ${prefs.nesCore === "native:" + c.id ? "selected" : ""}>Desktop Native: ${escapeHtml(c.name)}</option>`).join("")}
          </select>
        </div>
        <div class="retroarch-field">
          <label for="ra-snes-core-sel">SNES Core</label>
          <select id="ra-snes-core-sel" class="arcade-select">
            <option value="snes9x" ${prefs.snesCore === "snes9x" ? "selected" : ""}>Snes9x (Libretro WASM - SuperFX / SA-1)</option>
            ${nativeSnes.map((c) => `<option value="native:${escapeHtml(c.id)}" ${prefs.snesCore === "native:" + c.id ? "selected" : ""}>Desktop Native: ${escapeHtml(c.name)}</option>`).join("")}
          </select>
        </div>
        <div class="retroarch-field">
          <label for="ra-shader-sel">Shader</label>
          <select id="ra-shader-sel" class="arcade-select">
            ${RETROARCH_SHADERS.map((s) => `<option value="${escapeHtml(s.value)}" ${prefs.shader === s.value ? "selected" : ""}>${escapeHtml(s.label)}</option>`).join("")}
          </select>
        </div>
        <div class="retroarch-field">
          <label for="ra-ff-sel">Fast-Forward</label>
          <select id="ra-ff-sel" class="arcade-select">
            <option value="2.0" ${prefs.fastForwardRatio === "2.0" ? "selected" : ""}>2.0x</option>
            <option value="3.0" ${prefs.fastForwardRatio === "3.0" ? "selected" : ""}>3.0x</option>
            <option value="4.0" ${prefs.fastForwardRatio === "4.0" ? "selected" : ""}>4.0x</option>
            <option value="0" ${prefs.fastForwardRatio === "0" ? "selected" : ""}>Unlimited</option>
          </select>
        </div>
        <button class="filter-chip ${prefs.rewindEnabled ? "active" : ""}" id="ra-rewind-toggle">Rewind: ${prefs.rewindEnabled ? "ON" : "OFF"}</button>
      </div>
    `;
    loaderCard.querySelectorAll("[data-eng]").forEach((btn) => {
      btn.addEventListener("click", () => {
        saveRetroArchPrefs({ engineMode: btn.dataset.eng });
        showToast(btn.dataset.eng === "retroarch" ? "RetroArch Core Loader active" : "Basic 1-Click Emulation active");
        renderGamesView();
      });
    });
    const nesSel = loaderCard.querySelector("#ra-nes-core-sel");
    if (nesSel) nesSel.addEventListener("change", () => saveRetroArchPrefs({ nesCore: nesSel.value }));
    const snesSel = loaderCard.querySelector("#ra-snes-core-sel");
    if (snesSel) snesSel.addEventListener("change", () => saveRetroArchPrefs({ snesCore: snesSel.value }));
    const shSel = loaderCard.querySelector("#ra-shader-sel");
    if (shSel) shSel.addEventListener("change", () => saveRetroArchPrefs({ shader: shSel.value }));
    const ffSel = loaderCard.querySelector("#ra-ff-sel");
    if (ffSel) ffSel.addEventListener("change", () => saveRetroArchPrefs({ fastForwardRatio: ffSel.value }));
    const rwBtn = loaderCard.querySelector("#ra-rewind-toggle");
    if (rwBtn) {
      rwBtn.addEventListener("click", () => {
        const next = !loadRetroArchPrefs().rewindEnabled;
        saveRetroArchPrefs({ rewindEnabled: next });
        renderGamesView();
      });
    }
    viewEl.appendChild(loaderCard);

    if (games.length === 0) {
      const emp = document.createElement("div");
      emp.className = "empty-card";
      emp.innerHTML = `No games found here yet. Drop <code>.nes</code>, <code>.sfc</code>, <code>.smc</code>, or <code>.zip</code> ROMs into any shared folder, or put gameplay videos inside a <code>Games/</code> folder.`;
      viewEl.appendChild(emp);
      return;
    }
    const grid = document.createElement("div");
    grid.className = "poster-grid";
    games.forEach((g) => grid.appendChild(renderMediaCard(g, games)));
    viewEl.appendChild(grid);
  }

  function renderMusicView() {
    const tracks = filteredItems(isAudio);
    viewEl.innerHTML = `
      <div class="section-header">
        <h2 class="section-title">Music Library <span class="section-sub-count">${tracks.length} tracks</span></h2>
        ${tracks.length > 0 ? `<button class="btn-primary btn-pill btn-sm" id="btn-play-all-music">${svgIcon("play", 13)} Play All</button>` : ""}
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
        <div class="track-icon">${tr.posterUrl ? `<img src="${escapeHtml(tr.posterUrl)}" alt="" />` : svgIcon("music", 18)}</div>
        <div class="track-meta">
          <div class="track-title">${escapeHtml(tr.title)}</div>
          <div class="track-sub">${escapeHtml([tr.subtitle, tr.codecBadge, formatDuration(tr.durationMs), formatSize(tr.fileSizeBytes)].filter(Boolean).join(" · "))}</div>
        </div>
        <button class="icon-square-btn ${tr.isFavorite ? "active" : ""}" title="Toggle Favorite">${svgIcon(tr.isFavorite ? "heartFill" : "heart", 14)}</button>
        <button class="btn-primary btn-pill btn-sm">${svgIcon("play", 13)} Listen</button>
      `;
      row.querySelector(".icon-square-btn").addEventListener("click", () => toggleFavorite(tr));
      row.querySelector(".btn-primary").addEventListener("click", () => playAudioTrack(tr, tracks));
      list.appendChild(row);
    });
    viewEl.appendChild(list);
  }

  async function toggleTailscaleRemote(enabled, triggerLogin = false) {
    try {
      const body = {};
      if (typeof enabled === "boolean") body.enabled = enabled;
      if (triggerLogin) body.login = true;
      showToast(triggerLogin ? "Checking / signing in to Tailscale..." : (enabled ? "Enabling Tailscale Remote Access..." : "Disabling Tailscale Remote Access..."));
      const res = await apiJson("/api/host/tailscale", { method: "POST", body: JSON.stringify(body) });
      if (state.host) {
        state.host.remoteAccessTailscaleEnabled = !!res.enabled;
        state.host.tailscaleInstalled = !!res.installed;
        state.host.tailscaleLoggedIn = !!res.loggedIn;
        state.host.tailscaleIp = res.tailscaleIp || "";
        state.host.tailscaleUrl = res.tailscaleUrl || "";
        state.host.tailscaleStatus = res.status || "";
        if (res.authUrl !== undefined) state.host.tailscaleAuthUrl = res.authUrl;
        if (res.downloadUrl) state.host.tailscaleDownloadUrl = res.downloadUrl;
        if (res.quickPairUri) state.host.quickPairUri = res.quickPairUri;
      }
      updateSidebarCounters();
      renderCurrentView();
      if (res.tailscaleIp) {
        showToast(`Tailscale ready at ${res.tailscaleIp}`);
      } else if (res.status) {
        showToast(res.status);
      }
      if (triggerLogin || enabled) {
        setTimeout(() => refreshState(), 1800);
      }
    } catch (_) {
      showToast("Could not update Tailscale settings");
    }
  }

  function renderHostView() {
    const host = state.host || {};
    const lanUrls = host.lanUrls || [];
    const folders = host.folders || [];
    const logs = (host.activityLog || []).slice().reverse();
    const quickCode = host.quickCode || "000000";
    const pairUri = host.quickPairUri || `lootstream://pair?url=${encodeURIComponent(lanUrls[0] || "http://127.0.0.1:8765")}&code=${quickCode}`;
    const tsEnabled = !!host.remoteAccessTailscaleEnabled;
    const tsIp = host.tailscaleIp || "";
    const tsUrl = host.tailscaleUrl || "";
    const tsAuthUrl = host.tailscaleAuthUrl || "";
    const tsDownloadUrl = host.tailscaleDownloadUrl || (host.hostPlatform === "Windows" ? "https://tailscale.com/download/windows" : "https://tailscale.com/download/linux");

    viewEl.innerHTML = `
      <div class="section-header">
        <h2 class="section-title">Folders &amp; Pairing</h2>
        <button class="btn-glass btn-pill btn-sm" id="host-open-settings-btn">Open Full Settings (HTTPS, Port, Updates)</button>
      </div>
    `;
    const openSettingsBtn = viewEl.querySelector("#host-open-settings-btn");
    if (openSettingsBtn) openSettingsBtn.addEventListener("click", () => switchView("settings"));

    const grid = document.createElement("div");
    grid.className = "panel-grid";

    // Easy Wi-Fi & Tailscale Login Card
    const pairCard = document.createElement("div");
    pairCard.className = "panel-card";
    pairCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Easy Wi-Fi &amp; Remote Android Login</h3>
        <button class="btn-ghost btn-pill btn-sm" id="host-refresh-code-btn">New Code</button>
      </div>
      <div class="easy-pair-widget">
        <div class="qr-frame">${renderQrSvg(pairUri, 148)}</div>
        <div class="easy-pair-meta">
          <span class="easy-pair-label">6-DIGIT QUICK CODE</span>
          <div class="quick-code-display">${escapeHtml(formatSixDigit(quickCode))}</div>
          <div class="quick-code-hint">Open LootStream Android, tap <strong>Connect Host</strong>, and scan this QR or enter the 6-digit code.</div>
        </div>
      </div>
      <div class="field-group" style="margin-top:6px">
        <label>Active Android LAN URLs (${host.httpsActive ? "HTTPS TLS" : "HTTP"})</label>
        ${lanUrls.map((u) => `<div class="folder-item"><code>${escapeHtml(u)}</code><button class="btn-ghost btn-pill btn-sm copy-btn" data-url="${escapeHtml(u)}">Copy</button></div>`).join("")}
      </div>
      <div class="switch-row" style="margin-top:8px">
        <label for="host-tailscale-toggle">Remote Access (Tailscale)</label>
        <input type="checkbox" id="host-tailscale-toggle" ${tsEnabled ? "checked" : ""} />
      </div>
      ${tsEnabled ? `
      <div class="field-group" style="margin-top:6px">
        <label>Tailscale Remote Endpoint</label>
        ${tsIp ? `
          <div class="folder-item"><code>${escapeHtml(tsUrl || tsIp)}</code><button class="btn-ghost btn-pill btn-sm copy-btn" data-url="${escapeHtml(tsIp)}">Copy IP</button></div>
        ` : `
          <div style="font-size:12px;color:var(--gold);line-height:1.45;margin-bottom:6px">${escapeHtml(host.tailscaleStatus || "Tailscale login required (run: sudo tailscale up)")}</div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn-glass btn-pill btn-sm" id="host-tailscale-login-btn" type="button">Check / Sign In Tailscale</button>
            ${tsAuthUrl ? `<a class="btn-ghost btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(tsAuthUrl)}" target="_blank" rel="noopener">Open Auth URL</a>` : ""}
            ${!host.tailscaleInstalled ? `<a class="btn-ghost btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(tsDownloadUrl)}" target="_blank" rel="noopener">Download Tailscale</a>` : ""}
          </div>
        `}
      </div>` : ""}
    `;
    pairCard.querySelector("#host-refresh-code-btn").addEventListener("click", refreshQuickCode);
    pairCard.querySelector("#host-tailscale-toggle").addEventListener("change", (e) => {
      toggleTailscaleRemote(!!e.target.checked, false);
    });
    const hostTsLoginBtn = pairCard.querySelector("#host-tailscale-login-btn");
    if (hostTsLoginBtn) {
      hostTsLoginBtn.addEventListener("click", () => toggleTailscaleRemote(true, true));
    }
    pairCard.querySelectorAll(".copy-btn").forEach((b) => {
      b.addEventListener("click", () => copyText(b.dataset.url));
    });
    grid.appendChild(pairCard);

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
        Duration metadata probe (ffprobe): <strong style="color:${host.ffprobeAvailable ? "var(--accent-2)" : "var(--gold)"}">${host.ffprobeAvailable ? "Available" : "Not installed (install ffmpeg for runtimes)"}</strong>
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

    grid.appendChild(renderUnifiedPeersCard());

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

  function routeBadgeHtml(routeType) {
    const rt = String(routeType || "LAN").toUpperCase();
    if (rt.includes("&")) return `<span class="route-badge dual">LAN + Tailscale</span>`;
    if (rt.includes("TAILSCALE")) return `<span class="route-badge tailscale">Tailscale</span>`;
    if (rt === "LOCAL") return `<span class="route-badge local">This Host</span>`;
    return `<span class="route-badge lan">Wi-Fi LAN</span>`;
  }

  function renderUnifiedPeersCard() {
    const host = state.host || {};
    const u = host.unified || {};
    const peers = Array.isArray(u.peers) ? u.peers : [];
    const discovered = Array.isArray(u.discovered) ? u.discovered : [];
    const enabled = u.enabled !== false;
    const dedupeEnabled = u.dedupeEnabled !== false;
    const totalHostCount = Number(u.totalHostCount || (enabled ? 1 + peers.filter((p) => p.enabled && p.status === "online").length : 1));

    const card = document.createElement("div");
    card.className = "panel-card unified-peers-card";
    card.id = "unified-peers-card";
    card.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Unified Multi-Host Library</h3>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
          <span class="version-pill ${totalHostCount > 1 ? "ready" : ""}">${totalHostCount} ${totalHostCount === 1 ? "Host" : "Hosts Combined"}</span>
          <button class="btn-primary btn-pill btn-sm unified-scan-btn" type="button">Scan LAN &amp; Tailscale</button>
        </div>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Combine libraries from multiple LootStream Host machines over local Wi-Fi or Tailscale (<code>100.x.y.z</code>) into one unified catalog.
      </div>
      <div class="switch-row">
        <label>Enable Unified Multi-Host Library</label>
        <input type="checkbox" class="unified-enabled-toggle" ${enabled ? "checked" : ""} />
      </div>
      <div class="switch-row">
        <label>Combine duplicate movies, episodes &amp; games across hosts</label>
        <input type="checkbox" class="unified-dedupe-toggle" ${dedupeEnabled ? "checked" : ""} />
      </div>
      <div class="field-group" style="margin-top:4px">
        <label>Link Another LootStream Host (LAN IP or Tailscale Address)</label>
        <div class="unified-link-grid">
          <input type="text" class="unified-manual-url" placeholder="e.g. 192.168.1.42:8765 or 100.88.12.5:8765" />
          <input type="text" class="unified-manual-code" placeholder="6-digit code or PIN" />
          <button class="btn-glass btn-pill btn-sm unified-manual-link-btn" type="button">Link Host</button>
        </div>
      </div>
      <div class="unified-discovered-wrap ${discovered.length ? "" : "hidden"}">
        <div style="font-size:11.5px;font-weight:700;color:var(--accent);letter-spacing:0.4px;margin-bottom:6px">DISCOVERED ON LAN / TAILSCALE</div>
        <div class="track-list unified-discovered-list">
          ${discovered.map((d) => `
            <div class="unified-peer-row">
              <div style="min-width:0;flex:1">
                <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
                  <strong>${escapeHtml(d.serverName || d.serverId)}</strong>
                  ${routeBadgeHtml(d.routeType)}
                  <span style="font-size:11px;color:var(--text-muted)">${escapeHtml(d.platform || "Host")} • ${Number(d.itemCount || 0)} items</span>
                </div>
                <div style="font-size:11.5px;color:var(--text-sec);margin-top:2px">${escapeHtml(d.primaryUrl || d.remoteUrl || "")}</div>
              </div>
              <div class="unified-peer-actions">
                ${d.alreadyLinked
                  ? `<span class="version-pill ready">Linked</span>`
                  : `<input type="text" class="unified-disc-code" data-sid="${escapeHtml(d.serverId)}" placeholder="${d.requiresPin ? "Code or PIN" : "6-digit code"}" />
                     <button class="btn-primary btn-pill btn-sm unified-disc-link-btn" type="button" data-url="${escapeHtml(d.primaryUrl || d.remoteUrl || "")}" data-remote="${escapeHtml(d.remoteUrl || "")}" data-sid="${escapeHtml(d.serverId)}">Link</button>`}
              </div>
            </div>
          `).join("")}
        </div>
      </div>
      <div class="field-group" style="margin-top:4px">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px">
          <label style="margin:0">Linked Peer Hosts (${peers.length})</label>
          ${peers.length ? `<button class="btn-ghost btn-pill btn-sm unified-sync-all-btn" type="button">Sync All Peers</button>` : ""}
        </div>
        <div class="track-list">
          ${peers.length === 0
            ? `<div class="empty-card" style="padding:18px">No remote LootStream machines linked yet. Click <strong>Scan LAN &amp; Tailscale</strong> or enter an IP above.</div>`
            : peers.map((p) => `
              <div class="unified-peer-row">
                <div style="min-width:0;flex:1">
                  <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">
                    <span class="status-dot ${p.status === "online" ? "ok" : "warn"}"></span>
                    <strong>${escapeHtml(p.serverName || p.serverId)}</strong>
                    ${routeBadgeHtml(p.routeType)}
                    <span style="font-size:11px;color:var(--text-muted)">${Number(p.itemCount || 0)} items</span>
                  </div>
                  <div style="font-size:11.5px;color:var(--text-sec);margin-top:2px">
                    ${escapeHtml(p.primaryUrl || p.remoteUrl || "")}
                    ${p.status !== "online" && p.lastError ? ` • <span style="color:var(--gold)">${escapeHtml(p.lastError)}</span>` : ""}
                  </div>
                </div>
                <div class="unified-peer-actions">
                  <input type="checkbox" class="unified-peer-enable-chk" data-sid="${escapeHtml(p.serverId)}" title="Include this machine in unified library" ${p.enabled ? "checked" : ""} />
                  <button class="btn-ghost btn-pill btn-sm unified-peer-sync-btn" type="button" data-sid="${escapeHtml(p.serverId)}">Sync</button>
                  <button class="btn-danger btn-pill btn-sm unified-peer-unlink-btn" type="button" data-sid="${escapeHtml(p.serverId)}">Unlink</button>
                </div>
              </div>
            `).join("")}
        </div>
      </div>
    `;

    card.querySelector(".unified-enabled-toggle").addEventListener("change", async (e) => {
      await apiJson("/api/peers/config", { method: "POST", body: JSON.stringify({ enabled: !!e.target.checked }) });
      showToast(e.target.checked ? "Enabled Unified Multi-Host Library" : "Paused Unified Multi-Host Library");
      refreshState();
    });
    card.querySelector(".unified-dedupe-toggle").addEventListener("change", async (e) => {
      await apiJson("/api/peers/config", { method: "POST", body: JSON.stringify({ dedupeEnabled: !!e.target.checked }) });
      showToast(e.target.checked ? "Duplicate titles across hosts will combine" : "Showing separate cards per host");
      refreshState();
    });

    const scanBtn = card.querySelector(".unified-scan-btn");
    scanBtn.addEventListener("click", async () => {
      scanBtn.disabled = true;
      scanBtn.textContent = "Scanning...";
      try {
        const res = await apiJson("/api/peers/discover", { method: "POST", body: JSON.stringify({}) });
        if (state.host && res && res.state) state.host.unified = res.state;
        const foundCount = Array.isArray(res && res.peers) ? res.peers.length : 0;
        showToast(foundCount ? `Found ${foundCount} LootStream host(s) on LAN/Tailscale` : "No other LootStream hosts responded on LAN/Tailscale");
        renderCurrentView();
      } catch (err) {
        showToast((err && err.message) || "Scan failed");
      } finally {
        scanBtn.disabled = false;
        scanBtn.textContent = "Scan LAN & Tailscale";
      }
    });

    const doLink = async (url, remoteUrl, codeOrPin) => {
      const clean = String(codeOrPin || "").trim();
      const isSixDigits = /^\d{6}$/.test(clean);
      const payload = {
        url,
        remoteUrl: remoteUrl || "",
        quickCode: isSixDigits ? clean : "",
        pin: isSixDigits ? "" : clean,
      };
      const res = await apiJson("/api/peers/link", { method: "POST", body: JSON.stringify(payload) });
      if (state.host && res && res.state) state.host.unified = res.state;
      showToast("Linked peer host into unified library!");
      refreshState();
    };

    card.querySelector(".unified-manual-link-btn").addEventListener("click", async () => {
      const u = card.querySelector(".unified-manual-url").value.trim();
      const c = card.querySelector(".unified-manual-code").value.trim();
      if (!u) {
        showToast("Enter the peer host LAN IP or Tailscale IP");
        return;
      }
      try {
        await doLink(u, "", c);
      } catch (err) {
        showToast((err && err.message) || "Failed to link host");
      }
    });

    card.querySelectorAll(".unified-disc-link-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        const sid = b.dataset.sid;
        const inp = card.querySelector(`.unified-disc-code[data-sid="${CSS.escape(sid)}"]`);
        const codeVal = inp ? inp.value.trim() : "";
        b.disabled = true;
        try {
          await doLink(b.dataset.url, b.dataset.remote, codeVal);
        } catch (err) {
          b.disabled = false;
          showToast((err && err.message) || "Failed to link host");
        }
      });
    });

    const syncAllBtn = card.querySelector(".unified-sync-all-btn");
    if (syncAllBtn) {
      syncAllBtn.addEventListener("click", async () => {
        syncAllBtn.disabled = true;
        try {
          await apiJson("/api/peers/sync", { method: "POST", body: JSON.stringify({}) });
          showToast("Synced all linked peer libraries");
          refreshState();
        } catch (err) {
          showToast((err && err.message) || "Sync failed");
        } finally {
          syncAllBtn.disabled = false;
        }
      });
    }

    card.querySelectorAll(".unified-peer-enable-chk").forEach((chk) => {
      chk.addEventListener("change", async () => {
        await apiJson("/api/peers/config", {
          method: "POST",
          body: JSON.stringify({ peerId: chk.dataset.sid, peerEnabled: !!chk.checked }),
        });
        refreshState();
      });
    });
    card.querySelectorAll(".unified-peer-sync-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        b.disabled = true;
        try {
          await apiJson("/api/peers/sync", { method: "POST", body: JSON.stringify({ serverId: b.dataset.sid }) });
          showToast("Synced peer library");
          refreshState();
        } catch (err) {
          showToast((err && err.message) || "Sync failed");
        } finally {
          b.disabled = false;
        }
      });
    });
    card.querySelectorAll(".unified-peer-unlink-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        await apiJson("/api/peers/unlink", { method: "POST", body: JSON.stringify({ serverId: b.dataset.sid }) });
        showToast("Unlinked peer host");
        refreshState();
      });
    });

    return card;
  }

  function renderSettingsView() {
    const host = state.host || {};
    const lanUrls = host.lanUrls || [];
    const isWindowsHost = host.hostPlatform === "Windows";
    const upd = host.updateInfo || {};

    viewEl.innerHTML = `
      <div class="section-header">
        <h2 class="section-title">Desktop App &amp; Host Settings</h2>
        <div class="version-pill-row">
          <span class="version-pill ${host.httpsActive ? "ready" : ""}">${host.httpsActive ? "HTTPS TLS Active" : "HTTP Active"}</span>
          <span class="version-pill">v${escapeHtml(host.version || upd.currentVersion || "2.2.0")}</span>
        </div>
      </div>
    `;

    const grid = document.createElement("div");
    grid.className = "panel-grid";

    // 1. HTTPS / TLS Encryption Card
    const tlsCard = document.createElement("div");
    tlsCard.className = "panel-card";
    tlsCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>HTTPS / TLS Encryption</h3>
        <span class="version-pill ${host.httpsActive ? "ready" : ""}">${host.httpsActive ? "HTTPS Enabled" : "HTTP Mode"}</span>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Encrypt traffic between this desktop host, browsers, and trusted clients over HTTPS. Generate a self-signed certificate with one click or supply your own PEM/Thumbprint certificate.
      </div>
      <div class="switch-row">
        <label for="cfg-use-https">Enable HTTPS (TLS)</label>
        <input type="checkbox" id="cfg-use-https" ${host.useHttps ? "checked" : ""} />
      </div>
      <div class="field-group">
        <label>Listening Port (default: 8765)</label>
        <input id="cfg-port" type="number" min="1024" max="65535" value="${escapeHtml(host.port || 8765)}" />
      </div>
      ${isWindowsHost ? `
      <div class="field-group">
        <label>Windows SSL Certificate Thumbprint (optional)</label>
        <input id="cfg-cert-thumb" type="text" value="${escapeHtml(host.httpsCertThumbprint || "")}" placeholder="Auto-generated self-signed cert if blank" />
      </div>` : `
      <div class="field-group">
        <label>TLS Certificate (.pem — blank uses auto self-signed cert)</label>
        <input id="cfg-cert-path" type="text" value="${escapeHtml(host.httpsCertPath || "")}" placeholder="${escapeHtml(host.resolvedCertPath || "~/.config/lootstream-host/certs/lootstream-cert.pem")}" />
      </div>
      <div class="field-group">
        <label>TLS Private Key (.pem)</label>
        <input id="cfg-key-path" type="text" value="${escapeHtml(host.httpsKeyPath || "")}" placeholder="${escapeHtml(host.resolvedKeyPath || "~/.config/lootstream-host/certs/lootstream-key.pem")}" />
      </div>`}
      ${host.httpsLastError ? `<div style="font-size:12px;color:var(--coral)">${escapeHtml(host.httpsLastError)}</div>` : ""}
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-apply-https-btn">Save &amp; Apply HTTPS / Port</button>
        <button class="btn-glass btn-pill btn-sm" id="cfg-gen-cert-btn">Generate Self-Signed Cert</button>
      </div>
    `;
    tlsCard.querySelector("#cfg-gen-cert-btn").addEventListener("click", async () => {
      try {
        showToast("Generating self-signed TLS certificate...");
        const body = isWindowsHost ? {} : {
          httpsCertPath: tlsCard.querySelector("#cfg-cert-path").value.trim(),
          httpsKeyPath: tlsCard.querySelector("#cfg-key-path").value.trim(),
        };
        const res = await apiJson("/api/host/https/generate-cert", { method: "POST", body: JSON.stringify(body) });
        showToast(res.message || "TLS certificate ready");
        refreshState();
      } catch (_) {
        showToast("Certificate generation failed — check host log");
      }
    });
    tlsCard.querySelector("#cfg-apply-https-btn").addEventListener("click", async () => {
      const useHttps = !!tlsCard.querySelector("#cfg-use-https").checked;
      const portVal = Number(tlsCard.querySelector("#cfg-port").value) || 8765;
      const payload = {
        useHttps,
        port: portVal,
        applyRestart: true,
      };
      if (isWindowsHost) {
        payload.httpsCertThumbprint = tlsCard.querySelector("#cfg-cert-thumb").value.trim();
      } else {
        payload.httpsCertPath = tlsCard.querySelector("#cfg-cert-path").value.trim();
        payload.httpsKeyPath = tlsCard.querySelector("#cfg-key-path").value.trim();
      }
      try {
        const res = await apiJson("/api/host/settings", { method: "POST", body: JSON.stringify(payload) });
        showToast(res.message || "Saved HTTPS/Port settings");
        if (res.restarting) {
          const nextProto = useHttps ? "https" : "http";
          const targetUrl = `${nextProto}://${window.location.hostname}:${portVal}/`;
          setTimeout(() => { window.location.href = targetUrl; }, 1600);
        } else {
          refreshState();
        }
      } catch (_) {
        showToast("Could not apply HTTPS/Port settings");
      }
    });
    grid.appendChild(tlsCard);

    // 2. Server, Pairing & Discovery Card
    const srvCard = document.createElement("div");
    srvCard.className = "panel-card";
    srvCard.innerHTML = `
      <h3>Server, PIN &amp; Discovery</h3>
      <div class="field-group">
        <label>Host Display Name</label>
        <input id="cfg-server-name" value="${escapeHtml(host.serverName || "LootStream Host")}" />
      </div>
      <div class="field-group">
        <label>Static Manual PIN (optional; QR &amp; 6-digit code always work)</label>
        <div style="display:flex;gap:8px;align-items:center">
          <input id="cfg-pin" type="password" autocomplete="off" value="" placeholder="${host.requiresPin ? "PIN active (leave blank to keep)" : "e.g. 1234"}" style="flex:1" />
          ${host.requiresPin ? `<button class="btn-ghost btn-pill btn-sm" id="cfg-clear-pin-btn" type="button">Clear PIN</button>` : ""}
        </div>
      </div>
      <div class="switch-row">
        <label for="cfg-udp-discovery">Enable Wi-Fi Auto-Discovery (UDP 8766)</label>
        <input type="checkbox" id="cfg-udp-discovery" ${host.udpDiscoveryEnabled !== false ? "checked" : ""} />
      </div>
      <div class="field-group">
        <label>Active LAN URLs</label>
        ${lanUrls.map((u) => `<div class="folder-item"><code>${escapeHtml(u)}</code><button class="btn-ghost btn-pill btn-sm copy-btn" data-url="${escapeHtml(u)}">Copy</button></div>`).join("")}
      </div>
      <button class="btn-primary btn-pill btn-sm" id="cfg-save-srv-btn">Save Server Settings</button>
    `;
    srvCard.querySelector("#cfg-save-srv-btn").addEventListener("click", async () => {
      const serverName = srvCard.querySelector("#cfg-server-name").value;
      const pinVal = srvCard.querySelector("#cfg-pin").value.trim();
      const udpDiscoveryEnabled = !!srvCard.querySelector("#cfg-udp-discovery").checked;
      const body = { serverName, udpDiscoveryEnabled };
      if (pinVal) body.pin = pinVal;
      await apiJson("/api/host/settings", { method: "POST", body: JSON.stringify(body) });
      showToast("Saved server settings");
      refreshState();
    });
    const clearPinBtn = srvCard.querySelector("#cfg-clear-pin-btn");
    if (clearPinBtn) {
      clearPinBtn.addEventListener("click", async () => {
        await apiJson("/api/host/settings", { method: "POST", body: JSON.stringify({ clearPin: true }) });
        showToast("Cleared manual pairing PIN");
        refreshState();
      });
    }
    srvCard.querySelectorAll(".copy-btn").forEach((b) => {
      b.addEventListener("click", () => copyText(b.dataset.url));
    });
    grid.appendChild(srvCard);

    // 2.5 Remote Access (Tailscale) Card
    const tsEnabledCfg = !!host.remoteAccessTailscaleEnabled;
    const tsIpCfg = host.tailscaleIp || "";
    const tsUrlCfg = host.tailscaleUrl || "";
    const tsAuthCfg = host.tailscaleAuthUrl || "";
    const tsDlCfg = host.tailscaleDownloadUrl || (isWindowsHost ? "https://tailscale.com/download/windows" : "https://tailscale.com/download/linux");
    const tsCard = document.createElement("div");
    tsCard.className = "panel-card";
    tsCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Remote Access (Tailscale)</h3>
        <span class="version-pill ${tsIpCfg ? "ready" : ""}">${tsIpCfg ? `Connected (${escapeHtml(tsIpCfg)})` : (tsEnabledCfg ? "Needs Setup" : "Off")}</span>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Stream your library securely from anywhere over Tailscale. Includes your <code>100.x.y.z</code> Tailscale IP in the pairing QR code and requires token authentication on all requests.
      </div>
      <div class="switch-row">
        <label for="cfg-tailscale-enabled">Enable Remote Access (Tailscale)</label>
        <input type="checkbox" id="cfg-tailscale-enabled" ${tsEnabledCfg ? "checked" : ""} />
      </div>
      <div style="font-size:12px;color:${tsIpCfg ? "var(--accent-2)" : (tsEnabledCfg ? "var(--gold)" : "var(--text-muted)")};line-height:1.45">
        ${escapeHtml(host.tailscaleStatus || (tsEnabledCfg ? "Checking Tailscale..." : "Remote access off"))}
      </div>
      ${tsIpCfg ? `
      <div class="field-group">
        <label>Tailscale IP / URL</label>
        <div class="folder-item"><code>${escapeHtml(tsUrlCfg || tsIpCfg)}</code><button class="btn-ghost btn-pill btn-sm copy-btn" data-url="${escapeHtml(tsIpCfg)}">Copy IP</button></div>
      </div>` : ""}
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-ts-connect-btn" type="button">Check / Sign In Tailscale</button>
        ${tsAuthCfg ? `<a class="btn-glass btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(tsAuthCfg)}" target="_blank" rel="noopener">Open Auth URL</a>` : ""}
        ${!host.tailscaleInstalled ? `<a class="btn-glass btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(tsDlCfg)}" target="_blank" rel="noopener">Download Tailscale</a>` : ""}
      </div>
    `;
    tsCard.querySelector("#cfg-tailscale-enabled").addEventListener("change", (e) => {
      toggleTailscaleRemote(!!e.target.checked, false);
    });
    tsCard.querySelector("#cfg-ts-connect-btn").addEventListener("click", () => {
      toggleTailscaleRemote(true, true);
    });
    tsCard.querySelectorAll(".copy-btn").forEach((b) => {
      b.addEventListener("click", () => copyText(b.dataset.url));
    });
    grid.appendChild(tsCard);

    // 3. Playback & Web Theater Behavior Card
    const playCard = document.createElement("div");
    playCard.className = "panel-card";
    playCard.innerHTML = `
      <h3>Playback &amp; Website Player</h3>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Control how desktop media playback behaves when codecs fail or when launching videos directly into the browser Web Theater.
      </div>
      <div class="switch-row">
        <label for="cfg-auto-web-fallback">Auto-launch Website Player if built-in Windows decoder fails</label>
        <input type="checkbox" id="cfg-auto-web-fallback" ${host.autoWebFallback !== false ? "checked" : ""} />
      </div>
      <div class="switch-row">
        <label for="cfg-prefer-web">Prefer Website Player (Web Theater) by default</label>
        <input type="checkbox" id="cfg-prefer-web" ${host.preferWebPlayer ? "checked" : ""} />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-save-play-btn">Save Playback Settings</button>
        <button class="btn-ghost btn-pill btn-sm" id="cfg-rescan-btn">Rescan Library</button>
      </div>
    `;
    playCard.querySelector("#cfg-save-play-btn").addEventListener("click", async () => {
      const autoWebFallback = !!playCard.querySelector("#cfg-auto-web-fallback").checked;
      const preferWebPlayer = !!playCard.querySelector("#cfg-prefer-web").checked;
      await apiJson("/api/host/settings", {
        method: "POST",
        body: JSON.stringify({ autoWebFallback, preferWebPlayer }),
      });
      showToast("Saved playback preferences");
      refreshState();
    });
    playCard.querySelector("#cfg-rescan-btn").addEventListener("click", async () => {
      await apiJson("/api/host/rescan", { method: "POST", body: "{}" });
      showToast("Library rescanned");
      refreshState();
    });
    grid.appendChild(playCard);

    // 3.5 Hardware Transcoding & Idle Library Optimizer Card
    const tc = host.transcode || {};
    const gpuDevs = Array.isArray(tc.gpuDevices) ? tc.gpuDevices : [];
    const intelEncs = Array.isArray(tc.intelEncoders) ? tc.intelEncoders : [];
    const amdEncs = Array.isArray(tc.amdEncoders) ? tc.amdEncoders : [];
    const hevcEncs = Array.isArray(tc.hevcEncoders) ? tc.hevcEncoders : [];
    const av1Encs = Array.isArray(tc.av1Encoders) ? tc.av1Encoders : [];
    const opt = tc.idleOptimize || {};
    const effSupported = tc.efficiencySupported !== undefined
      ? !!tc.efficiencySupported
      : !!(tc.ffmpegAvailable && (tc.supportsHevc || tc.supportsAv1));
    const cpuLabel = tc.cpuModel
      ? `${tc.cpuModel}${tc.cpuCores ? ` (${tc.cpuCores} threads)` : ""}`
      : (tc.cpuCores ? `${tc.cpuCores} CPU threads` : "Detected CPU");

    const tcCard = document.createElement("div");
    tcCard.className = "panel-card";
    tcCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Hardware Transcoding &amp; Library Optimizer</h3>
        <span class="version-pill ${(tc.intelAvailable || tc.amdAvailable) ? "ready" : ""}">${escapeHtml(tc.activeBackendLabel || (tc.ffmpegAvailable ? "CPU Only" : "FFmpeg Not Found"))}</span>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Accelerate real-time streaming transcoding on Intel QSV / VA-API and AMD AMF / VA-API GPUs, and optionally re-encode H.264 files to HEVC or AV1 while nobody is streaming.
      </div>
      <div style="display:flex;flex-wrap:wrap;gap:6px">
        <span class="version-pill ${tc.ffmpegAvailable ? "ready" : "err"}">FFmpeg: ${tc.ffmpegAvailable ? "Installed" : "Missing"}</span>
        <span class="version-pill ${tc.cpuCores ? "ready" : ""}">CPU: ${escapeHtml(cpuLabel)}</span>
        <span class="version-pill ${tc.intelAvailable ? "ready" : ""}">Intel GPU: ${tc.intelAvailable ? escapeHtml(intelEncs.join(", ")) : "Unavailable"}</span>
        <span class="version-pill ${tc.amdAvailable ? "ready" : ""}">AMD GPU: ${tc.amdAvailable ? escapeHtml(amdEncs.join(", ")) : "Unavailable"}</span>
        <span class="version-pill ${tc.supportsHevc ? "ready" : ""}">HEVC: ${tc.supportsHevc ? escapeHtml(hevcEncs.join(", ") || "Supported") : "Unavailable"}</span>
        <span class="version-pill ${tc.supportsAv1 ? "ready" : ""}">AV1: ${tc.supportsAv1 ? escapeHtml(av1Encs.join(", ") || "Supported") : "Unavailable"}</span>
      </div>
      ${gpuDevs.length ? `<div style="font-size:12px;color:var(--text-sec)">Detected GPUs: ${gpuDevs.map((g) => `${escapeHtml(g.name || g.vendor)}${g.device ? ` (<code>${escapeHtml(g.device)}</code>)` : ""}`).join(" · ")}</div>` : ""}
      <div class="meta-search-grid" style="margin-top:4px">
        <div class="field-group" style="flex:1;min-width:140px">
          <label>Default Hardware Engine</label>
          <select id="cfg-tc-vendor">
            <option value="auto" ${tc.preferredVendor === "auto" ? "selected" : ""}>Auto (Intel / AMD GPU)</option>
            <option value="intel" ${tc.preferredVendor === "intel" ? "selected" : ""}>Intel (QSV / VA-API)</option>
            <option value="amd" ${tc.preferredVendor === "amd" ? "selected" : ""}>AMD (AMF / VA-API)</option>
            <option value="software" ${tc.preferredVendor === "software" ? "selected" : ""}>CPU Software (x264/x265/SVT-AV1)</option>
          </select>
        </div>
        <div class="field-group" style="width:140px">
          <label>Stream Codec</label>
          <select id="cfg-tc-codec">
            <option value="h264" ${(tc.preferredCodec || "h264") === "h264" ? "selected" : ""}>H.264 (AVC)</option>
            <option value="hevc" ${tc.preferredCodec === "hevc" ? "selected" : ""} ${tc.supportsHevc === false ? "disabled" : ""}>HEVC (H.265)${tc.supportsHevc === false ? " (Unsupported)" : ""}</option>
            <option value="av1" ${tc.preferredCodec === "av1" ? "selected" : ""} ${!tc.supportsAv1 ? "disabled" : ""}>AV1${!tc.supportsAv1 ? " (Unsupported)" : ""}</option>
          </select>
        </div>
        <div class="field-group" style="width:130px">
          <label>Default Resolution</label>
          <select id="cfg-tc-height">
            <option value="0" ${Number(tc.defaultMaxHeight) === 0 ? "selected" : ""}>Original</option>
            <option value="1080" ${Number(tc.defaultMaxHeight || 1080) === 1080 ? "selected" : ""}>1080p HD</option>
            <option value="720" ${Number(tc.defaultMaxHeight) === 720 ? "selected" : ""}>720p</option>
            <option value="480" ${Number(tc.defaultMaxHeight) === 480 ? "selected" : ""}>480p Saver</option>
          </select>
        </div>
        <div class="field-group" style="width:130px">
          <label>Target Bitrate</label>
          <select id="cfg-tc-bitrate">
            <option value="12M" ${tc.defaultBitrate === "12M" ? "selected" : ""}>12 Mbps</option>
            <option value="8M" ${(tc.defaultBitrate || "8M") === "8M" ? "selected" : ""}>8 Mbps</option>
            <option value="4M" ${tc.defaultBitrate === "4M" ? "selected" : ""}>4 Mbps</option>
            <option value="1500k" ${tc.defaultBitrate === "1500k" ? "selected" : ""}>1.5 Mbps</option>
          </select>
        </div>
      </div>
      <div class="switch-row">
        <label for="cfg-tc-hwdec">Use hardware-accelerated decode when available</label>
        <input type="checkbox" id="cfg-tc-hwdec" ${tc.hwDecode !== false ? "checked" : ""} />
      </div>

      <div class="opt-divider">
        <div class="section-header" style="margin-bottom:0">
          <span style="font-size:13.5px;font-weight:800;color:#fff">Idle Library Optimizer (H.264 &rarr; AV1 / HEVC)</span>
          <span class="version-pill ${effSupported ? "ready" : "err"}">${effSupported ? "Codecs Supported" : "Unsupported"}</span>
        </div>
        <div style="font-size:11.5px;color:var(--text-sec);line-height:1.45">
          Automatically converts H.264 library videos to smaller AV1 or HEVC files when idle, verifies duration &amp; size reduction, and pauses immediately whenever any device starts streaming.
        </div>
        ${!effSupported ? `
          <div style="font-size:12px;color:var(--coral);line-height:1.45">
            ${escapeHtml(tc.efficiencyDisabledReason || "Install FFmpeg + FFprobe with HEVC (libx265 / QSV / AMF) or AV1 (libsvtav1 / QSV / AMF) support to enable.")}
          </div>
        ` : ""}
        <div class="switch-row">
          <label for="cfg-opt-enabled">Convert H.264 library videos while not streaming</label>
          <input type="checkbox" id="cfg-opt-enabled" ${opt.configuredEnabled ? "checked" : ""} ${!effSupported ? "disabled" : ""} />
        </div>
        <div class="meta-search-grid">
          <div class="field-group" style="flex:1;min-width:170px">
            <label>Target Efficiency Codec</label>
            <select id="cfg-opt-codec" ${!effSupported ? "disabled" : ""}>
              <option value="auto" ${(opt.targetCodec || "auto") === "auto" ? "selected" : ""}>Auto (Best Supported)</option>
              <option value="av1" ${opt.targetCodec === "av1" ? "selected" : ""} ${!tc.supportsAv1 ? "disabled" : ""}>AV1 (Highest Efficiency)${!tc.supportsAv1 ? " (Unavailable)" : ""}</option>
              <option value="hevc" ${opt.targetCodec === "hevc" ? "selected" : ""} ${!tc.supportsHevc ? "disabled" : ""}>HEVC / H.265${!tc.supportsHevc ? " (Unavailable)" : ""}</option>
            </select>
          </div>
        </div>
        <div class="switch-row">
          <label for="cfg-opt-allow-cpu">Allow CPU software encoding (libsvtav1 / libx265) if GPU encoder unavailable</label>
          <input type="checkbox" id="cfg-opt-allow-cpu" ${opt.allowCpu !== false ? "checked" : ""} ${!effSupported ? "disabled" : ""} />
        </div>
        <div class="opt-status-box" id="idle-opt-live-box">
          ${renderIdleOptLiveHtml(tc)}
        </div>
      </div>

      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-save-tc-btn">Save Transcode &amp; Optimizer</button>
        <button class="btn-glass btn-pill btn-sm" id="cfg-probe-tc-btn">Re-Probe CPU &amp; GPUs</button>
        <button class="btn-ghost btn-pill btn-sm" id="cfg-opt-scan-btn" ${!effSupported ? "disabled" : ""}>Scan H.264 Queue</button>
        <button class="btn-danger btn-pill btn-sm ${opt.state === "transcoding" ? "" : "hidden"}" id="cfg-opt-stop-btn">Pause Current Job</button>
      </div>
    `;
    tcCard.querySelector("#cfg-save-tc-btn").addEventListener("click", async () => {
      const preferredVendor = tcCard.querySelector("#cfg-tc-vendor").value;
      const preferredCodec = tcCard.querySelector("#cfg-tc-codec").value;
      const defaultMaxHeight = Number(tcCard.querySelector("#cfg-tc-height").value);
      const defaultBitrate = tcCard.querySelector("#cfg-tc-bitrate").value;
      const hwDecode = !!tcCard.querySelector("#cfg-tc-hwdec").checked;
      const idleOptimizeEnabled = !!tcCard.querySelector("#cfg-opt-enabled").checked;
      const idleOptimizeCodec = tcCard.querySelector("#cfg-opt-codec").value;
      const idleOptimizeAllowCpu = !!tcCard.querySelector("#cfg-opt-allow-cpu").checked;
      try {
        await apiJson("/api/host/transcode/settings", {
          method: "POST",
          body: JSON.stringify({
            preferredVendor,
            preferredCodec,
            defaultMaxHeight,
            defaultBitrate,
            hwDecode,
            idleOptimizeEnabled,
            idleOptimizeCodec,
            idleOptimizeAllowCpu,
          }),
        });
        showToast(idleOptimizeEnabled ? "Saved settings — Idle Optimizer active" : "Saved transcoding & optimizer settings");
        refreshState();
      } catch (err) {
        showToast(err && err.message ? err.message : "Could not save transcode settings");
      }
    });
    tcCard.querySelector("#cfg-probe-tc-btn").addEventListener("click", async () => {
      showToast("Probing CPU & Intel/AMD GPU encoders...");
      try {
        await apiJson("/api/transcode/capabilities?refresh=1");
        refreshState();
      } catch (err) {
        showToast(err && err.message ? err.message : "Probe failed");
      }
    });
    tcCard.querySelector("#cfg-opt-scan-btn").addEventListener("click", async () => {
      try {
        const res = await apiJson("/api/host/transcode/optimize", {
          method: "POST",
          body: JSON.stringify({ action: "rescan" }),
        });
        updateIdleOptLiveDom(res);
        showToast("Scanned library for H.264 candidates");
      } catch (err) {
        showToast(err && err.message ? err.message : "Scan failed");
      }
    });
    tcCard.querySelector("#cfg-opt-stop-btn").addEventListener("click", async () => {
      try {
        const res = await apiJson("/api/host/transcode/optimize", {
          method: "POST",
          body: JSON.stringify({ action: "stop" }),
        });
        updateIdleOptLiveDom(res);
        showToast("Paused active optimization job");
      } catch (err) {
        showToast(err && err.message ? err.message : "Failed to pause job");
      }
    });
    grid.appendChild(tcCard);
    startIdleOptPolling();

    // 4. Private TMDb / OMDb Metadata Provider Keys Card
    const metaKeyCard = document.createElement("div");
    metaKeyCard.className = "panel-card";
    metaKeyCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Movie &amp; Show Metadata (IMDb / TMDb / OMDb)</h3>
        <button class="btn-glass btn-pill btn-sm" id="cfg-enrich-all-btn">Auto-Match Library</button>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        IMDb metadata is built-in and active. Optional TMDb/OMDb keys are saved strictly in owner-only local <code>secrets.env</code> (mode 0600).
      </div>
      <div class="field-group">
        <label>TMDb API Key — <strong style="color:${host.tmdbConfigured ? "var(--accent-2)" : "var(--gold)"}">${host.tmdbConfigured ? "Configured privately" : "Optional"}</strong></label>
        <input id="cfg-tmdb-key" type="password" autocomplete="off" value="" placeholder="${host.tmdbConfigured ? "Saved privately (enter new key to replace)" : "Paste TMDb v3 API key"}" />
      </div>
      <div class="field-group">
        <label>OMDb API Key — <strong style="color:${host.omdbConfigured ? "var(--accent-2)" : "var(--gold)"}">${host.omdbConfigured ? "Configured privately" : "Optional"}</strong></label>
        <input id="cfg-omdb-key" type="password" autocomplete="off" value="" placeholder="${host.omdbConfigured ? "Saved privately (enter new key to replace)" : "Paste OMDb API key"}" />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-primary btn-pill btn-sm" id="cfg-save-keys-btn">Save Keys Privately</button>
        <button class="btn-ghost btn-pill btn-sm" id="cfg-clear-keys-btn">Clear Stored Keys</button>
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

    // 5. App Version & GitHub Auto-Updater Card
    const updCard = document.createElement("div");
    updCard.className = "panel-card";
    updCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>App Version &amp; GitHub Auto-Updater</h3>
        <div class="version-pill-row">
          <span class="version-pill">v${escapeHtml(host.version || upd.currentVersion || "2.2.0")} (${escapeHtml(upd.installKind || "run")})</span>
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
        <button class="btn-primary btn-pill btn-sm" id="cfg-check-updates-btn">Check GitHub Releases</button>
        <button class="${upd.updateAvailable ? "btn-success" : "btn-glass"} btn-pill btn-sm" id="cfg-install-update-btn">${upd.updateAvailable ? "Download &amp; Install Update" : "Download &amp; Install Latest"}</button>
        <a class="btn-ghost btn-pill btn-sm" style="text-decoration:none" href="${escapeHtml(upd.releaseUrl || "https://github.com/BIGBKOG/LootStream/releases")}" target="_blank" rel="noopener">View Releases</a>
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

    // 6. Host Profiles & Content Rating Limits Card
    const profiles = getHostProfiles();
    const activeProf = getActiveProfile();
    const profCard = document.createElement("div");
    profCard.className = "panel-card";
    profCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Host Profiles &amp; Content Ratings</h3>
        <button class="btn-glass btn-pill btn-sm" id="cfg-open-profiles-btn">Manage All (${profiles.length})</button>
      </div>
      <div style="font-size:12px;color:var(--text-sec);line-height:1.45">
        Profiles created here sync down to paired Android phones automatically. Limit any profile to G, PG, PG-13, R, or NC-17.
      </div>
      <div class="field-group">
        <label>Active Profile</label>
        <select id="cfg-active-profile-select">
          ${profiles.map((p) => `<option value="${escapeHtml(p.id)}" ${p.id === activeProf.id ? "selected" : ""}>${escapeHtml(p.name)} (Max: ${escapeHtml(p.maxRating || "NC-17")})</option>`).join("")}
        </select>
      </div>
      <div class="field-group">
        <label>Content Rating Limit for ${escapeHtml(activeProf.name)}</label>
        <div class="rating-chip-row" id="cfg-rating-chips">
          ${CONTENT_RATING_OPTIONS.map((r) => `<button type="button" class="rating-chip ${(activeProf.maxRating || "NC-17") === r ? "active" : ""}" data-limit="${r}">${r}</button>`).join("")}
        </div>
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-glass btn-pill btn-sm" id="cfg-limit-pg13-btn" type="button">Limit to PG-13</button>
        <button class="btn-primary btn-pill btn-sm" id="cfg-add-profile-btn" type="button">+ Create Profile</button>
      </div>
    `;
    profCard.querySelector("#cfg-open-profiles-btn").addEventListener("click", () => openProfileModal(false));
    profCard.querySelector("#cfg-add-profile-btn").addEventListener("click", () => openProfileModal(false));
    profCard.querySelector("#cfg-active-profile-select").addEventListener("change", async (e) => {
      await selectHostProfile(e.target.value);
    });
    profCard.querySelectorAll("#cfg-rating-chips .rating-chip").forEach((chip) => {
      chip.addEventListener("click", async () => {
        await updateHostProfileRating(activeProf.id, chip.dataset.limit);
      });
    });
    profCard.querySelector("#cfg-limit-pg13-btn").addEventListener("click", async () => {
      await updateHostProfileRating(activeProf.id, "PG-13");
    });
    grid.appendChild(profCard);
    grid.appendChild(renderUnifiedPeersCard());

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
    const isEp = item.mediaType === "EPISODE";
    const epArt = isEp ? getEpisodeImageUrl(item) : "";
    const bgSrc = isEp ? epArt : (item.backdropUrl || item.posterUrl || "");
    const cardArtSrc = isEp ? epArt : (item.posterUrl || "");
    if (bgSrc) {
      detailBackdropImg.src = bgSrc;
      detailBackdropImg.classList.remove("hidden");
    } else {
      detailBackdropImg.classList.add("hidden");
    }
    if (cardArtSrc) {
      detailPosterImg.src = cardArtSrc;
      detailPosterImg.classList.remove("hidden");
      detailPosterFallback.classList.add("hidden");
    } else {
      detailPosterImg.classList.add("hidden");
      detailPosterFallback.innerHTML = svgIcon(itemIconKind(item), 34);
      detailPosterFallback.classList.remove("hidden");
    }

    const badges = [];
    badges.push(`<span class="detail-badge">${escapeHtml(item.mediaType || "MOVIE")}</span>`);
    if (item.contentRating) badges.push(`<span class="detail-badge">${escapeHtml(item.contentRating)}</span>`);
    if (item.codecBadge) badges.push(`<span class="detail-badge purple">${escapeHtml(item.codecBadge)}</span>`);
    if (item.communityRating) badges.push(`<span class="detail-badge gold">&#9733; ${Number(item.communityRating).toFixed(1)}</span>`);
    if (item.metadataProvider) {
      badges.push(`<span class="detail-badge">${escapeHtml(item.isMetadataManual ? `${item.metadataProvider} (Fixed)` : item.metadataProvider)}</span>`);
    }
    if (item.originServerName) {
      const originRoute = item.isFederatedPeer ? ` (${item.peerRouteType || "LAN"})` : " (Local)";
      badges.push(`<span class="detail-badge">${escapeHtml(item.originServerName + originRoute)}</span>`);
    }
    if (isSubtitlable(item)) {
      badges.push(item.hasSubtitles
        ? `<span class="detail-badge cc-ready">CC Ready</span>`
        : `<span class="detail-badge cc-missing">No Subtitles</span>`);
    }
    detailBadges.innerHTML = badges.join("");

    if (detailHostSources) {
      const altSources = Array.isArray(item.alternateSources) ? item.alternateSources : [];
      if (altSources.length > 1) {
        detailHostSources.classList.remove("hidden");
        detailHostSources.innerHTML = `
          <h4>Available on ${altSources.length} Hosts — Choose Playback Source</h4>
          <div class="detail-chips">
            ${altSources.map((s, idx) => `
              <button type="button" class="host-source-chip ${idx === 0 ? "primary" : ""}" data-src-idx="${idx}" title="Play from ${escapeHtml(s.serverName)}">
                <span>${escapeHtml(s.serverName)}</span>
                <span class="host-source-meta">${escapeHtml(s.routeType || (s.isLocal ? "LOCAL" : "LAN"))}${s.codecBadge ? ` • ${escapeHtml(s.codecBadge)}` : ""}${s.fileSizeBytes ? ` • ${escapeHtml(formatSize(s.fileSizeBytes))}` : ""}</span>
              </button>
            `).join("")}
          </div>
        `;
        detailHostSources.querySelectorAll(".host-source-chip").forEach((chip) => {
          chip.addEventListener("click", () => {
            const idx = Number(chip.dataset.srcIdx || 0);
            const src = altSources[idx];
            if (!src) return;
            const variantItem = {
              ...item,
              id: src.itemId || item.id,
              originItemId: src.originItemId || item.originItemId || item.id,
              originServerId: src.serverId || item.originServerId || "",
              originServerName: src.serverName || item.originServerName || "",
              isFederatedPeer: !src.isLocal,
              peerRouteType: src.routeType || "LAN",
              codecBadge: src.codecBadge || item.codecBadge,
              fileSizeBytes: src.fileSizeBytes || item.fileSizeBytes,
              streamUrl: src.streamUrl || item.streamUrl,
              subtitleUrl: src.subtitleUrl || "",
              hasSubtitles: !!src.hasSubtitles,
            };
            closeDetailModal();
            playMedia(variantItem, state.detailQueue || state.items);
          });
        });
      } else {
        detailHostSources.classList.add("hidden");
        detailHostSources.innerHTML = "";
      }
    }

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
    if (detailCreateSubsBtn) {
      if (isSubtitlable(item)) {
        detailCreateSubsBtn.classList.remove("hidden");
        detailCreateSubsBtn.textContent = item.hasSubtitles ? "Manage Subtitles" : "Create Subtitles";
      } else {
        detailCreateSubsBtn.classList.add("hidden");
      }
    }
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
    metaEditPoster.value = item.mediaType === "EPISODE" ? getEpisodeImageUrl(item) : (item.posterUrl || "");
    metaEditDirector.value = item.director || "";
    metaEditRating.value = item.communityRating ? String(item.communityRating) : "";
    if (metaEditContentRating) metaEditContentRating.value = normalizeContentRating(item.contentRating) || "";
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
          ${cand.posterUrl ? `<img class="candidate-poster" src="${escapeHtml(cand.posterUrl)}" alt="" />` : `<div class="candidate-poster">${svgIcon("film", 22)}</div>`}
          <div class="candidate-info">
            <div class="candidate-title">${escapeHtml(cand.title || "Untitled")}</div>
            <div class="candidate-meta">${escapeHtml([cand.releaseYear, cand.mediaType, cand.providerName, cand.communityRating ? `${cand.communityRating} IMDb` : "", cand.imdbId].filter(Boolean).join(" · "))}</div>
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
    else if (state.view === "dvr") renderDvrView();
    else if (state.view === "games") renderGamesView();
    else if (state.view === "music") renderMusicView();
    else if (state.view === "stats") renderWatchStatsView();
    else if (state.view === "host") renderHostView();
    else if (state.view === "settings") renderSettingsView();
  }

  function formatStatsDuration(ms) {
    if (!ms || ms <= 0) return "0m";
    const mins = Math.max(1, Math.round(ms / 60000));
    const h = Math.floor(mins / 60);
    const m = mins % 60;
    if (h > 0 && m > 0) return `${h}h ${m}m`;
    if (h > 0) return `${h}h`;
    return `${m}m`;
  }

  function formatStatsHour(hr) {
    const h = ((Number(hr) || 0) % 24 + 24) % 24;
    if (h === 0) return "12 AM";
    if (h < 12) return `${h} AM`;
    if (h === 12) return "12 PM";
    return `${h - 12} PM`;
  }

  function formatStatsHourShort(hr) {
    const h = ((Number(hr) || 0) % 24 + 24) % 24;
    if (h === 0) return "12a";
    if (h < 12) return `${h}a`;
    if (h === 12) return "12p";
    return `${h - 12}p`;
  }

  function ensureWebStatsTooltip() {
    let el = document.getElementById("web-stats-tooltip");
    if (!el) {
      el = document.createElement("div");
      el.id = "web-stats-tooltip";
      el.className = "stats-tooltip";
      document.body.appendChild(el);
    }
    return el;
  }

  function computeWebWatchStats(selectedProfileId) {
    const profiles = getHostProfiles();
    const rawEvents = (state.host && Array.isArray(state.host.watchEvents)) ? state.host.watchEvents : [];
    const itemById = new Map();
    (state.items || []).forEach((it) => { if (it && it.id) itemById.set(it.id, it); });

    const profMeta = new Map();
    const palette = ["#00d8ff", "#a78bfa", "#10f59e", "#fbbf24", "#38bdf8", "#fb7185"];
    profiles.forEach((p, idx) => {
      profMeta.set(p.id, {
        id: p.id,
        name: p.name || `Profile ${idx + 1}`,
        maxRating: p.maxRating || "NC-17",
        color: p.avatarColorHex || palette[idx % palette.length],
      });
    });

    const effectiveEvents = [];
    const coveredItems = new Set();
    rawEvents.forEach((ev) => {
      if (!ev || !(Number(ev.watchedMs) > 0)) return;
      const pid = ev.profileId || (profiles[0] && profiles[0].id) || "main";
      if (!profMeta.has(pid)) {
        profMeta.set(pid, {
          id: pid,
          name: ev.profileName || pid,
          maxRating: "NC-17",
          color: palette[profMeta.size % palette.length],
        });
      }
      const linked = itemById.get(ev.itemId);
      const genres = (Array.isArray(ev.genres) && ev.genres.length)
        ? ev.genres
        : (linked && Array.isArray(linked.genres) ? linked.genres : []);
      effectiveEvents.push({
        profileId: pid,
        profileName: ev.profileName || (profMeta.get(pid) && profMeta.get(pid).name) || "Main",
        itemId: ev.itemId || ev.id,
        title: ev.title || (linked && linked.title) || "Untitled",
        mediaType: ev.mediaType || (linked && linked.mediaType) || "VIDEO",
        genres,
        watchedMs: Number(ev.watchedMs) || 0,
        timestampMs: Number(ev.timestampMs) || 0,
        hourOfDay: Number.isFinite(Number(ev.hourOfDay)) ? Math.max(0, Math.min(23, Number(ev.hourOfDay))) : 20,
        dayOfWeek: Number.isFinite(Number(ev.dayOfWeek)) ? Math.max(0, Math.min(6, Number(ev.dayOfWeek))) : 5,
        isBaseline: false,
      });
      if (ev.itemId) coveredItems.add(ev.itemId);
    });

    // Baseline backfill from already-watched items without session events
    const defProf = getActiveProfile();
    (state.items || []).forEach((it) => {
      if (!it || coveredItems.has(it.id)) return;
      const playedAt = Number(it.lastPlayedAt) || 0;
      const isWatched = it.watchStatus === "WATCHED" || Number(it.playbackPositionMs) > 5000;
      if (!playedAt || !isWatched) return;
      let estMs = 15 * 60000;
      if (it.watchStatus === "WATCHED" && Number(it.durationMs) > 0) {
        estMs = Number(it.durationMs) * Math.max(1, Math.min(5, Number(it.playCount) || 1));
      } else if (Number(it.playbackPositionMs) > 5000) {
        estMs = Number(it.playbackPositionMs);
      } else if (Number(it.durationMs) > 0) {
        estMs = Math.max(60000, Math.round(Number(it.durationMs) * 0.25));
      }
      const d = new Date(playedAt);
      effectiveEvents.push({
        profileId: defProf.id,
        profileName: defProf.name,
        itemId: it.id,
        title: it.title || "Untitled",
        mediaType: it.mediaType || "VIDEO",
        genres: Array.isArray(it.genres) ? it.genres : [],
        watchedMs: estMs,
        timestampMs: playedAt,
        hourOfDay: d.getHours(),
        dayOfWeek: d.getDay(),
        isBaseline: true,
      });
    });

    function summarize(evList) {
      let totalMs = 0;
      const titles = new Set();
      let hasBaseline = false;
      const genreMap = new Map();
      const hourTotals = new Array(24).fill(0);
      const hourCounts = new Array(24).fill(0);
      const heatTotals = Array.from({ length: 7 }, () => new Array(24).fill(0));
      const heatCounts = Array.from({ length: 7 }, () => new Array(24).fill(0));

      const daily = [];
      const dailyIndex = new Map();
      const now = new Date();
      for (let i = 13; i >= 0; i--) {
        const dt = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
        const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`;
        const label = dt.toLocaleDateString(undefined, { month: "short", day: "numeric" });
        const row = { dateKey: key, label, totalMs: 0 };
        daily.push(row);
        dailyIndex.set(key, row);
      }

      evList.forEach((ev) => {
        if (ev.isBaseline) hasBaseline = true;
        totalMs += ev.watchedMs;
        titles.add(ev.itemId || ev.title);
        const fallbackGenre = ev.mediaType === "MOVIE" ? "Movies"
          : (ev.mediaType === "EPISODE" || ev.mediaType === "SERIES") ? "TV & Series"
          : ev.mediaType === "AUDIO" ? "Music & Audio"
          : ev.mediaType === "GAME" ? "Retro Games" : "General Video";
        const gList = (ev.genres && ev.genres.length) ? Array.from(new Set(ev.genres)) : [fallbackGenre];
        const share = Math.max(1, Math.round(ev.watchedMs / gList.length));
        gList.forEach((g) => {
          const cur = genreMap.get(g) || { genre: g, totalMs: 0, sessions: 0 };
          cur.totalMs += share;
          cur.sessions += 1;
          genreMap.set(g, cur);
        });
        const hr = Math.max(0, Math.min(23, ev.hourOfDay));
        const dow = Math.max(0, Math.min(6, ev.dayOfWeek));
        hourTotals[hr] += ev.watchedMs;
        hourCounts[hr] += 1;
        heatTotals[dow][hr] += ev.watchedMs;
        heatCounts[dow][hr] += 1;
        if (ev.timestampMs > 0) {
          const dt = new Date(ev.timestampMs);
          const dk = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(dt.getDate()).padStart(2, "0")}`;
          if (dailyIndex.has(dk)) dailyIndex.get(dk).totalMs += ev.watchedMs;
        }
      });

      const genreArr = Array.from(genreMap.values()).sort((a, b) => b.totalMs - a.totalMs);
      const totalGenreMs = Math.max(1, genreArr.reduce((acc, g) => acc + g.totalMs, 0));
      genreArr.forEach((g) => { g.sharePct = (g.totalMs * 100) / totalGenreMs; });

      let peakHour = 20;
      let peakHourMs = -1;
      for (let h = 0; h < 24; h++) {
        if (hourTotals[h] > peakHourMs) { peakHourMs = hourTotals[h]; peakHour = h; }
      }
      let peakDay = 5;
      let peakDayMs = -1;
      for (let d = 0; d < 7; d++) {
        const sumD = heatTotals[d].reduce((a, b) => a + b, 0);
        if (sumD > peakDayMs) { peakDayMs = sumD; peakDay = d; }
      }

      const hourly = hourTotals.map((ms, h) => ({ hour: h, totalMs: ms, sessions: hourCounts[h] }));
      const heatmap = [];
      for (let d = 0; d < 7; d++) {
        for (let h = 0; h < 24; h++) {
          heatmap.push({ day: d, hour: h, totalMs: heatTotals[d][h], sessions: heatCounts[d][h] });
        }
      }

      return {
        totalViewingTimeMs: totalMs,
        sessionsCount: evList.length,
        uniqueTitlesCount: titles.size,
        averageSessionMs: evList.length ? Math.round(totalMs / evList.length) : 0,
        topGenre: genreArr.length ? genreArr[0].genre : "—",
        peakHour,
        peakDay,
        genreBreakdown: genreArr,
        hourlyFrequency: hourly,
        timeHeatmap: heatmap,
        dailyRecent: daily,
        includesEstimatedBaseline: hasBaseline,
      };
    }

    const profileComparison = Array.from(profMeta.values()).map((pm) => {
      const evs = effectiveEvents.filter((e) => e.profileId === pm.id);
      const s = summarize(evs);
      return { ...pm, ...s };
    }).sort((a, b) => b.totalViewingTimeMs - a.totalViewingTimeMs);

    const activeList = selectedProfileId === "ALL"
      ? effectiveEvents
      : effectiveEvents.filter((e) => e.profileId === selectedProfileId);
    const activeSummary = summarize(activeList);

    return {
      profiles: Array.from(profMeta.values()),
      profileComparison,
      activeBucket: activeSummary,
    };
  }

  function renderWatchStatsView() {
    const d3 = window.d3;
    const tip = ensureWebStatsTooltip();
    const hideTip = () => { tip.style.opacity = "0"; };
    const showTip = (evt, html) => {
      tip.innerHTML = html;
      tip.style.opacity = "1";
      tip.style.left = Math.min(window.innerWidth - 230, Math.max(12, evt.clientX + 14)) + "px";
      tip.style.top = Math.max(12, evt.clientY - 42) + "px";
    };

    const statsData = computeWebWatchStats(state.statsProfileId || "ALL");
    const bucket = statsData.activeBucket;
    const DAY_NAMES = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
    const COLORS = ["#00d8ff", "#a78bfa", "#10f59e", "#fbbf24", "#38bdf8", "#fb7185", "#34d399"];

    const selProf = state.statsProfileId === "ALL"
      ? { name: "All Profiles" }
      : (statsData.profiles.find((p) => p.id === state.statsProfileId) || { name: "Profile" });

    viewEl.innerHTML = `
      <div class="stats-dashboard">
        <div class="stats-hero">
          <div>
            <div class="stats-hero-title">Watch Statistics</div>
            <div class="stats-hero-sub">Viewing duration, genre mix, and peak watch windows powered by D3.js · ${escapeHtml(selProf.name)}</div>
          </div>
          <div class="stats-profile-pills" id="stats-profile-pills"></div>
        </div>
        <div id="stats-body-slot"></div>
      </div>
    `;

    const pillsWrap = document.getElementById("stats-profile-pills");
    const addPill = (id, label, colorHex) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "stats-profile-pill" + ((state.statsProfileId || "ALL") === id ? " active" : "");
      btn.innerHTML = `<span class="stats-pill-dot" style="background:${colorHex}"></span><span>${escapeHtml(label)}</span>`;
      btn.addEventListener("click", () => {
        state.statsProfileId = id;
        renderWatchStatsView();
      });
      pillsWrap.appendChild(btn);
    };
    addPill("ALL", "All Profiles", "#00d8ff");
    statsData.profiles.forEach((p) => addPill(p.id, `${p.name} (${p.maxRating})`, p.color));

    const bodySlot = document.getElementById("stats-body-slot");
    if (!d3) {
      bodySlot.innerHTML = `<div class="empty-panel">D3.js library failed to load. Refresh the page.</div>`;
      return;
    }

    if (!bucket.totalViewingTimeMs) {
      bodySlot.innerHTML = `
        <div class="empty-panel">
          <h3>No Watch History Yet</h3>
          <p>Play movies, episodes, or music on this host or Android to populate Watch Statistics for ${escapeHtml(selProf.name)}.</p>
        </div>
      `;
      return;
    }

    bodySlot.innerHTML = `
      <div class="stats-kpi-grid">
        <div class="stats-kpi-card">
          <div class="stats-kpi-label">Total Viewing Time</div>
          <div class="stats-kpi-value" style="color:#00d8ff">${formatStatsDuration(bucket.totalViewingTimeMs)}</div>
          <div class="stats-kpi-sub">${bucket.sessionsCount} watch sessions</div>
        </div>
        <div class="stats-kpi-card">
          <div class="stats-kpi-label">Titles Watched</div>
          <div class="stats-kpi-value" style="color:#a78bfa">${bucket.uniqueTitlesCount}</div>
          <div class="stats-kpi-sub">Avg ${formatStatsDuration(bucket.averageSessionMs)} / session</div>
        </div>
        <div class="stats-kpi-card">
          <div class="stats-kpi-label">Top Genre</div>
          <div class="stats-kpi-value" style="color:#10f59e">${escapeHtml(bucket.topGenre)}</div>
          <div class="stats-kpi-sub">${bucket.genreBreakdown[0] ? Math.round(bucket.genreBreakdown[0].sharePct) + "% of watch time" : ""}</div>
        </div>
        <div class="stats-kpi-card">
          <div class="stats-kpi-label">Peak Watch Window</div>
          <div class="stats-kpi-value" style="color:#fbbf24">${formatStatsHour(bucket.peakHour)}</div>
          <div class="stats-kpi-sub">Most active on ${DAY_NAMES[bucket.peakDay] || "Fri"}</div>
        </div>
      </div>
      <div class="stats-charts-grid" style="margin-top:16px">
        <div class="stats-chart-card">
          <div class="stats-chart-head">
            <div class="stats-chart-title">14-Day Viewing Activity</div>
            <div class="stats-chart-sub">${escapeHtml(selProf.name)} · ${formatStatsDuration(bucket.totalViewingTimeMs)}</div>
          </div>
          <div class="stats-svg-wrap" id="web-d3-daily"></div>
        </div>
        <div class="stats-chart-card">
          <div class="stats-chart-head">
            <div class="stats-chart-title">Viewing Time by Profile</div>
            <div class="stats-chart-sub">${statsData.profileComparison.length} profiles</div>
          </div>
          <div class="stats-svg-wrap" id="web-d3-profiles"></div>
        </div>
        <div class="stats-chart-card full-span">
          <div class="stats-chart-head">
            <div class="stats-chart-title">Genre Breakdown</div>
            <div class="stats-chart-sub">${bucket.genreBreakdown.length} categories</div>
          </div>
          <div class="stats-genre-split">
            <div class="stats-svg-wrap" id="web-d3-genre-donut"></div>
            <div class="stats-genre-legend" id="web-d3-genre-legend"></div>
          </div>
        </div>
        <div class="stats-chart-card">
          <div class="stats-chart-head">
            <div class="stats-chart-title">Viewing by Time of Day</div>
            <div class="stats-chart-sub">Peak: ${formatStatsHour(bucket.peakHour)}</div>
          </div>
          <div class="stats-svg-wrap" id="web-d3-hourly"></div>
        </div>
        <div class="stats-chart-card">
          <div class="stats-chart-head">
            <div class="stats-chart-title">Day &amp; Hour Heatmap</div>
            <div class="stats-chart-sub">Busiest: ${DAY_NAMES[bucket.peakDay]} · ${formatStatsHour(bucket.peakHour)}</div>
          </div>
          <div class="stats-svg-wrap" id="web-d3-heatmap"></div>
        </div>
      </div>
    `;

    // 1. 14-Day Bar Chart
    {
      const w = 480, h = 210, m = { top: 14, right: 12, bottom: 32, left: 42 };
      const iw = w - m.left - m.right, ih = h - m.top - m.bottom;
      const svg = d3.select("#web-d3-daily").append("svg").attr("viewBox", `0 0 ${w} ${h}`);
      const grad = svg.append("defs").append("linearGradient").attr("id", "webDailyGrad").attr("x1", "0%").attr("y1", "0%").attr("x2", "0%").attr("y2", "100%");
      grad.append("stop").attr("offset", "0%").attr("stop-color", "#00d8ff");
      grad.append("stop").attr("offset", "100%").attr("stop-color", "#a78bfa");
      const g = svg.append("g").attr("transform", `translate(${m.left},${m.top})`);
      const x = d3.scaleBand().domain(bucket.dailyRecent.map((d) => d.label)).range([0, iw]).padding(0.28);
      const maxMin = Math.max(30, d3.max(bucket.dailyRecent, (d) => d.totalMs / 60000) || 30);
      const y = d3.scaleLinear().domain([0, maxMin]).nice().range([ih, 0]);
      g.append("g").call(d3.axisLeft(y).ticks(4).tickFormat((d) => d >= 60 ? `${Math.round(d / 6) / 10}h` : `${Math.round(d)}m`))
        .call((ax) => ax.select(".domain").remove()).call((ax) => ax.selectAll("text").attr("fill", "#9fb0cc").attr("font-size", "10px"));
      g.append("g").attr("transform", `translate(0,${ih})`).call(d3.axisBottom(x).tickValues(bucket.dailyRecent.filter((_, i) => i % 2 === 0).map((d) => d.label)))
        .call((ax) => ax.select(".domain").attr("stroke", "rgba(255,255,255,0.14)")).call((ax) => ax.selectAll("text").attr("fill", "#9fb0cc").attr("font-size", "10px"));
      g.selectAll("rect").data(bucket.dailyRecent).join("rect")
        .attr("x", (d) => x(d.label)).attr("y", (d) => y(d.totalMs / 60000))
        .attr("width", x.bandwidth()).attr("height", (d) => Math.max(2, ih - y(d.totalMs / 60000)))
        .attr("rx", 4).attr("fill", (d) => d.totalMs > 0 ? "url(#webDailyGrad)" : "rgba(255,255,255,0.08)")
        .on("mousemove", (evt, d) => showTip(evt, `<strong>${escapeHtml(d.label)}</strong><br/>Watched: ${formatStatsDuration(d.totalMs)}`))
        .on("mouseleave", hideTip);
    }

    // 2. Profile Comparison Bar Chart
    {
      const pData = statsData.profileComparison;
      const w = 480, h = Math.max(150, pData.length * 40 + 34), m = { top: 10, right: 64, bottom: 20, left: 112 };
      const iw = w - m.left - m.right, ih = h - m.top - m.bottom;
      const svg = d3.select("#web-d3-profiles").append("svg").attr("viewBox", `0 0 ${w} ${h}`);
      const g = svg.append("g").attr("transform", `translate(${m.left},${m.top})`);
      const py = d3.scaleBand().domain(pData.map((d) => `${d.name} (${d.maxRating})`)).range([0, ih]).padding(0.32);
      const px = d3.scaleLinear().domain([0, Math.max(60000, d3.max(pData, (d) => d.totalViewingTimeMs) || 60000)]).range([0, iw]);
      g.append("g").call(d3.axisLeft(py)).call((ax) => ax.select(".domain").remove()).call((ax) => ax.selectAll("line").remove())
        .call((ax) => ax.selectAll("text").attr("fill", "#f8fafc").attr("font-size", "11px").attr("font-weight", "700"));
      g.selectAll("rect.fill").data(pData).join("rect")
        .attr("x", 0).attr("y", (d) => py(`${d.name} (${d.maxRating})`))
        .attr("width", (d) => d.totalViewingTimeMs > 0 ? Math.max(8, px(d.totalViewingTimeMs)) : 0)
        .attr("height", py.bandwidth()).attr("rx", 6).attr("fill", (d) => d.color)
        .on("mousemove", (evt, d) => showTip(evt, `<strong>${escapeHtml(d.name)}</strong><br/>Total: ${formatStatsDuration(d.totalViewingTimeMs)}<br/>Sessions: ${d.sessionsCount}`))
        .on("mouseleave", hideTip);
      g.selectAll("text.val").data(pData).join("text")
        .attr("x", (d) => px(d.totalViewingTimeMs) + 8)
        .attr("y", (d) => py(`${d.name} (${d.maxRating})`) + py.bandwidth() / 2 + 4)
        .attr("fill", "#9fb0cc").attr("font-size", "11px").attr("font-weight", "700")
        .text((d) => formatStatsDuration(d.totalViewingTimeMs));
    }

    // 3. Genre Donut + Legend
    {
      const genres = bucket.genreBreakdown.slice(0, 7);
      const size = 220, r = 92, ir = 58;
      const svg = d3.select("#web-d3-genre-donut").append("svg").attr("viewBox", `0 0 ${size} ${size}`)
        .append("g").attr("transform", `translate(${size / 2},${size / 2})`);
      const color = d3.scaleOrdinal().domain(genres.map((d) => d.genre)).range(COLORS);
      const pie = d3.pie().sort(null).padAngle(0.03).value((d) => Math.max(1, d.totalMs));
      const arc = d3.arc().innerRadius(ir).outerRadius(r).cornerRadius(5);
      const arcH = d3.arc().innerRadius(ir).outerRadius(r + 6).cornerRadius(5);
      const cTop = svg.append("text").attr("text-anchor", "middle").attr("dy", "-0.15em").attr("fill", "#fff").attr("font-size", "17px").attr("font-weight", "800").text(formatStatsDuration(bucket.totalViewingTimeMs));
      const cSub = svg.append("text").attr("text-anchor", "middle").attr("dy", "1.3em").attr("fill", "#9fb0cc").attr("font-size", "11px").text(bucket.topGenre);

      svg.selectAll("path").data(pie(genres)).join("path").attr("d", arc).attr("fill", (d) => color(d.data.genre)).style("cursor", "pointer")
        .on("mouseenter", function (evt, d) {
          d3.select(this).transition().duration(120).attr("d", arcH);
          cTop.text(`${Math.round(d.data.sharePct)}%`);
          cSub.text(d.data.genre);
          showTip(evt, `<strong>${escapeHtml(d.data.genre)}</strong><br/>${formatStatsDuration(d.data.totalMs)} (${d.data.sharePct.toFixed(1)}%)`);
        })
        .on("mousemove", (evt, d) => showTip(evt, `<strong>${escapeHtml(d.data.genre)}</strong><br/>${formatStatsDuration(d.data.totalMs)} (${d.data.sharePct.toFixed(1)}%)`))
        .on("mouseleave", function () {
          d3.select(this).transition().duration(120).attr("d", arc);
          cTop.text(formatStatsDuration(bucket.totalViewingTimeMs));
          cSub.text(bucket.topGenre);
          hideTip();
        });

      const leg = document.getElementById("web-d3-genre-legend");
      const maxG = Math.max(1, genres[0] ? genres[0].totalMs : 1);
      genres.forEach((gItem) => {
        const c = color(gItem.genre);
        const pct = Math.max(4, Math.round((gItem.totalMs / maxG) * 100));
        const row = document.createElement("div");
        row.className = "stats-genre-row";
        row.innerHTML = `
          <div class="stats-genre-row-top">
            <span><span style="display:inline-block;width:9px;height:9px;border-radius:999px;background:${c};margin-right:7px"></span>${escapeHtml(gItem.genre)}</span>
            <span style="color:${c}">${formatStatsDuration(gItem.totalMs)} · ${Math.round(gItem.sharePct)}%</span>
          </div>
          <div class="stats-genre-bar-track"><div class="stats-genre-bar-fill" style="width:${pct}%;background:${c}"></div></div>
        `;
        leg.appendChild(row);
      });
    }

    // 4. 24h Viewing Time Histogram + 7x24 Heatmap
    {
      const hw = 480, hh = 215, hm = { top: 14, right: 10, bottom: 32, left: 38 };
      const hiw = hw - hm.left - hm.right, hih = hh - hm.top - hm.bottom;
      const svg = d3.select("#web-d3-hourly").append("svg").attr("viewBox", `0 0 ${hw} ${hh}`);
      const g = svg.append("g").attr("transform", `translate(${hm.left},${hm.top})`);
      const x = d3.scaleBand().domain(bucket.hourlyFrequency.map((d) => d.hour)).range([0, hiw]).padding(0.2);
      const maxM = Math.max(15, d3.max(bucket.hourlyFrequency, (d) => d.totalMs / 60000) || 15);
      const y = d3.scaleLinear().domain([0, maxM]).nice().range([hih, 0]);
      g.append("g").call(d3.axisLeft(y).ticks(4).tickFormat((d) => d >= 60 ? `${Math.round(d / 6) / 10}h` : `${Math.round(d)}m`))
        .call((ax) => ax.select(".domain").remove()).call((ax) => ax.selectAll("text").attr("fill", "#9fb0cc").attr("font-size", "10px"));
      g.append("g").attr("transform", `translate(0,${hih})`).call(d3.axisBottom(x).tickValues([0, 3, 6, 9, 12, 15, 18, 21]).tickFormat((d) => formatStatsHourShort(d)))
        .call((ax) => ax.select(".domain").attr("stroke", "rgba(255,255,255,0.14)")).call((ax) => ax.selectAll("text").attr("fill", "#9fb0cc").attr("font-size", "10px"));
      g.selectAll("rect").data(bucket.hourlyFrequency).join("rect")
        .attr("x", (d) => x(d.hour)).attr("y", (d) => y(d.totalMs / 60000))
        .attr("width", x.bandwidth()).attr("height", (d) => Math.max(2, hih - y(d.totalMs / 60000)))
        .attr("rx", 3).attr("fill", (d) => d.hour === bucket.peakHour && d.totalMs > 0 ? "#10f59e" : (d.totalMs > 0 ? "#00d8ff" : "rgba(255,255,255,0.08)"))
        .on("mousemove", (evt, d) => showTip(evt, `<strong>${formatStatsHour(d.hour)}</strong><br/>Watched: ${formatStatsDuration(d.totalMs)}<br/>Sessions: ${d.sessions}`))
        .on("mouseleave", hideTip);

      const cw = 480, ch = 215, cm = { top: 10, right: 8, bottom: 28, left: 38 };
      const ciw = cw - cm.left - cm.right, cih = ch - cm.top - cm.bottom;
      const csvg = d3.select("#web-d3-heatmap").append("svg").attr("viewBox", `0 0 ${cw} ${ch}`);
      const cg = csvg.append("g").attr("transform", `translate(${cm.left},${cm.top})`);
      const cx = d3.scaleBand().domain(d3.range(24)).range([0, ciw]).padding(0.14);
      const cy = d3.scaleBand().domain(d3.range(7)).range([0, cih]).padding(0.16);
      const maxCell = Math.max(1, d3.max(bucket.timeHeatmap, (c) => c.totalMs) || 1);
      const cCol = d3.scaleLinear().domain([0, maxCell * 0.45, maxCell]).range(["#1b2640", "#00d8ff", "#10f59e"]);
      cg.append("g").call(d3.axisLeft(cy).tickFormat((d) => DAY_NAMES[d] || ""))
        .call((ax) => ax.select(".domain").remove()).call((ax) => ax.selectAll("line").remove())
        .call((ax) => ax.selectAll("text").attr("fill", "#f8fafc").attr("font-size", "10.5px").attr("font-weight", "600"));
      cg.append("g").attr("transform", `translate(0,${cih})`).call(d3.axisBottom(cx).tickValues([0, 4, 8, 12, 16, 20]).tickFormat((d) => formatStatsHourShort(d)))
        .call((ax) => ax.select(".domain").remove()).call((ax) => ax.selectAll("line").remove())
        .call((ax) => ax.selectAll("text").attr("fill", "#9fb0cc").attr("font-size", "10px"));
      cg.selectAll("rect").data(bucket.timeHeatmap).join("rect")
        .attr("x", (d) => cx(d.hour)).attr("y", (d) => cy(d.day))
        .attr("width", cx.bandwidth()).attr("height", cy.bandwidth()).attr("rx", 3)
        .attr("fill", (d) => d.totalMs > 0 ? cCol(d.totalMs) : "rgba(255,255,255,0.05)")
        .on("mousemove", (evt, d) => showTip(evt, `<strong>${DAY_NAMES[d.day]} at ${formatStatsHour(d.hour)}</strong><br/>Watched: ${formatStatsDuration(d.totalMs)}<br/>Sessions: ${d.sessions}`))
        .on("mouseleave", hideTip);
    }
  }

  function formatDvrDateTime(ms) {
    if (!ms || ms <= 0) return "";
    const d = new Date(ms);
    return d.toLocaleString([], { month: "short", day: "numeric", hour: "2-digit", minute: "2-digit" });
  }

  function formatDvrTimeOnly(ms) {
    if (!ms || ms <= 0) return "";
    return new Date(ms).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  }

  function formatBytesDetailed(bytes) {
    const b = Number(bytes) || 0;
    if (b <= 0) return "0 MB";
    if (b >= 1024 * 1024 * 1024) return `${(b / (1024 * 1024 * 1024)).toFixed(2)} GB`;
    if (b >= 1024 * 1024) return `${(b / (1024 * 1024)).toFixed(1)} MB`;
    return `${Math.max(1, Math.round(b / 1024))} KB`;
  }

  function openIptvImportModal() {
    if (!iptvImportModal) return;
    state.iptvUploadedText = "";
    state.iptvUploadedFileName = "";
    state.iptvUploadedXmltv = "";
    if (iptvSrcName) iptvSrcName.value = "";
    if (iptvM3uUrl) iptvM3uUrl.value = "";
    if (iptvXmltvUrl) iptvXmltvUrl.value = "";
    if (iptvRawContent) iptvRawContent.value = "";
    if (iptvFileLabel) iptvFileLabel.textContent = "No local file selected";
    iptvImportModal.classList.remove("hidden");
  }

  function closeIptvImportModal() {
    if (iptvImportModal) iptvImportModal.classList.add("hidden");
  }

  function toDatetimeLocalValue(ms) {
    const d = new Date(ms);
    const pad = (n) => String(n).padStart(2, "0");
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }

  function openDvrScheduleModal(preChannelId = "", preTitle = "", preStartMs = null, preDurationMin = 60) {
    if (!dvrScheduleModal) return;
    const channels = (state.dvr && state.dvr.channels) || [];
    if (!channels.length) {
      showToast("Add an M3U, M3U8, XML, or HDHomeRun source first");
      openIptvImportModal();
      return;
    }
    if (dvrSchedChannel) {
      dvrSchedChannel.innerHTML = channels
        .map((c) => `<option value="${escapeHtml(c.id)}">${c.number ? `${escapeHtml(c.number)} · ` : ""}${escapeHtml(c.name)}</option>`)
        .join("");
      if (preChannelId) dvrSchedChannel.value = preChannelId;
    }
    const selCh = channels.find((c) => c.id === (preChannelId || (dvrSchedChannel && dvrSchedChannel.value))) || channels[0];
    if (dvrSchedTitle) {
      dvrSchedTitle.value = preTitle || (selCh && selCh.nowPlaying && selCh.nowPlaying.title) || `${selCh ? selCh.name : "Live TV"} Recording`;
    }
    const startTarget = preStartMs || (Date.now() + 5 * 60 * 1000);
    if (dvrSchedStart) dvrSchedStart.value = toDatetimeLocalValue(startTarget);
    if (dvrSchedDuration) dvrSchedDuration.value = String(preDurationMin || 60);
    dvrScheduleModal.classList.remove("hidden");
  }

  function closeDvrScheduleModal() {
    if (dvrScheduleModal) dvrScheduleModal.classList.add("hidden");
  }

  async function startInstantDvrForChannel(ch, customTitle = "") {
    if (!ch) return;
    try {
      const title = customTitle || (ch.nowPlaying && ch.nowPlaying.title) || `${ch.name} Live`;
      const subtitle = (ch.nowPlaying && ch.nowPlaying.subtitle) || "";
      const res = await apiJson("/api/dvr/record", {
        method: "POST",
        body: JSON.stringify({
          channelId: ch.id,
          title,
          subtitle,
          durationMinutes: 60,
        }),
      });
      showToast(`Recording started: ${(res.recording && res.recording.title) || ch.name}`);
      await loadDvrState(state.view === "dvr");
    } catch (err) {
      showToast(err.message || "Failed to start DVR recording");
    }
  }

  async function stopDvrById(recordingId) {
    try {
      await apiJson("/api/dvr/stop", { method: "POST", body: JSON.stringify({ recordingId }) });
      showToast("Stopping & finalizing DVR recording...");
      setTimeout(() => loadDvrState(state.view === "dvr"), 700);
    } catch (err) {
      showToast(err.message || "Could not stop recording");
    }
  }

  async function discoverHdHomeRunNow(manualHost = "") {
    try {
      showToast("Scanning LAN for HDHomeRun tuners...");
      const res = await apiJson("/api/dvr/iptv/discover", {
        method: "POST",
        body: JSON.stringify({ manualHost }),
      });
      state.hdhrDevices = res.devices || [];
      if (state.hdhrDevices.length === 0) {
        showToast("No HDHomeRun devices found on LAN");
      } else {
        showToast(`Found ${state.hdhrDevices.length} HDHomeRun tuner(s)`);
        state.dvrTab = "sources";
      }
      if (state.view === "dvr") renderDvrView();
    } catch (err) {
      showToast(err.message || "HDHomeRun discovery failed");
    }
  }

  async function detectUsbCoaxTunersNow(silent = false) {
    try {
      if (!silent) showToast("Scanning USB & capture buses for coax antenna tuners...");
      const res = await apiJson("/api/dvr/usb-tuner/detect", { method: "POST", body: "{}" });
      const prevPl = (state.usbCoax && state.usbCoax.playlists) || [];
      const merged = { ...(state.usbCoax || {}), ...(res || {}) };
      if (!merged.playlists || !merged.playlists.length) merged.playlists = prevPl;
      state.usbCoax = merged;
      const devs = (merged && (merged.tuners || merged.devices)) || [];
      if (devs.length && !devs.some((d) => d.id === state.usbCoaxForm.deviceId)) {
        state.usbCoaxForm.deviceId = devs[0].id || "";
        const defStd = devs[0].defaultStandard || (Array.isArray(devs[0].supportedStandards) && devs[0].supportedStandards[0]) || "";
        if (defStd) state.usbCoaxForm.standard = defStd;
      }
      if (!silent) {
        showToast(devs.length ? `Detected ${devs.length} USB coax/capture device(s)` : "No USB coax hardware detected yet");
      }
      if (state.view === "dvr") renderDvrView();
    } catch (err) {
      if (!silent) showToast(err.message || "USB coax detection failed");
    }
  }

  async function scanUsbCoaxToM3uNow() {
    if (state.usbCoaxScanning) return;
    state.usbCoaxScanning = true;
    if (state.view === "dvr") renderDvrView();
    try {
      const f = state.usbCoaxForm || {};
      const res = await apiJson("/api/dvr/usb-tuner/scan", {
        method: "POST",
        body: JSON.stringify({
          deviceId: f.deviceId || "",
          standard: f.standard || "ATSC",
          country: (f.country || "US").trim() || "US",
          freqMhz: (f.freqMhz || "").trim(),
          channelName: (f.channelName || "").trim(),
          fileName: (f.fileName || "usb_coax_antenna.m3u").trim() || "usb_coax_antenna.m3u",
          autoImport: f.autoImport !== false,
        }),
      });
      if (res && res.usbTuner) state.usbCoax = res.usbTuner;
      if (res && res.playlist && res.playlist.id) {
        state.usbCoaxPreviewId = res.playlist.id;
        state.usbCoaxPreviewText = res.m3uContent || res.m3uText || "";
      }
      if (res && res.ok) {
        const chCount = (res.playlist && res.playlist.channelCount) || res.channelCount || 0;
        showToast(`Created .m3u (${chCount} channel${chCount === 1 ? "" : "s"})${res.importedSource || res.imported ? " & added to Live TV" : ""}`);
      } else {
        showToast((res && (res.error || res.message)) || "Scan completed with no playable lock");
      }
      await loadDvrState(state.view === "dvr");
    } catch (err) {
      showToast(err.message || "USB coax scan failed");
    } finally {
      state.usbCoaxScanning = false;
      if (state.view === "dvr") renderDvrView();
    }
  }

  async function convertScanFileToM3uNow() {
    const raw = (state.usbCoaxScanFileText || "").trim();
    if (!raw) {
      showToast("Upload or paste a channels.conf / dvbv5 / scan output first");
      return;
    }
    state.usbCoaxScanning = true;
    if (state.view === "dvr") renderDvrView();
    try {
      const f = state.usbCoaxForm || {};
      const res = await apiJson("/api/dvr/usb-tuner/convert", {
        method: "POST",
        body: JSON.stringify({
          deviceId: f.deviceId || "",
          standard: f.standard || "ATSC",
          fileName: (f.fileName || "usb_coax_antenna.m3u").trim() || "usb_coax_antenna.m3u",
          scanOutput: raw,
          autoImport: f.autoImport !== false,
        }),
      });
      if (res && res.usbTuner) state.usbCoax = res.usbTuner;
      if (res && res.playlist && res.playlist.id) {
        state.usbCoaxPreviewId = res.playlist.id;
        state.usbCoaxPreviewText = res.m3uContent || res.m3uText || "";
      }
      showToast(res && res.ok
        ? `Converted scan to .m3u (${(res.playlist && res.playlist.channelCount) || res.channelCount || 0} channels)`
        : ((res && (res.error || res.message)) || "Could not parse scan output"));
      await loadDvrState(state.view === "dvr");
    } catch (err) {
      showToast(err.message || "Conversion to .m3u failed");
    } finally {
      state.usbCoaxScanning = false;
      if (state.view === "dvr") renderDvrView();
    }
  }

  async function previewUsbCoaxM3u(playlistId) {
    try {
      const res = await fetch(`/api/dvr/usb-tuner/playlist.m3u?id=${encodeURIComponent(playlistId || "")}`);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      state.usbCoaxPreviewId = playlistId;
      state.usbCoaxPreviewText = await res.text();
      if (state.view === "dvr") renderDvrView();
    } catch (err) {
      showToast(err.message || "Could not load .m3u preview");
    }
  }

  function renderDvrView() {
    const dvr = state.dvr || {
      sources: [],
      channels: [],
      recordings: [],
      storage: {},
      activeRecordingCount: 0,
      scheduledCount: 0,
      ffmpegAvailable: true,
    };
    const channels = dvr.channels || [];
    const recs = dvr.recordings || [];
    const sources = dvr.sources || [];
    const storage = dvr.storage || {};
    const activeCount = dvr.activeRecordingCount || 0;
    const schedCount = dvr.scheduledCount || 0;
    const compCount = storage.completedCount || recs.filter((r) => r.status === "COMPLETED").length;

    const q = (state.search || "").trim().toLowerCase();
    const filteredChannels = channels.filter((ch) => {
      if (state.dvrGroupFilter === "FAV" && !ch.isFavorite) return false;
      if (state.dvrGroupFilter !== "ALL" && state.dvrGroupFilter !== "FAV" && ch.groupTitle !== state.dvrGroupFilter) return false;
      if (!q) return true;
      const hay = `${ch.name} ${ch.number || ""} ${ch.groupTitle || ""} ${ch.sourceName || ""} ${(ch.nowPlaying && ch.nowPlaying.title) || ""}`.toLowerCase();
      return hay.includes(q);
    });

    const filteredRecs = recs.filter((r) => {
      if (!q) return true;
      return `${r.title} ${r.channelName} ${r.status}`.toLowerCase().includes(q);
    });

    const quotaGb = Number(storage.maxStorageGb || 0);
    const quotaText = quotaGb > 0 ? `${quotaGb} GB cap` : "Unlimited cap";
    const dvrUsedText = formatBytesDetailed(storage.dvrUsedBytes || 0);
    const diskFreeText = formatBytesDetailed(storage.diskFreeBytes || 0);

    viewEl.innerHTML = `
      <div class="section-header" style="flex-wrap:wrap;gap:10px">
        <div>
          <h2 class="section-title">Live TV, IPTV &amp; DVR</h2>
          <div style="font-size:12.5px;color:var(--text-sec);margin-top:2px">
            Stream &amp; record M3U, M3U8, XMLTV &amp; HDHomeRun broadcasts with scheduled timers and local disk quotas
          </div>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">
          <button class="btn-primary btn-pill btn-sm" id="dvr-add-iptv-btn">+ Add M3U / M3U8 / XML</button>
          <button class="btn-glass btn-pill btn-sm" id="dvr-usb-coax-btn">USB Coax &rarr; .M3U</button>
          <button class="btn-glass btn-pill btn-sm" id="dvr-find-hdhr-btn">Find HDHomeRun</button>
          <button class="btn-glass btn-pill btn-sm" id="dvr-open-sched-btn">+ Schedule DVR</button>
        </div>
      </div>

      <div class="dvr-hero-strip">
        <div class="dvr-metric-card">
          <span class="dvr-metric-label">Live Channels</span>
          <span class="dvr-metric-value">${channels.length}</span>
          <span class="dvr-metric-sub">${sources.length} source(s) configured</span>
        </div>
        <div class="dvr-metric-card">
          <span class="dvr-metric-label">Active &amp; Scheduled</span>
          <span class="dvr-metric-value" style="color:${activeCount > 0 ? "#ff6b81" : "#fff"}">${activeCount > 0 ? `<span class="sidebar-dvr-dot" style="margin-right:8px;vertical-align:middle"></span>` : ""}${activeCount} REC · ${schedCount} Queued</span>
          <span class="dvr-metric-sub">${dvr.ffmpegAvailable ? "FFmpeg stream-copy ready" : "Python HLS/TS fallback active"}</span>
        </div>
        <div class="dvr-metric-card">
          <span class="dvr-metric-label">Saved DVR Library</span>
          <span class="dvr-metric-value" style="color:var(--accent-2)">${compCount}</span>
          <span class="dvr-metric-sub">${storage.dvrFileCount || 0} local recording file(s)</span>
        </div>
        <div class="dvr-metric-card">
          <span class="dvr-metric-label">Local DVR Storage</span>
          <span class="dvr-metric-value">${escapeHtml(dvrUsedText)}</span>
          <span class="dvr-metric-sub">${escapeHtml(diskFreeText)} disk free · ${escapeHtml(quotaText)}</span>
        </div>
      </div>

      <div class="pill-tabs" style="margin-bottom:16px">
        <button class="pill-tab ${state.dvrTab === "channels" ? "active" : ""}" data-dvr-tab="channels">Live Channels &amp; EPG (${channels.length})</button>
        <button class="pill-tab ${state.dvrTab === "recordings" ? "active" : ""}" data-dvr-tab="recordings">DVR &amp; Scheduled (${recs.length})</button>
        <button class="pill-tab ${state.dvrTab === "storage" ? "active" : ""}" data-dvr-tab="storage">Local Storage Management</button>
        <button class="pill-tab ${state.dvrTab === "sources" ? "active" : ""}" data-dvr-tab="sources">Sources &amp; Tuners (${sources.length})</button>
      </div>
      <div id="dvr-tab-body"></div>
    `;

    viewEl.querySelector("#dvr-add-iptv-btn").addEventListener("click", openIptvImportModal);
    viewEl.querySelector("#dvr-usb-coax-btn").addEventListener("click", () => {
      state.dvrTab = "sources";
      renderDvrView();
      detectUsbCoaxTunersNow(true);
      setTimeout(() => {
        const card = document.getElementById("usb-coax-card");
        if (card && typeof card.scrollIntoView === "function") {
          card.scrollIntoView({ behavior: "smooth", block: "start" });
        }
      }, 60);
    });
    viewEl.querySelector("#dvr-find-hdhr-btn").addEventListener("click", () => discoverHdHomeRunNow(""));
    viewEl.querySelector("#dvr-open-sched-btn").addEventListener("click", () => openDvrScheduleModal());
    viewEl.querySelectorAll("[data-dvr-tab]").forEach((btn) => {
      btn.addEventListener("click", () => {
        state.dvrTab = btn.dataset.dvrTab;
        renderDvrView();
      });
    });

    const bodyEl = viewEl.querySelector("#dvr-tab-body");
    if (state.dvrTab === "channels") {
      const groups = ["ALL", "FAV", ...Array.from(new Set(channels.map((c) => c.groupTitle).filter(Boolean)))];
      const filterRow = document.createElement("div");
      filterRow.className = "filter-pills";
      filterRow.style.marginBottom = "14px";
      groups.forEach((g) => {
        const b = document.createElement("button");
        b.className = `filter-pill ${state.dvrGroupFilter === g ? "active" : ""}`;
        b.textContent = g === "ALL" ? "All Channels" : g === "FAV" ? "Favorites" : g;
        b.addEventListener("click", () => {
          state.dvrGroupFilter = g;
          renderDvrView();
        });
        filterRow.appendChild(b);
      });
      bodyEl.appendChild(filterRow);

      if (filteredChannels.length === 0) {
        const empty = document.createElement("div");
        empty.className = "empty-card";
        empty.innerHTML = channels.length === 0
          ? `No IPTV or M3U8 channels loaded yet. Click <strong>+ Add M3U / M3U8 / XML</strong> or <strong>Find HDHomeRun</strong> above to start watching and recording live TV.`
          : `No channels match your current filter.`;
        bodyEl.appendChild(empty);
        return;
      }

      const list = document.createElement("div");
      list.className = "dvr-channel-list";
      filteredChannels.forEach((ch) => {
        const row = document.createElement("div");
        row.className = "dvr-channel-row";
        const nowP = ch.nowPlaying;
        const upP = ch.upcomingPrograms || [];
        const initials = (ch.name || "TV").trim().slice(0, 3).toUpperCase();
        row.innerHTML = `
          <div class="dvr-ch-left">
            <div class="dvr-ch-logo">
              ${ch.logoUrl ? `<img src="${escapeHtml(ch.logoUrl)}" alt="" loading="lazy" />` : escapeHtml(initials)}
            </div>
            <div class="dvr-ch-meta">
              <div class="dvr-ch-title-row">
                ${ch.number ? `<span class="dvr-ch-num">${escapeHtml(ch.number)}</span>` : ""}
                <span class="dvr-ch-name">${escapeHtml(ch.name)}</span>
                <span class="badge-pill">${escapeHtml(ch.groupTitle || "Live TV")}</span>
                ${ch.isRecording ? `<span class="dvr-status-pill recording"><span class="sidebar-dvr-dot"></span>RECORDING</span>` : ""}
              </div>
              <div class="dvr-ch-epg">
                ${nowP
                  ? `<strong style="color:var(--accent-2)">NOW:</strong> ${escapeHtml(nowP.title)} (${formatDvrTimeOnly(nowP.startMs)} – ${formatDvrTimeOnly(nowP.endMs)})`
                  : `${escapeHtml(ch.sourceName || "IPTV")} · Ready for live stream &amp; DVR`}
              </div>
              ${upP.length ? `
              <div class="dvr-ch-upcoming">
                ${upP.slice(0, 3).map((p, idx) => `<button class="dvr-epg-chip" data-up-idx="${idx}" title="Click to schedule DVR for this broadcast">${formatDvrTimeOnly(p.startMs)} ${escapeHtml(p.title)}</button>`).join("")}
              </div>` : ""}
            </div>
          </div>
          <div class="dvr-ch-actions">
            <button class="btn-primary btn-pill btn-sm ch-watch-btn">&#9654; Watch</button>
            ${ch.isRecording
              ? `<button class="btn-danger btn-pill btn-sm ch-stop-rec-btn">&#9632; Stop REC</button>`
              : `<button class="btn-glass btn-pill btn-sm ch-rec-btn" style="color:#ff6b81;border-color:rgba(255,71,87,0.4)">&#9679; Record</button>`}
            <button class="btn-ghost btn-pill btn-sm ch-sched-btn">Schedule</button>
            <button class="btn-ghost btn-pill btn-sm ch-fav-btn">${ch.isFavorite ? "&#9829;" : "&#9734;"}</button>
          </div>
        `;
        row.querySelector(".ch-watch-btn").addEventListener("click", () => playLiveChannel(ch));
        if (ch.isRecording) {
          row.querySelector(".ch-stop-rec-btn").addEventListener("click", () => stopDvrById(ch.activeRecordingId));
        } else {
          row.querySelector(".ch-rec-btn").addEventListener("click", () => startInstantDvrForChannel(ch));
        }
        row.querySelector(".ch-sched-btn").addEventListener("click", () => openDvrScheduleModal(ch.id));
        row.querySelector(".ch-fav-btn").addEventListener("click", async () => {
          await apiJson("/api/dvr/iptv/channel/favorite", {
            method: "POST",
            body: JSON.stringify({ channelId: ch.id }),
          });
          await loadDvrState(true);
        });
        row.querySelectorAll("[data-up-idx]").forEach((chip) => {
          chip.addEventListener("click", () => {
            const p = upP[Number(chip.dataset.upIdx)];
            if (!p) return;
            const durMin = Math.max(15, Math.round((p.endMs - p.startMs) / 60000));
            openDvrScheduleModal(ch.id, p.title, p.startMs, durMin);
          });
        });
        list.appendChild(row);
      });
      bodyEl.appendChild(list);
      return;
    }

    if (state.dvrTab === "recordings") {
      if (filteredRecs.length === 0) {
        bodyEl.innerHTML = `<div class="empty-card">No DVR recordings or scheduled timers yet. Start a recording from <strong>Live Channels &amp; EPG</strong> or click <strong>+ Schedule DVR</strong>.</div>`;
        return;
      }
      const list = document.createElement("div");
      list.className = "dvr-channel-list";
      filteredRecs.forEach((rec) => {
        const st = String(rec.status || "").toUpperCase();
        const stCls = st.toLowerCase();
        const row = document.createElement("div");
        row.className = "dvr-channel-row";
        const timeRange = st === "SCHEDULED"
          ? `Starts ${formatDvrDateTime(rec.scheduledStartMs)} → ${formatDvrTimeOnly(rec.scheduledEndMs)}`
          : st === "RECORDING"
            ? `Recording since ${formatDvrTimeOnly(rec.actualStartMs || rec.scheduledStartMs)} · Ends ${formatDvrTimeOnly(rec.scheduledEndMs)}`
            : `Recorded ${formatDvrDateTime(rec.actualStartMs || rec.createdAt)}`;
        row.innerHTML = `
          <div class="dvr-ch-left">
            <div class="dvr-ch-meta">
              <div class="dvr-ch-title-row">
                <span class="dvr-status-pill ${escapeHtml(stCls)}">${st === "RECORDING" ? '<span class="sidebar-dvr-dot"></span>' : ""}${escapeHtml(st)}</span>
                <span class="dvr-ch-name">${escapeHtml(rec.title)}</span>
                <span class="badge-pill">${escapeHtml(rec.channelName || "Channel")}</span>
                ${rec.fileSizeBytes > 0 ? `<span class="badge-pill">${escapeHtml(formatBytesDetailed(rec.fileSizeBytes))}</span>` : ""}
              </div>
              <div class="dvr-ch-epg">
                ${escapeHtml(timeRange)}${rec.errorMessage ? ` · <span style="color:var(--gold)">${escapeHtml(rec.errorMessage)}</span>` : ""}
              </div>
              ${rec.filePath ? `<div style="font-size:11px;color:var(--text-muted);font-family:monospace">${escapeHtml(rec.filePath)}</div>` : ""}
            </div>
          </div>
          <div class="dvr-ch-actions">
            ${st === "RECORDING" ? `<button class="btn-danger btn-pill btn-sm rec-stop-btn">&#9632; Stop &amp; Save</button>` : ""}
            ${st === "SCHEDULED" ? `<button class="btn-ghost btn-pill btn-sm rec-cancel-btn">Cancel Timer</button>` : ""}
            ${(st === "COMPLETED" && rec.filePath) ? `<button class="btn-primary btn-pill btn-sm rec-play-btn">&#9654; Watch</button>` : ""}
            ${st !== "RECORDING" ? `<button class="btn-danger btn-pill btn-sm rec-del-btn">Delete</button>` : ""}
          </div>
        `;
        const stopBtn = row.querySelector(".rec-stop-btn");
        if (stopBtn) stopBtn.addEventListener("click", () => stopDvrById(rec.id));
        const cancelBtn = row.querySelector(".rec-cancel-btn");
        if (cancelBtn) {
          cancelBtn.addEventListener("click", async () => {
            await apiJson("/api/dvr/cancel", { method: "POST", body: JSON.stringify({ recordingId: rec.id }) });
            showToast("Cancelled scheduled DVR timer");
            await loadDvrState(true);
          });
        }
        const playBtn = row.querySelector(".rec-play-btn");
        if (playBtn) playBtn.addEventListener("click", () => playDvrRecording(rec));
        const delBtn = row.querySelector(".rec-del-btn");
        if (delBtn) {
          delBtn.addEventListener("click", async () => {
            const res = await apiJson("/api/dvr/delete", { method: "POST", body: JSON.stringify({ recordingId: rec.id }) });
            showToast(res.freedBytes > 0 ? `Deleted file (${formatBytesDetailed(res.freedBytes)} freed)` : "Removed DVR entry");
            await loadDvrState(true);
            refreshState();
          });
        }
        list.appendChild(row);
      });
      bodyEl.appendChild(list);
      return;
    }

    if (state.dvrTab === "storage") {
      const diskTotal = Number(storage.diskTotalBytes || 0);
      const dvrUsed = Number(storage.dvrUsedBytes || 0);
      const diskOtherUsed = Math.max(0, Number(storage.diskUsedBytes || 0) - dvrUsed);
      const maxCapBytes = Number(storage.maxStorageBytes || 0);
      const dvrPct = maxCapBytes > 0
        ? Math.min(100, (dvrUsed / maxCapBytes) * 100)
        : (diskTotal > 0 ? Math.min(100, (dvrUsed / diskTotal) * 100) : 0);
      const otherPct = maxCapBytes > 0 ? 0 : (diskTotal > 0 ? Math.min(100 - dvrPct, (diskOtherUsed / diskTotal) * 100) : 0);

      const panel = document.createElement("div");
      panel.className = "panel-grid";
      panel.innerHTML = `
        <div class="dvr-storage-bar-wrap" style="grid-column:1 / -1">
          <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px">
            <div>
              <h3 style="margin:0">Local Disk &amp; Quota Usage</h3>
              <div style="font-size:12px;color:var(--text-sec);margin-top:3px">
                DVR Recordings: <strong>${escapeHtml(formatBytesDetailed(dvrUsed))}</strong> (${storage.dvrFileCount || 0} files) ·
                Disk Free: <strong style="color:var(--accent-2)">${escapeHtml(formatBytesDetailed(storage.diskFreeBytes || 0))}</strong> of ${escapeHtml(formatBytesDetailed(diskTotal))}
                ${maxCapBytes > 0 ? ` · Quota: <strong>${escapeHtml(String(quotaGb))} GB (${storage.usagePctOfQuota || 0}%)</strong>` : " · Unlimited Quota"}
              </div>
            </div>
            <div style="display:flex;gap:8px;flex-wrap:wrap">
              <button class="btn-glass btn-pill btn-sm" id="dvr-prune-one-btn">Prune Oldest</button>
              <button class="btn-ghost btn-pill btn-sm" id="dvr-clean-orphans-btn">Clean Orphan Files (${storage.orphanFileCount || 0})</button>
            </div>
          </div>
          <div class="dvr-storage-track">
            <div class="dvr-storage-fill-dvr" style="width:${dvrPct.toFixed(2)}%"></div>
            ${otherPct > 0 ? `<div class="dvr-storage-fill-other" style="width:${otherPct.toFixed(2)}%"></div>` : ""}
          </div>
        </div>

        <div class="panel-card">
          <h3>DVR Folder &amp; Storage Policy</h3>
          <div class="field-group">
            <label>Local Recordings Directory</label>
            <div style="display:flex;gap:8px">
              <input type="text" id="dvr-cfg-dir" value="${escapeHtml(storage.dvrDir || "")}" style="flex:1" />
              <button class="btn-glass btn-pill btn-sm" id="dvr-browse-dir-btn" type="button">Browse</button>
            </div>
          </div>
          <div class="field-group">
            <label>Maximum Local DVR Storage Quota</label>
            <select id="dvr-cfg-cap">
              <option value="0" ${quotaGb === 0 ? "selected" : ""}>Unlimited</option>
              <option value="10" ${quotaGb === 10 ? "selected" : ""}>10 GB</option>
              <option value="25" ${quotaGb === 25 ? "selected" : ""}>25 GB</option>
              <option value="50" ${quotaGb === 50 ? "selected" : ""}>50 GB</option>
              <option value="100" ${quotaGb === 100 ? "selected" : ""}>100 GB</option>
              <option value="250" ${quotaGb === 250 ? "selected" : ""}>250 GB</option>
              <option value="500" ${quotaGb === 500 ? "selected" : ""}>500 GB</option>
            </select>
          </div>
          <div class="switch-row">
            <label for="dvr-cfg-autoprune">Auto-prune oldest completed recordings when cap or low disk (&lt;512 MB) reached</label>
            <input type="checkbox" id="dvr-cfg-autoprune" ${storage.autoPrune !== false ? "checked" : ""} />
          </div>
          <div class="switch-row">
            <label for="dvr-cfg-autoindex">Auto-index completed DVR recordings into host Media Library</label>
            <input type="checkbox" id="dvr-cfg-autoindex" ${storage.autoIndex !== false ? "checked" : ""} />
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:6px">
            <button class="btn-primary btn-pill btn-sm" id="dvr-save-storage-btn">Save Storage Settings</button>
            <button class="btn-ghost btn-pill btn-sm" id="dvr-add-folder-lib-btn">Add DVR Folder to Library</button>
          </div>
        </div>
      `;

      panel.querySelector("#dvr-browse-dir-btn").addEventListener("click", () => {
        state.folderPickerMode = "dvr";
        const modalTitle = document.getElementById("folder-modal-title");
        if (modalTitle) modalTitle.textContent = "Select Local DVR Storage Folder";
        state.browseCurrentPath = panel.querySelector("#dvr-cfg-dir").value.trim() || state.browseCurrentPath;
        openFolderModal();
      });
      panel.querySelector("#dvr-save-storage-btn").addEventListener("click", async () => {
        try {
          await apiJson("/api/dvr/storage", {
            method: "POST",
            body: JSON.stringify({
              action: "save",
              dvrDir: panel.querySelector("#dvr-cfg-dir").value.trim(),
              maxStorageGb: Number(panel.querySelector("#dvr-cfg-cap").value || 0),
              autoPrune: !!panel.querySelector("#dvr-cfg-autoprune").checked,
              autoIndex: !!panel.querySelector("#dvr-cfg-autoindex").checked,
            }),
          });
          showToast("Saved DVR local storage settings");
          await loadDvrState(true);
        } catch (err) {
          showToast(err.message || "Could not update DVR storage");
        }
      });
      panel.querySelector("#dvr-add-folder-lib-btn").addEventListener("click", async () => {
        try {
          const res = await apiJson("/api/dvr/storage", {
            method: "POST",
            body: JSON.stringify({ action: "addToLibrary" }),
          });
          showToast(res.message || "Added DVR directory to Media Library");
          refreshState();
        } catch (err) {
          showToast(err.message || "Could not add DVR folder");
        }
      });
      panel.querySelector("#dvr-prune-one-btn").addEventListener("click", async () => {
        const res = await apiJson("/api/dvr/storage", {
          method: "POST",
          body: JSON.stringify({ action: "prune", count: 1 }),
        });
        showToast(res.prunedCount > 0 ? `Pruned ${res.prunedCount} recording (${formatBytesDetailed(res.freedBytes)} freed)` : "No completed recordings to prune");
        await loadDvrState(true);
      });
      panel.querySelector("#dvr-clean-orphans-btn").addEventListener("click", async () => {
        const res = await apiJson("/api/dvr/storage", {
          method: "POST",
          body: JSON.stringify({ action: "cleanup" }),
        });
        showToast(`Cleaned ${res.removedCount || 0} orphan file(s) (${formatBytesDetailed(res.freedBytes || 0)} freed)`);
        await loadDvrState(true);
      });
      bodyEl.appendChild(panel);
      return;
    }

    // Sources & HDHomeRun Tab
    const srcGrid = document.createElement("div");
    srcGrid.className = "panel-grid";

    const sourcesCard = document.createElement("div");
    sourcesCard.className = "panel-card";
    sourcesCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>Configured IPTV / M3U8 / XML Sources</h3>
        <button class="btn-primary btn-pill btn-sm" id="src-add-btn">+ Add Playlist</button>
      </div>
      <div class="track-list" style="margin-top:8px">
        ${sources.length === 0 ? `<div class="empty-card">No IPTV playlists or tuners imported yet.</div>` : sources.map((s) => `
          <div class="folder-item" style="justify-content:space-between;gap:10px">
            <div style="min-width:0">
              <div style="font-weight:700;color:#fff">${escapeHtml(s.name)} <span class="badge-pill">${escapeHtml(s.kind)}</span></div>
              <div style="font-size:11.5px;color:var(--text-sec)">${s.channelCount || 0} channels${s.epgChannelsCount ? ` · ${s.epgChannelsCount} EPG guides` : ""}${s.url ? ` · ${escapeHtml(s.url)}` : ""}</div>
            </div>
            <div style="display:flex;gap:6px;flex-shrink:0">
              ${(s.url && s.kind !== "HDHOMERUN") ? `<button class="btn-ghost btn-pill btn-sm src-refresh-btn" data-src-id="${escapeHtml(s.id)}">Refresh</button>` : ""}
              <button class="btn-danger btn-pill btn-sm src-del-btn" data-src-id="${escapeHtml(s.id)}">Remove</button>
            </div>
          </div>
        `).join("")}
      </div>
    `;
    sourcesCard.querySelector("#src-add-btn").addEventListener("click", openIptvImportModal);
    sourcesCard.querySelectorAll(".src-refresh-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        const s = sources.find((x) => x.id === b.dataset.srcId);
        if (!s) return;
        try {
          await apiJson("/api/dvr/iptv/import", {
            method: "POST",
            body: JSON.stringify({ name: s.name, m3uUrl: s.url, xmltvUrl: s.xmltvUrl || "" }),
          });
          showToast(`Refreshed ${s.name}`);
          await loadDvrState(true);
        } catch (err) {
          showToast(err.message || "Refresh failed");
        }
      });
    });
    sourcesCard.querySelectorAll(".src-del-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        await apiJson("/api/dvr/iptv/source/delete", {
          method: "POST",
          body: JSON.stringify({ sourceId: b.dataset.srcId }),
        });
        showToast("Removed IPTV source");
        await loadDvrState(true);
      });
    });
    srcGrid.appendChild(sourcesCard);

    const hdhrCard = document.createElement("div");
    hdhrCard.className = "panel-card";
    hdhrCard.innerHTML = `
      <div class="section-header" style="margin-bottom:0">
        <h3>HDHomeRun Auto-Discovery</h3>
        <button class="btn-glass btn-pill btn-sm" id="hdhr-scan-btn">Scan LAN</button>
      </div>
      <div style="display:flex;gap:8px;margin-top:8px">
        <input type="text" id="hdhr-manual-ip" placeholder="Optional HDHomeRun IP (e.g. 192.168.1.50)" style="flex:1" />
        <button class="btn-ghost btn-pill btn-sm" id="hdhr-probe-btn">Probe IP</button>
      </div>
      <div class="track-list" style="margin-top:8px">
        ${(state.hdhrDevices || []).length === 0
          ? `<div class="empty-card">Click <strong>Scan LAN</strong> or enter an HDHomeRun IP to auto-discover network TV tuners.</div>`
          : state.hdhrDevices.map((dev, i) => `
            <div class="folder-item" style="justify-content:space-between;gap:10px">
              <div>
                <div style="font-weight:700;color:#fff">${escapeHtml(dev.friendlyName)} (${escapeHtml(dev.modelNumber)})</div>
                <div style="font-size:11.5px;color:var(--text-sec)">${dev.tunerCount} tuners · ${dev.channelCount} channels · ${escapeHtml(dev.baseUrl)}</div>
              </div>
              <button class="btn-primary btn-pill btn-sm hdhr-add-btn" data-dev-idx="${i}">Add Tuner</button>
            </div>
          `).join("")}
      </div>
    `;
    hdhrCard.querySelector("#hdhr-scan-btn").addEventListener("click", () => discoverHdHomeRunNow(""));
    hdhrCard.querySelector("#hdhr-probe-btn").addEventListener("click", () => {
      const ip = hdhrCard.querySelector("#hdhr-manual-ip").value.trim();
      discoverHdHomeRunNow(ip);
    });
    hdhrCard.querySelectorAll(".hdhr-add-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        const dev = state.hdhrDevices[Number(b.dataset.devIdx)];
        if (!dev) return;
        try {
          const res = await apiJson("/api/dvr/iptv/hdhr/add", {
            method: "POST",
            body: JSON.stringify({ device: dev }),
          });
          showToast(`Imported ${res.channelCount || 0} channels from ${dev.friendlyName}`);
          await loadDvrState(true);
        } catch (err) {
          showToast(err.message || "Failed to add HDHomeRun tuner");
        }
      });
    });
    srcGrid.appendChild(hdhrCard);

    // USB Coaxial Antenna -> .M3U Card (spans full width)
    const usbData = state.usbCoax || (dvr && dvr.usbTuner) || {};
    const usbDevices = usbData.tuners || usbData.devices || [];
    const usbPlaylists = usbData.playlists || [];
    const usbTools = usbData.tools || {};
    const uf = state.usbCoaxForm || {};
    const selectedUsbDev = usbDevices.find((d) => d.id === uf.deviceId) || usbDevices[0] || null;
    const isAnalogOrFm = uf.standard === "ANALOG_RF" || uf.standard === "FM_RADIO";

    const usbCard = document.createElement("div");
    usbCard.className = "panel-card usb-coax-card";
    usbCard.id = "usb-coax-card";
    usbCard.style.gridColumn = "1 / -1";
    usbCard.innerHTML = `
      <div class="section-header" style="margin-bottom:4px;flex-wrap:wrap;gap:10px">
        <div>
          <h3 style="margin:0;display:flex;align-items:center;gap:8px;flex-wrap:wrap">
            <span>USB Coaxial Antenna &rarr; .M3U Generator</span>
            <span class="badge-pill" style="background:rgba(16,245,158,0.14);color:var(--accent-2);border-color:rgba(16,245,158,0.4)">Linux &amp; Windows</span>
          </h3>
          <div style="font-size:12px;color:var(--text-sec);margin-top:3px">
            Turn antenna RF static, ATSC/DVB/ClearQAM USB tuners, or composite coax capture sticks into a portable <code>.m3u</code> playlist for both Linux and Windows hosts.
          </div>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">
          <button class="btn-glass btn-pill btn-sm" id="usb-coax-detect-btn">Detect USB Tuners</button>
          <button class="btn-ghost btn-pill btn-sm" id="usb-coax-toggle-convert-btn">${state.usbCoaxShowConvert ? "Hide File Converter" : "Convert channels.conf / Scan"}</button>
        </div>
      </div>

      <div class="usb-coax-tools-bar">
        <span class="badge-pill">Platform: ${escapeHtml(usbTools.platform || (state.host && state.host.platform) || "Host")}</span>
        <span class="badge-pill">${usbTools.ffmpeg ? "FFmpeg Ready" : "FFmpeg Missing"}</span>
        <span class="badge-pill">${usbTools.w_scan2 || usbTools.w_scan ? "w_scan RF Lock Ready" : (usbTools.dvbv5Scan || usbTools.dvbv5_scan) ? "dvbv5-scan Ready" : (usbTools.platform === "win32" || usbTools.platform === "Windows" ? "DirectShow / BDA" : "V4L2 / Static Capture")}</span>
        <span class="badge-pill">${usbDevices.length} tuner(s) detected</span>
      </div>

      ${usbDevices.length === 0 ? `
        <div class="empty-card" style="padding:18px;margin-top:10px">
          Plug in a USB TV tuner / coax capture stick and click <strong>Detect USB Tuners</strong>, or convert an existing <code>channels.conf</code> / scan file into a portable <code>.m3u</code> below.
        </div>
      ` : `
        <div class="usb-coax-device-grid" style="margin-top:10px">
          ${usbDevices.map((dev) => `
            <button type="button" class="usb-coax-dev-chip ${selectedUsbDev && selectedUsbDev.id === dev.id ? "active" : ""}" data-usb-dev-id="${escapeHtml(dev.id)}">
              <div style="font-weight:700;color:#fff">${escapeHtml(dev.name || dev.id)}</div>
              <div style="font-size:11px;color:var(--text-sec)">${escapeHtml(dev.kind || "USB")} · ${escapeHtml(dev.detail || dev.driver || dev.deviceNode || "")}</div>
            </button>
          `).join("")}
        </div>
      `}

      <div class="usb-coax-form-grid" style="margin-top:12px">
        <div class="field-group">
          <label>Signal / Tuner Standard</label>
          <select id="usb-coax-standard">
            <option value="ATSC" ${uf.standard === "ATSC" ? "selected" : ""}>ATSC (US/CA Over-the-Air Antenna)</option>
            <option value="QAM" ${uf.standard === "QAM" ? "selected" : ""}>ClearQAM (Coaxial Cable)</option>
            <option value="DVBT" ${uf.standard === "DVBT" ? "selected" : ""}>DVB-T / T2 (Antenna)</option>
            <option value="DVBC" ${uf.standard === "DVBC" ? "selected" : ""}>DVB-C (Cable)</option>
            <option value="ISDBT" ${uf.standard === "ISDBT" ? "selected" : ""}>ISDB-T</option>
            <option value="ANALOG_RF" ${uf.standard === "ANALOG_RF" ? "selected" : ""}>Analog RF / Composite Static Feed</option>
            <option value="FM_RADIO" ${uf.standard === "FM_RADIO" ? "selected" : ""}>RTL-SDR / FM Coax Radio</option>
          </select>
        </div>
        <div class="field-group">
          <label>Country / Region</label>
          <input type="text" id="usb-coax-country" value="${escapeHtml(uf.country || "US")}" placeholder="US" maxlength="6" />
        </div>
        <div class="field-group">
          <label>Output .M3U Filename</label>
          <input type="text" id="usb-coax-filename" value="${escapeHtml(uf.fileName || "usb_coax_antenna.m3u")}" placeholder="usb_coax_antenna.m3u" />
        </div>
        ${isAnalogOrFm ? `
          <div class="field-group">
            <label>${uf.standard === "FM_RADIO" ? "Frequency (MHz)" : "RF Channel / Freq (optional)"}</label>
            <input type="text" id="usb-coax-freq" value="${escapeHtml(uf.freqMhz || "")}" placeholder="${uf.standard === "FM_RADIO" ? "101.1M" : "CH 3 / 61.25"}" />
          </div>
          <div class="field-group">
            <label>Channel Display Name</label>
            <input type="text" id="usb-coax-chname" value="${escapeHtml(uf.channelName || "")}" placeholder="USB Coax Channel 1" />
          </div>
        ` : ""}
      </div>

      <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:10px;margin-top:10px">
        <label class="switch-row" style="margin:0;gap:8px;cursor:pointer">
          <input type="checkbox" id="usb-coax-autoimport" ${uf.autoImport !== false ? "checked" : ""} />
          <span>Auto-import generated .m3u into Host Live TV &amp; DVR</span>
        </label>
        <button class="btn-primary btn-pill" id="usb-coax-scan-btn" ${state.usbCoaxScanning ? "disabled" : ""}>
          ${state.usbCoaxScanning ? "Scanning Static..." : "Scan Antenna Static &rarr; Create .M3U"}
        </button>
      </div>

      ${(usbData.lastError || usbData.lastMessage) ? `<div class="meta-status-text" style="margin-top:8px">${escapeHtml(usbData.lastError || usbData.lastMessage)}</div>` : ""}

      ${state.usbCoaxShowConvert ? `
        <div class="usb-coax-convert-box" style="margin-top:14px">
          <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px;margin-bottom:8px">
            <strong>Convert Existing Scan Output (<code>channels.conf</code> / <code>dvbv5</code> / <code>.xspf</code>) &rarr; .M3U</strong>
            <label class="btn-glass btn-pill btn-sm" style="cursor:pointer">
              Upload Scan File
              <input type="file" id="usb-coax-scanfile-input" accept=".conf,.ini,.xspf,.txt,.tsv" class="hidden" />
            </label>
          </div>
          <textarea id="usb-coax-scan-textarea" rows="4" placeholder="Paste channels.conf lines (e.g. PBS HD:503028615:8VSB:49:52:3) or dvbv5 INI blocks...">${escapeHtml(state.usbCoaxScanFileText || "")}</textarea>
          <div style="display:flex;justify-content:flex-end;margin-top:8px">
            <button class="btn-primary btn-pill btn-sm" id="usb-coax-convert-submit" ${state.usbCoaxScanning ? "disabled" : ""}>Convert Scan Text &rarr; .M3U</button>
          </div>
        </div>
      ` : ""}

      ${usbPlaylists.length ? `
        <div style="margin-top:16px">
          <h4 style="margin:0 0 8px 0;font-size:12.5px;text-transform:uppercase;letter-spacing:0.6px;color:var(--text-sec)">Generated Portable .M3U Playlists</h4>
          <div class="track-list">
            ${usbPlaylists.map((pl) => `
              <div class="folder-item" style="justify-content:space-between;gap:10px;flex-wrap:wrap">
                <div style="min-width:0">
                  <div style="font-weight:700;color:#fff">${escapeHtml(pl.fileName)} <span class="badge-pill">${pl.channelCount || 0} ch · ${escapeHtml(pl.standard || "COAX")}</span></div>
                  <div style="font-size:11px;color:var(--text-sec);font-family:monospace;word-break:break-all">${escapeHtml(pl.m3uPath || pl.filePath || "")}</div>
                </div>
                <div style="display:flex;gap:6px;flex-wrap:wrap">
                  <a class="btn-primary btn-pill btn-sm" href="${escapeHtml(pl.downloadUrl || `/api/dvr/usb-tuner/playlist.m3u?id=${encodeURIComponent(pl.id)}`)}" download="${escapeHtml(pl.fileName)}">Download .m3u</a>
                  <button class="btn-glass btn-pill btn-sm usb-pl-preview-btn" data-pl-id="${escapeHtml(pl.id)}">Preview .m3u</button>
                  <button class="btn-ghost btn-pill btn-sm usb-pl-import-btn" data-pl-id="${escapeHtml(pl.id)}">Import to Live TV</button>
                </div>
              </div>
            `).join("")}
          </div>
        </div>
      ` : ""}

      ${state.usbCoaxPreviewText ? `
        <div class="usb-coax-preview-box" style="margin-top:12px">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:6px">
            <span style="font-size:12px;font-weight:700;color:var(--accent-2)">Generated .M3U Content (ready for Windows &amp; Linux host import)</span>
            <button class="btn-ghost btn-pill btn-sm" id="usb-coax-copy-m3u-btn">Copy .M3U</button>
          </div>
          <pre class="usb-coax-m3u-pre">${escapeHtml(state.usbCoaxPreviewText)}</pre>
        </div>
      ` : ""}
    `;

    usbCard.querySelector("#usb-coax-detect-btn").addEventListener("click", () => detectUsbCoaxTunersNow(false));
    usbCard.querySelector("#usb-coax-toggle-convert-btn").addEventListener("click", () => {
      state.usbCoaxShowConvert = !state.usbCoaxShowConvert;
      renderDvrView();
    });
    usbCard.querySelectorAll("[data-usb-dev-id]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const id = btn.dataset.usbDevId;
        state.usbCoaxForm.deviceId = id;
        const dev = usbDevices.find((d) => d.id === id);
        const defStd = dev && (dev.defaultStandard || (Array.isArray(dev.supportedStandards) && dev.supportedStandards[0]));
        if (defStd) state.usbCoaxForm.standard = defStd;
        renderDvrView();
      });
    });
    const stdSel = usbCard.querySelector("#usb-coax-standard");
    if (stdSel) {
      stdSel.addEventListener("change", () => {
        state.usbCoaxForm.standard = stdSel.value;
        renderDvrView();
      });
    }
    const ctryInp = usbCard.querySelector("#usb-coax-country");
    if (ctryInp) ctryInp.addEventListener("input", () => { state.usbCoaxForm.country = ctryInp.value; });
    const fnInp = usbCard.querySelector("#usb-coax-filename");
    if (fnInp) fnInp.addEventListener("input", () => { state.usbCoaxForm.fileName = fnInp.value; });
    const freqInp = usbCard.querySelector("#usb-coax-freq");
    if (freqInp) freqInp.addEventListener("input", () => { state.usbCoaxForm.freqMhz = freqInp.value; });
    const chNameInp = usbCard.querySelector("#usb-coax-chname");
    if (chNameInp) chNameInp.addEventListener("input", () => { state.usbCoaxForm.channelName = chNameInp.value; });
    const autoImpCb = usbCard.querySelector("#usb-coax-autoimport");
    if (autoImpCb) autoImpCb.addEventListener("change", () => { state.usbCoaxForm.autoImport = !!autoImpCb.checked; });
    usbCard.querySelector("#usb-coax-scan-btn").addEventListener("click", scanUsbCoaxToM3uNow);

    const scanFileInp = usbCard.querySelector("#usb-coax-scanfile-input");
    if (scanFileInp) {
      scanFileInp.addEventListener("change", async () => {
        const f = scanFileInp.files && scanFileInp.files[0];
        if (!f) return;
        state.usbCoaxScanFileText = await f.text();
        showToast(`Loaded ${f.name}`);
        renderDvrView();
      });
    }
    const scanTextEl = usbCard.querySelector("#usb-coax-scan-textarea");
    if (scanTextEl) scanTextEl.addEventListener("input", () => { state.usbCoaxScanFileText = scanTextEl.value; });
    const convBtn = usbCard.querySelector("#usb-coax-convert-submit");
    if (convBtn) convBtn.addEventListener("click", convertScanFileToM3uNow);

    usbCard.querySelectorAll(".usb-pl-preview-btn").forEach((b) => {
      b.addEventListener("click", () => previewUsbCoaxM3u(b.dataset.plId));
    });
    usbCard.querySelectorAll(".usb-pl-import-btn").forEach((b) => {
      b.addEventListener("click", async () => {
        const pl = usbPlaylists.find((p) => p.id === b.dataset.plId);
        if (!pl) return;
        try {
          const res = await fetch(`/api/dvr/usb-tuner/playlist.m3u?id=${encodeURIComponent(pl.id)}`);
          const m3uText = await res.text();
          await apiJson("/api/dvr/iptv/import", {
            method: "POST",
            body: JSON.stringify({
              name: pl.fileName.replace(/\.m3u8?$/i, "") || "USB Coax Antenna",
              rawContent: m3uText,
              kindOverride: "USB_COAX",
            }),
          });
          showToast(`Imported ${pl.fileName} into Live TV`);
          await loadDvrState(true);
        } catch (err) {
          showToast(err.message || "Could not import .m3u");
        }
      });
    });
    const copyBtn = usbCard.querySelector("#usb-coax-copy-m3u-btn");
    if (copyBtn) {
      copyBtn.addEventListener("click", async () => {
        try {
          await navigator.clipboard.writeText(state.usbCoaxPreviewText || "");
          showToast("Copied .m3u playlist to clipboard");
        } catch (_) {
          showToast("Select and copy the .m3u text below");
        }
      });
    }

    srcGrid.appendChild(usbCard);
    bodyEl.appendChild(srcGrid);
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
    if (view === "dvr" && !state.dvr) {
      loadDvrState(true);
    }
    renderCurrentView();
  }

  function buildWebVideoStreamUrl(item, preset, startSec) {
    if (!item || !item.streamUrl) return "";
    if (!preset || preset === "direct") return item.streamUrl;
    const parts = String(preset).split(":");
    const mode = parts[0] || "auto";
    const maxHeight = parts[1] || "1080";
    const bitrate = parts[2] || "8M";
    const codec = (state.host && state.host.transcode && state.host.transcode.preferredCodec) || "h264";
    const params = new URLSearchParams({
      transcode: "1",
      mode,
      codec,
      maxHeight,
      bitrate,
      fmt: "mp4",
    });
    if (startSec && startSec > 0.5) {
      params.set("start", Number(startSec).toFixed(2));
    }
    const sep = item.streamUrl.includes("?") ? "&" : "?";
    return `${item.streamUrl}${sep}${params.toString()}`;
  }

  function startTheaterStream(item, preset, resumeSec) {
    state.webTranscodePreset = preset || "direct";
    const isTranscoded = state.webTranscodePreset !== "direct";
    state.webTranscodeOffsetSec = isTranscoded ? Math.max(0, Number(resumeSec) || 0) : 0;
    if (theaterQuality) theaterQuality.value = state.webTranscodePreset;

    const url = buildWebVideoStreamUrl(item, state.webTranscodePreset, state.webTranscodeOffsetSec);
    theaterSubtitle.textContent = [
      item.releaseYear,
      item.subtitle,
      isTranscoded ? `HW Transcode (${state.webTranscodePreset.split(":")[0].toUpperCase()} ${state.webTranscodePreset.split(":")[1]}p)` : item.codecBadge,
      formatSize(item.fileSizeBytes),
    ].filter(Boolean).join(" • ");

    videoEl.src = url;
    attachVideoSubtitles(item, state.ccEnabled);
    videoEl.playbackRate = Number(theaterSpeed.value) || 1;
    applyWebDrcToElement(videoEl, state.drcMode);
    videoEl.onloadedmetadata = () => {
      if (!isTranscoded && resumeSec > 5 && item.watchStatus !== "WATCHED") {
        if (!videoEl.duration || resumeSec < videoEl.duration - 5) {
          videoEl.currentTime = resumeSec;
        }
      }
      videoEl.play().catch(() => {});
    };
  }

  function updateTheaterRecButtonState() {
    if (!theaterRecBtn) return;
    const ch = state.activeLiveChannel;
    if (!ch) {
      theaterRecBtn.classList.add("hidden");
      if (theaterStageRecPill) theaterStageRecPill.classList.add("hidden");
      return;
    }
    theaterRecBtn.classList.remove("hidden");
    const liveList = (state.dvr && state.dvr.channels) || [];
    const refreshed = liveList.find((x) => x.id === ch.id) || ch;
    state.activeLiveChannel = refreshed;
    const isRec = !!refreshed.isRecording;
    theaterRecBtn.innerHTML = isRec
      ? `<span class="sidebar-dvr-dot" style="margin-right:6px;vertical-align:middle"></span>Stop DVR`
      : "&#9679; Record DVR";
    theaterRecBtn.classList.toggle("toggle-active", isRec);
    if (theaterStageRecPill && theaterStageRecText) {
      theaterStageRecPill.classList.toggle("hidden", !isRec);
      if (isRec) {
        theaterStageRecText.textContent = refreshed.name
          ? `REC • ${refreshed.name}`
          : "REC • DVR ACTIVE";
      }
    }
  }

  function playLiveChannel(ch) {
    if (!ch || !ch.id) return;
    state.activeVideo = null;
    state.activeLiveChannel = ch;
    state.videoQueue = [];
    clearInterval(state.progressTimer);

    theaterTitle.textContent = ch.number ? `${ch.number} · ${ch.name}` : ch.name;
    theaterSubtitle.textContent = [
      ch.groupTitle || "Live TV",
      ch.nowPlaying ? `Now: ${ch.nowPlaying.title}` : ch.sourceName,
      "Live Host Stream",
    ].filter(Boolean).join(" • ");
    if (theaterFavBtn) theaterFavBtn.classList.add("hidden");
    if (theaterWatchedBtn) theaterWatchedBtn.classList.add("hidden");
    if (theaterQuality) theaterQuality.classList.add("hidden");
    if (theaterNextBtn) theaterNextBtn.classList.add("hidden");
    if (theaterCcBtn) theaterCcBtn.classList.add("hidden");
    if (theaterEditSubsBtn) theaterEditSubsBtn.classList.add("hidden");
    updateTheaterRecButtonState();

    theaterSyncStatus.textContent = "Live IPTV / M3U8 stream via host proxy";
    theaterModal.classList.remove("hidden");
    videoEl.onloadedmetadata = () => videoEl.play().catch(() => {});
    videoEl.onerror = () => {
      theaterSyncStatus.textContent = "Stream paused or unsupported in browser — DVR recording still captures directly from host.";
    };
    videoEl.src = `/api/iptv/stream/${encodeURIComponent(ch.id)}?t=${Date.now()}`;
    applyWebDrcToElement(videoEl, state.drcMode);
  }

  function playDvrRecording(rec) {
    if (!rec || !rec.id) return;
    const syntheticItem = {
      id: rec.id,
      title: rec.title || "DVR Recording",
      subtitle: rec.channelName || "Recorded TV",
      mediaType: "VIDEO",
      codecBadge: (rec.format || "TS").toUpperCase(),
      fileSizeBytes: rec.fileSizeBytes || 0,
      streamUrl: `/api/dvr/recordings/${encodeURIComponent(rec.id)}/stream`,
      playbackPositionMs: 0,
      durationMs: 0,
      watchStatus: "UNWATCHED",
      isFavorite: false,
      hasSubtitles: false,
    };
    playMedia(syntheticItem, [syntheticItem]);
  }

  // Playback: Video vs Music vs NES/SNES Arcade
  function playMedia(item, queueList) {
    if (isAudio(item)) {
      playAudioTrack(item, (queueList || state.items).filter(isAudio));
      return;
    }
    const romSys = detectRomSystem(item);
    if (romSys) {
      openArcadeEmulator(item, romSys);
      return;
    }
    state.activeLiveChannel = null;
    state.activeVideo = item;
    if (theaterFavBtn) theaterFavBtn.classList.remove("hidden");
    if (theaterWatchedBtn) theaterWatchedBtn.classList.remove("hidden");
    if (theaterQuality) theaterQuality.classList.remove("hidden");
    if (theaterNextBtn) theaterNextBtn.classList.remove("hidden");
    updateTheaterRecButtonState();

    state.webVideoSessionId = `web_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`;
    state.lastVideoSampleMs = Date.now();
    state.webTranscodeAutoRetried = false;
    state.videoQueue = (queueList || state.items).filter((i) => !isAudio(i) && !detectRomSystem(i));
    theaterTitle.textContent = item.title;
    theaterFavBtn.innerHTML = item.isFavorite ? "&#9829; Favorited" : "&#9734; Favorite";
    theaterSyncStatus.textContent = "Watch progress auto-syncs with host & Android";
    theaterModal.classList.remove("hidden");

    const initialResume = (item.playbackPositionMs > 5000 && item.watchStatus !== "WATCHED")
      ? (item.playbackPositionMs / 1000)
      : 0;
    const extLower = String(item.codecBadge || "").toLowerCase();
    const shouldAutoTranscode = (extLower === "mkv" || extLower === "avi" || extLower === "ts")
      && state.host && state.host.transcode && state.host.transcode.ffmpegAvailable;
    const initialPreset = shouldAutoTranscode ? "auto:1080:8M" : "direct";

    startTheaterStream(item, initialPreset, initialResume);
    videoEl.onerror = () => {
      if (!state.webTranscodeAutoRetried && state.activeVideo && state.activeVideo.id === item.id) {
        const hasFfmpeg = state.host && state.host.transcode && state.host.transcode.ffmpegAvailable;
        if (hasFfmpeg && state.webTranscodePreset === "direct") {
          state.webTranscodeAutoRetried = true;
          theaterSyncStatus.textContent = "Native browser decode unsupported — switching to Intel/AMD GPU transcode...";
          startTheaterStream(item, "auto:1080:8M", initialResume);
          return;
        }
      }
      theaterSyncStatus.textContent = "Browser cannot natively decode this container/codec — try Hardware Transcode 720p or VLC.";
    };

    clearInterval(state.progressTimer);
    state.progressTimer = setInterval(() => saveVideoProgress(false), 4000);
  }

  function formatVttTimestamp(secVal) {
    const totMs = Math.max(0, Math.round((Number(secVal) || 0) * 1000));
    const hh = Math.floor(totMs / 3600000);
    const mm = Math.floor((totMs % 3600000) / 60000);
    const ss = Math.floor((totMs % 60000) / 1000);
    const ms = totMs % 1000;
    return `${String(hh).padStart(2, "0")}:${String(mm).padStart(2, "0")}:${String(ss).padStart(2, "0")}.${String(ms).padStart(3, "0")}`;
  }

  function attachVideoSubtitles(item, enabled = true) {
    Array.from(videoEl.querySelectorAll("track")).forEach((t) => t.remove());
    if (!item || !isSubtitlable(item)) {
      if (theaterCcBtn) theaterCcBtn.classList.add("hidden");
      if (theaterEditSubsBtn) theaterEditSubsBtn.classList.add("hidden");
      return;
    }
    if (theaterCcBtn) theaterCcBtn.classList.remove("hidden");
    if (item.hasSubtitles && item.subtitleUrl) {
      const tr = document.createElement("track");
      tr.kind = "subtitles";
      tr.srclang = "en";
      tr.label = item.subtitleLabel || "Subtitles";
      const sep = item.subtitleUrl.includes("?") ? "&" : "?";
      tr.src = `${item.subtitleUrl}${sep}v=${Date.now()}`;
      tr.default = true;
      videoEl.appendChild(tr);
      const applyMode = () => {
        for (let i = 0; i < videoEl.textTracks.length; i++) {
          videoEl.textTracks[i].mode = state.ccEnabled ? "showing" : "hidden";
        }
      };
      setTimeout(applyMode, 80);
      tr.addEventListener("load", applyMode);
      if (theaterCcBtn) {
        theaterCcBtn.textContent = state.ccEnabled ? "CC: ON" : "CC: OFF";
        theaterCcBtn.classList.toggle("toggle-active", !!state.ccEnabled);
      }
      if (theaterEditSubsBtn) theaterEditSubsBtn.classList.remove("hidden");
    } else {
      if (theaterCcBtn) {
        theaterCcBtn.textContent = "+ Create Subtitles";
        theaterCcBtn.classList.remove("toggle-active");
      }
      if (theaterEditSubsBtn) theaterEditSubsBtn.classList.add("hidden");
    }
  }

  async function openSubtitleModal(item, videoTimeSec = null) {
    if (!item || !subtitleModal) return;
    state.activeSubItem = item;
    if (videoTimeSec == null && state.activeVideo && state.activeVideo.id === item.id && !videoEl.paused) {
      videoEl.pause();
    }
    const baseSec = videoTimeSec != null
      ? Number(videoTimeSec) || 0
      : (state.activeVideo && state.activeVideo.id === item.id ? Number(videoEl.currentTime || 0) : 0);
    subCueStart.value = formatVttTimestamp(baseSec);
    subCueEnd.value = formatVttTimestamp(baseSec + 4);
    subCueText.value = "";
    subModalTitle.textContent = item.hasSubtitles ? `Manage Subtitles — ${item.title}` : `Create Subtitles — ${item.title}`;
    subModalSubtitle.textContent = item.hasSubtitles
      ? `Active: ${item.subtitleLabel || "Subtitles"}`
      : "No subtitles found yet — Auto-Generate, Dictate by Voice, Build Cues, or Import .SRT / .VTT";
    subStatusText.textContent = "Loading subtitle script...";
    subEditorTextarea.value = "WEBVTT\n\n";
    if (subDeleteBtn) subDeleteBtn.classList.toggle("hidden", !item.hasSubtitles);
    subtitleModal.classList.remove("hidden");

    if (item.hasSubtitles) {
      try {
        const res = await apiJson(`/api/items/${encodeURIComponent(item.id)}/subtitles?json=1`);
        if (res && res.exists && res.content) {
          subEditorTextarea.value = res.content;
          subStatusText.textContent = `Loaded existing subtitles (${res.label || "VTT"}).`;
          return;
        }
      } catch (_) {}
    }
    subStatusText.textContent = "Add timestamped cues, Auto-Generate from video audio, or Import an .SRT / .VTT file.";
  }

  function closeSubtitleModal() {
    if (state.subRecognition) {
      try { state.subRecognition.stop(); } catch (_) {}
      state.subRecognition = null;
      if (subDictateBtn) subDictateBtn.textContent = "Voice Dictate Cue";
    }
    if (subtitleModal) subtitleModal.classList.add("hidden");
    state.activeSubItem = null;
  }

  async function saveVideoProgress(isEnded) {
    const item = state.activeVideo;
    if (!item) return;
    const isTranscoded = state.webTranscodePreset && state.webTranscodePreset !== "direct";
    const totalDurMs = Number(item.durationMs || 0) > 0
      ? Number(item.durationMs)
      : (videoEl.duration && isFinite(videoEl.duration) ? Math.round(videoEl.duration * 1000) : 0);
    if (!isTranscoded && (!videoEl.duration || !isFinite(videoEl.duration))) return;
    if (isTranscoded && !videoEl.currentTime && !isEnded) return;
    const nowMs = Date.now();
    let watchedDeltaMs = 0;
    if (state.lastVideoSampleMs > 0 && (!videoEl.paused || isEnded)) {
      const rawDelta = nowMs - state.lastVideoSampleMs;
      if (rawDelta > 0 && rawDelta <= 30000) watchedDeltaMs = rawDelta;
    }
    state.lastVideoSampleMs = (!videoEl.paused && !isEnded) ? nowMs : 0;

    const absSec = state.webTranscodeOffsetSec + (Number(videoEl.currentTime) || 0);
    const posMs = isEnded && totalDurMs > 0 ? totalDurMs : Math.round(absSec * 1000);
    const durMs = totalDurMs > 0 ? totalDurMs : posMs;
    const status = isEnded || (durMs > 0 && posMs / durMs > 0.94) ? "WATCHED" : posMs > 4000 ? "IN_PROGRESS" : "UNWATCHED";
    item.playbackPositionMs = posMs;
    item.durationMs = durMs;
    item.watchStatus = status;

    const activeProf = getActiveProfile();
    const nowDt = new Date();
    const clientEventId = state.webVideoSessionId
      ? `${state.webVideoSessionId}_${activeProf.id}_${nowDt.getDay()}_${nowDt.getHours()}`
      : "";
    try {
      await apiJson(`${itemApiActionBase(item)}/progress`, {
        method: "POST",
        body: JSON.stringify({
          positionMs: posMs,
          durationMs: durMs,
          watchStatus: status,
          watchedDeltaMs,
          profileId: activeProf.id,
          profileName: activeProf.name,
          hourOfDay: nowDt.getHours(),
          dayOfWeek: nowDt.getDay(),
          clientEventId,
          genres: Array.isArray(item.genres) ? item.genres : [],
          title: item.title || "",
          mediaType: item.mediaType || "VIDEO",
        }),
      });
      theaterSyncStatus.textContent = `Synced ${formatClock(posMs / 1000)} with host & Android`;
    } catch (_) {}
  }

  function closeTheater() {
    saveVideoProgress(false);
    clearInterval(state.progressTimer);
    state.webVideoSessionId = "";
    state.lastVideoSampleMs = 0;
    videoEl.pause();
    videoEl.removeAttribute("src");
    videoEl.load();
    theaterModal.classList.add("hidden");
    state.activeVideo = null;
    state.activeLiveChannel = null;
    updateTheaterRecButtonState();
    refreshState();
  }

  function playAudioTrack(track, queue) {
    state.activeTrack = track;
    state.audioQueue = queue && queue.length ? queue : [track];
    musicDock.classList.remove("hidden");
    musicDockTitle.textContent = track.title;
    musicDockSub.textContent = [track.subtitle, track.codecBadge].filter(Boolean).join(" · ") || "LootStream Audio";
    if (musicDockArt) {
      musicDockArt.innerHTML = track.posterUrl
        ? `<img src="${escapeHtml(track.posterUrl)}" alt="" style="width:100%;height:100%;object-fit:cover" />`
        : svgIcon("music", 20);
    }
    audioEl.src = track.streamUrl;
    audioEl.volume = Number(musicVolume.value);
    applyWebDrcToElement(audioEl, state.drcMode);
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
    await apiJson(`${itemApiActionBase(item)}/favorite`, {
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
    await apiJson(`${itemApiActionBase(item)}/watched`, {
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

  function openQrModal() {
    if (!qrModal || !qrModalBody) return;
    const host = state.host || {};
    const lanUrl = (host.lanUrls && host.lanUrls[0]) || "http://127.0.0.1:8765";
    const quickCode = host.quickCode || "000000";
    const pairUri = host.quickPairUri || `lootstream://pair?url=${encodeURIComponent(lanUrl)}&code=${quickCode}`;
    const tsEnabledModal = !!host.remoteAccessTailscaleEnabled;
    const tsIpModal = host.tailscaleIp || "";
    const tsUrlModal = host.tailscaleUrl || "";
    qrModalBody.innerHTML = `
      <div class="qr-frame">${renderQrSvg(pairUri, 210)}</div>
      <div class="easy-pair-label">6-DIGIT WI-FI QUICK CODE</div>
      <div class="quick-code-display">${escapeHtml(formatSixDigit(quickCode))}</div>
      <div class="folder-item" style="width:100%;justify-content:space-between">
        <code>${escapeHtml(lanUrl)}</code>
        <button class="btn-ghost btn-pill btn-sm" id="qr-modal-copy-btn">Copy URL</button>
      </div>
      ${tsEnabledModal ? (tsIpModal ? `
      <div class="folder-item" style="width:100%;justify-content:space-between">
        <code style="color:var(--accent-2)">Tailscale: ${escapeHtml(tsUrlModal || tsIpModal)}</code>
        <button class="btn-ghost btn-pill btn-sm" id="qr-modal-copy-ts-btn">Copy Tailscale</button>
      </div>` : `
      <div style="font-size:12px;color:var(--gold);text-align:center">${escapeHtml(host.tailscaleStatus || "Tailscale login required")}</div>
      `) : ""}
      <div style="display:flex;gap:8px;justify-content:center;width:100%">
        <button class="btn-glass btn-pill btn-sm" id="qr-modal-refresh-btn">Generate New Code</button>
      </div>
    `;
    qrModalBody.querySelector("#qr-modal-copy-btn").addEventListener("click", () => copyText(lanUrl));
    const tsCopyBtn = qrModalBody.querySelector("#qr-modal-copy-ts-btn");
    if (tsCopyBtn) {
      tsCopyBtn.addEventListener("click", () => copyText(tsIpModal));
    }
    qrModalBody.querySelector("#qr-modal-refresh-btn").addEventListener("click", async () => {
      await refreshQuickCode();
      openQrModal();
    });
    qrModal.classList.remove("hidden");
  }

  function closeQrModal() {
    if (qrModal) qrModal.classList.add("hidden");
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
      row.innerHTML = `<span style="display:inline-flex;color:var(--accent)">${svgIcon("folder", 15)}</span><span>${escapeHtml(d.name)}</span>`;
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

  document.addEventListener("keydown", (e) => {
    if (state.arcadeListeningBtn !== null) {
      return;
    }
    const arcadeOpen = arcadeModal && !arcadeModal.classList.contains("hidden");
    const kbOpen = keybindsModal && !keybindsModal.classList.contains("hidden");
    const tag = (e.target && e.target.tagName) || "";
    const editing = tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT";
    if (e.key === "/" && !editing && !arcadeOpen && !kbOpen) {
      e.preventDefault();
      searchInput.focus();
      searchInput.select();
    } else if (e.key === "Escape") {
      if (kbOpen) closeKeybindsModal();
      else if (profileModal && !profileModal.classList.contains("hidden")) closeProfileModal();
      else if (subtitleModal && !subtitleModal.classList.contains("hidden")) closeSubtitleModal();
      else if (arcadeOpen) closeArcadeEmulator();
      else if (qrModal && !qrModal.classList.contains("hidden")) closeQrModal();
      else if (metadataModal && !metadataModal.classList.contains("hidden")) closeMetadataModal();
      else if (detailModal && !detailModal.classList.contains("hidden")) closeDetailModal();
      else if (iptvImportModal && !iptvImportModal.classList.contains("hidden")) closeIptvImportModal();
      else if (dvrScheduleModal && !dvrScheduleModal.classList.contains("hidden")) closeDvrScheduleModal();
      else if (folderModal && !folderModal.classList.contains("hidden")) {
        folderModal.classList.add("hidden");
        state.folderPickerMode = "media";
      }
      else if (theaterModal && !theaterModal.classList.contains("hidden")) closeTheater();
    }
  });

  document.getElementById("btn-copy-lan").addEventListener("click", () => {
    const lan = document.getElementById("sidebar-lan-url").textContent;
    copyText(lan);
  });

  const btnShowQrSidebar = document.getElementById("btn-show-qr-sidebar");
  if (btnShowQrSidebar) btnShowQrSidebar.addEventListener("click", openQrModal);

  const btnPairTop = document.getElementById("btn-pair-top");
  if (btnPairTop) btnPairTop.addEventListener("click", openQrModal);

  const qrCloseBtn = document.getElementById("qr-modal-close");
  if (qrCloseBtn) qrCloseBtn.addEventListener("click", closeQrModal);
  if (qrModal) {
    qrModal.addEventListener("click", (e) => {
      if (e.target === qrModal) closeQrModal();
    });
  }

  const refreshCodeBtn = document.getElementById("btn-refresh-code");
  if (refreshCodeBtn) refreshCodeBtn.addEventListener("click", refreshQuickCode);

  document.getElementById("btn-enrich-top").addEventListener("click", triggerEnrichAll);

  document.getElementById("btn-rescan").addEventListener("click", async () => {
    const res = await apiJson("/api/host/rescan", { method: "POST", body: "{}" });
    showToast(`Rescanned library (${res.itemCount} items)`);
    refreshState();
  });

  document.getElementById("btn-quick-add-folder").addEventListener("click", () => {
    state.folderPickerMode = "media";
    const modalTitle = document.getElementById("folder-modal-title");
    if (modalTitle) modalTitle.textContent = "Add Media Folder";
    openFolderModal();
  });
  document.getElementById("folder-modal-close").addEventListener("click", () => {
    folderModal.classList.add("hidden");
    state.folderPickerMode = "media";
  });
  document.getElementById("btn-dir-up").addEventListener("click", () => {
    if (state.browseParentPath) loadBrowseDirs(state.browseParentPath);
  });
  document.getElementById("btn-add-current-dir").addEventListener("click", async () => {
    const target = folderManualInput.value.trim();
    if (!target) return;
    if (state.folderPickerMode === "dvr") {
      state.folderPickerMode = "media";
      try {
        await apiJson("/api/dvr/storage", {
          method: "POST",
          body: JSON.stringify({ action: "save", dvrDir: target }),
        });
        folderModal.classList.add("hidden");
        showToast(`DVR folder set to ${target}`);
        await loadDvrState(state.view === "dvr");
      } catch (err) {
        showToast(err.message || "Invalid DVR directory");
      }
      return;
    }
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
  if (detailCreateSubsBtn) {
    detailCreateSubsBtn.addEventListener("click", () => {
      const it = state.activeDetailItem;
      if (!it) return;
      closeDetailModal();
      openSubtitleModal(it);
    });
  }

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
    const enteredImg = metaEditPoster.value.trim();
    const isEpEdit = (metaEditType.value || it.mediaType) === "EPISODE";
    const payload = {
      manual: true,
      providerName: "Manual Edit",
      title: metaEditTitle.value.trim(),
      releaseYear: metaEditYear.value.trim() || null,
      mediaType: metaEditType.value,
      posterUrl: isEpEdit ? (it.posterUrl || "") : enteredImg,
      backdropUrl: isEpEdit ? enteredImg : (it.backdropUrl || ""),
      director: metaEditDirector.value.trim(),
      communityRating: metaEditRating.value.trim() || null,
      contentRating: metaEditContentRating ? metaEditContentRating.value : (it.contentRating || ""),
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

  // Host Profile management functions and bindings
  function renderProfileModalList() {
    if (!profileModalList) return;
    const profiles = getHostProfiles();
    const active = getActiveProfile();
    profileModalList.innerHTML = "";
    profiles.forEach((p) => {
      const row = document.createElement("div");
      const isAct = p.id === active.id;
      const limit = normalizeContentRating(p.maxRating) || "NC-17";
      row.className = `profile-row-card ${isAct ? "active" : ""}`;
      row.innerHTML = `
        <div class="profile-row-left">
          <div class="profile-avatar-circle" style="background:${escapeHtml(p.avatarColorHex || "#00E5FF")}">${escapeHtml((p.name || "M").trim().charAt(0).toUpperCase())}</div>
          <div>
            <div class="profile-row-title">
              <span>${escapeHtml(p.name)}</span>
              ${isAct ? `<span class="profile-rating-pill">ACTIVE</span>` : ""}
              <span class="profile-rating-pill ${limit !== "NC-17" ? "restricted" : ""}">Max ${escapeHtml(limit)}</span>
            </div>
            <div class="profile-row-sub">Synced with paired Android devices</div>
          </div>
        </div>
        <div class="profile-row-controls">
          ${!isAct ? `<button class="btn-primary btn-pill btn-sm prof-switch-btn">Switch</button>` : ""}
          <button class="btn-glass btn-pill btn-sm prof-pg13-btn" title="Quick limit to PG-13">${limit === "PG-13" ? "PG-13 Limit On" : "Limit PG-13"}</button>
          <select class="arcade-select prof-rating-sel" title="Max Content Rating">
            ${CONTENT_RATING_OPTIONS.map((r) => `<option value="${r}" ${limit === r ? "selected" : ""}>${r}</option>`).join("")}
          </select>
          ${profiles.length > 1 ? `<button class="btn-danger btn-pill btn-sm prof-del-btn">Delete</button>` : ""}
        </div>
      `;
      const swBtn = row.querySelector(".prof-switch-btn");
      if (swBtn) swBtn.addEventListener("click", () => selectHostProfile(p.id));
      row.querySelector(".prof-pg13-btn").addEventListener("click", () => updateHostProfileRating(p.id, "PG-13"));
      row.querySelector(".prof-rating-sel").addEventListener("change", (ev) => updateHostProfileRating(p.id, ev.target.value));
      const delBtn = row.querySelector(".prof-del-btn");
      if (delBtn) delBtn.addEventListener("click", () => deleteHostProfile(p.id));
      profileModalList.appendChild(row);
    });
  }

  function openProfileModal(isFirstRun = false) {
    if (!profileModal) return;
    const titleEl = document.getElementById("profile-modal-title");
    const subEl = document.getElementById("profile-modal-subtitle");
    if (titleEl) {
      titleEl.textContent = isFirstRun ? "Set Up Your Computer Profile" : "Host Profiles & Content Ratings";
    }
    if (subEl) {
      subEl.textContent = isFirstRun
        ? "Create or configure your profile and rating limit (G to NC-17). It syncs straight to your Android phone."
        : "Profiles created on this PC sync automatically down to paired Android phones.";
    }
    renderProfileModalList();
    profileModal.classList.remove("hidden");
  }

  function closeProfileModal() {
    if (profileModal) profileModal.classList.add("hidden");
  }

  async function selectHostProfile(profileId) {
    try {
      const res = await apiJson("/api/profiles/select", {
        method: "POST",
        body: JSON.stringify({ profileId }),
      });
      if (state.host) {
        state.host.profiles = res.profiles;
        state.host.activeProfileId = res.activeProfileId;
        state.host.profileSetupCompleted = true;
      }
      updateSidebarCounters();
      renderCurrentView();
      renderProfileModalList();
      showToast(`Switched profile to ${(res.profile && res.profile.name) || "Profile"}`);
    } catch (_) {
      showToast("Failed to switch profile");
    }
  }

  async function updateHostProfileRating(profileId, maxRating) {
    try {
      const res = await apiJson(`/api/profiles/${encodeURIComponent(profileId)}/update`, {
        method: "POST",
        body: JSON.stringify({ maxRating }),
      });
      if (state.host) {
        state.host.profiles = res.profiles;
        state.host.activeProfileId = res.activeProfileId;
        state.host.profileSetupCompleted = true;
      }
      updateSidebarCounters();
      renderCurrentView();
      renderProfileModalList();
      showToast(`Updated rating limit to ${maxRating}`);
    } catch (_) {
      showToast("Failed to update rating limit");
    }
  }

  async function deleteHostProfile(profileId) {
    try {
      const res = await apiJson(`/api/profiles/${encodeURIComponent(profileId)}/delete`, {
        method: "POST",
        body: "{}",
      });
      if (state.host) {
        state.host.profiles = res.profiles;
        state.host.activeProfileId = res.activeProfileId;
      }
      updateSidebarCounters();
      renderCurrentView();
      renderProfileModalList();
      showToast("Deleted profile");
    } catch (_) {
      showToast("At least one profile must stay on host");
    }
  }

  if (btnProfileTop) btnProfileTop.addEventListener("click", () => openProfileModal(false));
  const profileCloseBtn = document.getElementById("profile-modal-close");
  if (profileCloseBtn) profileCloseBtn.addEventListener("click", closeProfileModal);
  if (profileModal) {
    profileModal.addEventListener("click", (e) => {
      if (e.target === profileModal) closeProfileModal();
    });
  }
  if (profileQuickPg13Btn && profileNewRating) {
    profileQuickPg13Btn.addEventListener("click", () => {
      profileNewRating.value = "PG-13";
      if (profileNewName && !profileNewName.value.trim()) profileNewName.value = "Teen / Family";
    });
  }
  if (profileCreateBtn) {
    profileCreateBtn.addEventListener("click", async () => {
      const name = (profileNewName && profileNewName.value.trim()) || "";
      const maxRating = (profileNewRating && profileNewRating.value) || "NC-17";
      if (!name) {
        showToast("Enter a profile name first");
        return;
      }
      try {
        const res = await apiJson("/api/profiles", {
          method: "POST",
          body: JSON.stringify({ name, maxRating, select: true }),
        });
        if (profileNewName) profileNewName.value = "";
        if (state.host) {
          state.host.profiles = res.profiles;
          state.host.activeProfileId = res.activeProfileId;
          state.host.profileSetupCompleted = true;
        }
        updateSidebarCounters();
        renderCurrentView();
        renderProfileModalList();
        showToast(`Created profile "${name}" (${maxRating})`);
      } catch (_) {
        showToast("Failed to create profile");
      }
    });
  }

  // Theater controls
  document.getElementById("theater-close-btn").addEventListener("click", closeTheater);
  document.getElementById("theater-rew-btn").addEventListener("click", () => {
    if (state.webTranscodePreset && state.webTranscodePreset !== "direct" && state.activeVideo) {
      const nextSec = Math.max(0, state.webTranscodeOffsetSec + videoEl.currentTime - 10);
      startTheaterStream(state.activeVideo, state.webTranscodePreset, nextSec);
    } else {
      videoEl.currentTime = Math.max(0, videoEl.currentTime - 10);
    }
  });
  document.getElementById("theater-fwd-btn").addEventListener("click", () => {
    if (state.webTranscodePreset && state.webTranscodePreset !== "direct" && state.activeVideo) {
      const nextSec = state.webTranscodeOffsetSec + videoEl.currentTime + 10;
      startTheaterStream(state.activeVideo, state.webTranscodePreset, nextSec);
    } else {
      videoEl.currentTime = Math.min(videoEl.duration || videoEl.currentTime + 10, videoEl.currentTime + 10);
    }
  });
  if (theaterQuality) {
    theaterQuality.addEventListener("change", () => {
      const item = state.activeVideo;
      if (!item) return;
      const curSec = (state.webTranscodeOffsetSec || 0) + (Number(videoEl.currentTime) || 0);
      state.webTranscodeAutoRetried = true;
      startTheaterStream(item, theaterQuality.value, curSec);
      showToast(`Stream switched: ${theaterQuality.options[theaterQuality.selectedIndex].text}`);
    });
  }
  // ── Web Audio Dynamic Range Compression (Night Mode / DRC) ──────────
  const DRC_STORAGE_KEY = "lootstream_audio_drc_mode_v1";
  const DRC_PRESETS = {
    off: { label: "DRC: Off", threshold: 0, knee: 0, ratio: 1, attack: 0.01, release: 0.2, gain: 1.0, limThresh: 0, limRatio: 1 },
    balanced: { label: "DRC: Balanced", threshold: -22, knee: 18, ratio: 4.0, attack: 0.008, release: 0.22, gain: 1.55, limThresh: -1.5, limRatio: 16 },
    night: { label: "Night Mode", threshold: -28, knee: 22, ratio: 10.0, attack: 0.004, release: 0.26, gain: 2.35, limThresh: -3.0, limRatio: 20 },
  };
  let drcAudioCtx = null;
  const drcPipelines = new WeakMap();

  function loadSavedDrcMode() {
    try {
      const saved = String(localStorage.getItem(DRC_STORAGE_KEY) || "off").toLowerCase();
      if (DRC_PRESETS[saved]) return saved;
    } catch (_) {}
    return "off";
  }

  function isSameOriginMedia(el) {
    if (!el) return false;
    const raw = el.currentSrc || el.src || "";
    if (!raw) return true;
    try {
      const parsed = new URL(raw, window.location.href);
      return parsed.origin === window.location.origin;
    } catch (_) {
      return raw.startsWith("/");
    }
  }

  function applyWebDrcToElement(el, mode) {
    if (!el) return;
    const preset = DRC_PRESETS[mode] || DRC_PRESETS.off;
    let pipe = drcPipelines.get(el);
    if (!pipe && mode === "off") return;
    if (!pipe) {
      if (!isSameOriginMedia(el)) return;
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      try {
        if (!drcAudioCtx) drcAudioCtx = new AudioCtx();
        const source = drcAudioCtx.createMediaElementSource(el);
        const comp = drcAudioCtx.createDynamicsCompressor();
        const makeup = drcAudioCtx.createGain();
        const limiter = drcAudioCtx.createDynamicsCompressor();
        source.connect(comp);
        comp.connect(makeup);
        makeup.connect(limiter);
        limiter.connect(drcAudioCtx.destination);
        pipe = { comp, makeup, limiter };
        drcPipelines.set(el, pipe);
      } catch (_) {
        return;
      }
    }
    if (drcAudioCtx && drcAudioCtx.state === "suspended") {
      drcAudioCtx.resume().catch(() => {});
    }
    const now = drcAudioCtx ? drcAudioCtx.currentTime : 0;
    try {
      pipe.comp.threshold.setValueAtTime(preset.threshold, now);
      pipe.comp.knee.setValueAtTime(preset.knee, now);
      pipe.comp.ratio.setValueAtTime(preset.ratio, now);
      pipe.comp.attack.setValueAtTime(preset.attack, now);
      pipe.comp.release.setValueAtTime(preset.release, now);
      pipe.makeup.gain.setValueAtTime(preset.gain, now);
      pipe.limiter.threshold.setValueAtTime(preset.limThresh, now);
      pipe.limiter.knee.setValueAtTime(1.5, now);
      pipe.limiter.ratio.setValueAtTime(preset.limRatio, now);
      pipe.limiter.attack.setValueAtTime(0.001, now);
      pipe.limiter.release.setValueAtTime(0.08, now);
    } catch (_) {}
  }

  function updateDrcMode(mode, notifyUser = false) {
    const clean = DRC_PRESETS[mode] ? mode : "off";
    state.drcMode = clean;
    try { localStorage.setItem(DRC_STORAGE_KEY, clean); } catch (_) {}
    if (theaterDrc) {
      theaterDrc.value = clean;
      theaterDrc.classList.toggle("toggle-active", clean !== "off");
    }
    if (musicDrcBtn) {
      musicDrcBtn.textContent = DRC_PRESETS[clean].label;
      musicDrcBtn.classList.toggle("toggle-active", clean !== "off");
    }
    applyWebDrcToElement(videoEl, clean);
    applyWebDrcToElement(audioEl, clean);
    if (notifyUser) {
      if (clean === "night") {
        showToast("Night Mode ON — quiet dialogue boosted & loud sounds leveled");
      } else if (clean === "balanced") {
        showToast("Balanced DRC ON — gentle dynamic range leveling");
      } else {
        showToast("DRC Night Mode OFF — original dynamic range");
      }
    }
  }

  updateDrcMode(loadSavedDrcMode(), false);

  theaterSpeed.addEventListener("change", () => {
    videoEl.playbackRate = Number(theaterSpeed.value) || 1;
  });
  if (theaterDrc) {
    theaterDrc.addEventListener("change", () => {
      updateDrcMode(theaterDrc.value, true);
    });
  }
  if (musicDrcBtn) {
    musicDrcBtn.addEventListener("click", () => {
      const order = ["off", "balanced", "night"];
      const next = order[(order.indexOf(state.drcMode) + 1) % order.length];
      updateDrcMode(next, true);
    });
  }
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
  if (theaterRecBtn) {
    theaterRecBtn.addEventListener("click", async () => {
      const ch = state.activeLiveChannel;
      if (!ch) return;
      if (ch.isRecording && ch.activeRecordingId) {
        await stopDvrById(ch.activeRecordingId);
      } else {
        await startInstantDvrForChannel(ch);
      }
    });
  }
  if (iptvImportModal) {
    document.getElementById("iptv-import-close").addEventListener("click", closeIptvImportModal);
    document.getElementById("iptv-import-cancel").addEventListener("click", closeIptvImportModal);
    iptvImportModal.addEventListener("click", (e) => {
      if (e.target === iptvImportModal) closeIptvImportModal();
    });
    if (iptvFileInput) {
      iptvFileInput.addEventListener("change", () => {
        const f = iptvFileInput.files && iptvFileInput.files[0];
        if (!f) return;
        const reader = new FileReader();
        reader.onload = () => {
          state.iptvUploadedText = String(reader.result || "");
          state.iptvUploadedFileName = f.name || "";
          if (iptvRawContent && state.iptvUploadedText.length < 400000) {
            iptvRawContent.value = state.iptvUploadedText;
          }
          if (iptvFileLabel) iptvFileLabel.textContent = `Loaded: ${f.name}`;
          if (iptvSrcName && !iptvSrcName.value.trim()) iptvSrcName.value = f.name.replace(/\.[^.]+$/, "");
        };
        reader.readAsText(f);
      });
    }
    if (iptvEpgFileInput) {
      iptvEpgFileInput.addEventListener("change", () => {
        const f = iptvEpgFileInput.files && iptvEpgFileInput.files[0];
        if (!f) return;
        const reader = new FileReader();
        reader.onload = () => {
          state.iptvUploadedXmltv = String(reader.result || "");
          showToast(`Loaded XMLTV guide: ${f.name}`);
        };
        reader.readAsText(f);
      });
    }
    document.getElementById("iptv-import-submit").addEventListener("click", async () => {
      const name = (iptvSrcName && iptvSrcName.value.trim()) || "";
      const m3uUrl = (iptvM3uUrl && iptvM3uUrl.value.trim()) || "";
      const xmltvUrl = (iptvXmltvUrl && iptvXmltvUrl.value.trim()) || "";
      const rawText = (iptvRawContent && iptvRawContent.value) || state.iptvUploadedText || "";
      try {
        showToast("Importing IPTV / M3U8 / XML source...");
        const res = await apiJson("/api/dvr/iptv/import", {
          method: "POST",
          body: JSON.stringify({
            name,
            m3uUrl,
            xmltvUrl,
            content: rawText,
            fileName: state.iptvUploadedFileName || "",
            xmltvContent: state.iptvUploadedXmltv || "",
          }),
        });
        closeIptvImportModal();
        showToast(`Imported ${res.channelCount || 0} channel(s)`);
        state.dvrTab = "channels";
        await loadDvrState(state.view === "dvr");
      } catch (err) {
        showToast(err.message || "Failed to import IPTV source");
      }
    });
  }
  if (dvrScheduleModal) {
    document.getElementById("dvr-sched-close").addEventListener("click", closeDvrScheduleModal);
    document.getElementById("dvr-sched-cancel").addEventListener("click", closeDvrScheduleModal);
    dvrScheduleModal.addEventListener("click", (e) => {
      if (e.target === dvrScheduleModal) closeDvrScheduleModal();
    });
    document.getElementById("dvr-sched-submit").addEventListener("click", async () => {
      const channelId = dvrSchedChannel ? dvrSchedChannel.value : "";
      const title = (dvrSchedTitle && dvrSchedTitle.value.trim()) || "";
      const startVal = dvrSchedStart ? dvrSchedStart.value : "";
      const durMin = Number((dvrSchedDuration && dvrSchedDuration.value) || 60);
      const startMs = startVal ? new Date(startVal).getTime() : Date.now();
      if (!channelId || !startMs || !isFinite(startMs)) {
        showToast("Choose a valid channel and start date/time");
        return;
      }
      const endMs = startMs + durMin * 60 * 1000;
      try {
        await apiJson("/api/dvr/schedule", {
          method: "POST",
          body: JSON.stringify({ channelId, title, startMs, endMs }),
        });
        closeDvrScheduleModal();
        showToast("Scheduled DVR recording timer");
        state.dvrTab = "recordings";
        await loadDvrState(state.view === "dvr");
      } catch (err) {
        showToast(err.message || "Could not schedule recording");
      }
    });
  }
  if (theaterCcBtn) {
    theaterCcBtn.addEventListener("click", () => {
      const it = state.activeVideo;
      if (!it) return;
      if (!it.hasSubtitles) {
        videoEl.pause();
        openSubtitleModal(it, videoEl.currentTime);
        return;
      }
      state.ccEnabled = !state.ccEnabled;
      for (let i = 0; i < videoEl.textTracks.length; i++) {
        videoEl.textTracks[i].mode = state.ccEnabled ? "showing" : "hidden";
      }
      theaterCcBtn.textContent = state.ccEnabled ? "CC: ON" : "CC: OFF";
      theaterCcBtn.classList.toggle("toggle-active", !!state.ccEnabled);
      showToast(state.ccEnabled ? "Subtitles enabled" : "Subtitles hidden");
    });
  }
  if (theaterEditSubsBtn) {
    theaterEditSubsBtn.addEventListener("click", () => {
      if (!state.activeVideo) return;
      videoEl.pause();
      openSubtitleModal(state.activeVideo, videoEl.currentTime);
    });
  }
  if (subtitleModal) {
    document.getElementById("sub-modal-close").addEventListener("click", closeSubtitleModal);
    document.getElementById("sub-cancel-btn").addEventListener("click", closeSubtitleModal);
    subtitleModal.addEventListener("click", (e) => {
      if (e.target === subtitleModal) closeSubtitleModal();
    });
    subUseTimeBtn.addEventListener("click", () => {
      const curSec = state.activeVideo && state.activeSubItem && state.activeVideo.id === state.activeSubItem.id
        ? Number(videoEl.currentTime || 0)
        : 0;
      subCueStart.value = formatVttTimestamp(curSec);
      subCueEnd.value = formatVttTimestamp(curSec + 4);
      showToast(`Captured timestamp ${subCueStart.value}`);
    });
    subAddCueBtn.addEventListener("click", () => {
      const textVal = (subCueText.value || "").trim();
      if (!textVal) {
        showToast("Type or dictate subtitle dialogue first");
        return;
      }
      const st = (subCueStart.value || "00:00:00.000").trim();
      const en = (subCueEnd.value || "00:00:04.000").trim();
      let cur = (subEditorTextarea.value || "").trim();
      if (!/^WEBVTT/i.test(cur)) cur = "WEBVTT\n\n" + cur;
      subEditorTextarea.value = `${cur}\n\n${st} --> ${en}\n${textVal}\n`;
      subCueText.value = "";
      // Advance next cue timestamp automatically
      const parts = en.split(":");
      if (parts.length === 3) {
        const endSec = Number(parts[0]) * 3600 + Number(parts[1]) * 60 + Number(parts[2]);
        if (!Number.isNaN(endSec)) {
          subCueStart.value = formatVttTimestamp(endSec);
          subCueEnd.value = formatVttTimestamp(endSec + 4);
        }
      }
      subStatusText.textContent = `Added cue (${st} -> ${en}). Click Save & Apply Subtitles when ready.`;
    });
    subFileInput.addEventListener("change", () => {
      const file = subFileInput.files && subFileInput.files[0];
      if (!file) return;
      const reader = new FileReader();
      reader.onload = () => {
        subEditorTextarea.value = String(reader.result || "");
        subStatusText.textContent = `Loaded "${file.name}". Click Save & Apply Subtitles to save to host.`;
      };
      reader.readAsText(file);
      subFileInput.value = "";
    });
    subDictateBtn.addEventListener("click", () => {
      const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
      if (!SpeechRec) {
        showToast("Browser speech recognition not supported here — type text or use Auto-Generate");
        return;
      }
      if (state.subRecognition) {
        try { state.subRecognition.stop(); } catch (_) {}
        return;
      }
      const rec = new SpeechRec();
      rec.lang = navigator.language || "en-US";
      rec.interimResults = true;
      state.subRecognition = rec;
      subDictateBtn.textContent = "Listening... (Tap to Stop)";
      rec.onresult = (ev) => {
        let txt = "";
        for (let i = 0; i < ev.results.length; i++) {
          txt += ev.results[i][0].transcript + " ";
        }
        subCueText.value = txt.trim();
      };
      rec.onerror = () => {
        state.subRecognition = null;
        subDictateBtn.textContent = "Voice Dictate Cue";
      };
      rec.onend = () => {
        state.subRecognition = null;
        subDictateBtn.textContent = "Voice Dictate Cue";
      };
      rec.start();
    });
    subAutoGenBtn.addEventListener("click", async () => {
      const it = state.activeSubItem;
      if (!it) return;
      subAutoGenBtn.disabled = true;
      subStatusText.textContent = "Checking embedded tracks & running host speech-to-text...";
      try {
        const res = await apiJson(`/api/items/${encodeURIComponent(it.id)}/subtitles/generate`, {
          method: "POST",
          body: "{}",
        });
        if (res.ok && res.vttContent) {
          subEditorTextarea.value = res.vttContent;
          it.hasSubtitles = true;
          it.subtitleUrl = res.subtitleUrl;
          it.subtitleLabel = res.subtitleLabel || "Generated Subtitles";
          if (subDeleteBtn) subDeleteBtn.classList.remove("hidden");
          subStatusText.textContent = res.message || `Generated ${res.cueCount} cues!`;
          if (state.activeVideo && state.activeVideo.id === it.id) {
            state.ccEnabled = true;
            attachVideoSubtitles(it, true);
          }
          renderCurrentView();
          showToast(res.message || "Subtitles generated!");
        } else {
          subStatusText.textContent = res.error || "No embedded subtitle track or Whisper STT available. Use Voice Dictate, Cue Builder, or Import .SRT/.VTT.";
        }
      } catch (_) {
        subStatusText.textContent = "Subtitle generation failed.";
      } finally {
        subAutoGenBtn.disabled = false;
      }
    });
    subSaveBtn.addEventListener("click", async () => {
      const it = state.activeSubItem;
      if (!it) return;
      subSaveBtn.disabled = true;
      try {
        const res = await apiJson(`/api/items/${encodeURIComponent(it.id)}/subtitles/save`, {
          method: "POST",
          body: JSON.stringify({ content: subEditorTextarea.value, format: "auto", label: "Created Subtitles (VTT)" }),
        });
        if (res.ok) {
          it.hasSubtitles = true;
          it.subtitleUrl = res.subtitleUrl;
          it.subtitleLabel = res.subtitleLabel || "Created Subtitles (VTT)";
          if (state.activeVideo && state.activeVideo.id === it.id) {
            state.ccEnabled = true;
            attachVideoSubtitles(it, true);
          }
          showToast(`Saved ${res.cueCount} subtitle cues`);
          closeSubtitleModal();
          await refreshState();
        } else {
          subStatusText.textContent = res.error || "Could not save subtitles.";
        }
      } catch (err) {
        subStatusText.textContent = "Please add at least one valid timestamped subtitle cue (e.g. 00:00:01.000 --> 00:00:04.000).";
      } finally {
        subSaveBtn.disabled = false;
      }
    });
    subDeleteBtn.addEventListener("click", async () => {
      const it = state.activeSubItem;
      if (!it) return;
      await apiJson(`/api/items/${encodeURIComponent(it.id)}/subtitles/delete`, { method: "POST", body: "{}" });
      it.hasSubtitles = false;
      it.subtitleUrl = "";
      if (state.activeVideo && state.activeVideo.id === it.id) {
        attachVideoSubtitles(it, false);
      }
      showToast("Subtitles removed from cache");
      closeSubtitleModal();
      await refreshState();
    });
  }
  document.getElementById("theater-next-btn").addEventListener("click", () => {
    if (!state.activeVideo || !state.videoQueue.length) return;
    const idx = state.videoQueue.findIndex((i) => i.id === state.activeVideo.id);
    const next = state.videoQueue[(idx + 1) % state.videoQueue.length];
    playMedia(next, state.videoQueue);
  });
  videoEl.addEventListener("play", () => {
    if (!state.lastVideoSampleMs) state.lastVideoSampleMs = Date.now();
  });
  videoEl.addEventListener("pause", () => {
    if (state.activeVideo && state.lastVideoSampleMs > 0) saveVideoProgress(false);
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
        switchView("settings");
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
        if (state.view === "settings") renderSettingsView();
      }
      return res;
    } catch (_) {
      return null;
    }
  }

  // =========================================================================
  // NES & SNES Web Arcade Emulator + Configurable Key Binds + Gamepads
  // =========================================================================
  const ARCADE_STORAGE_KEY = "lootstream_arcade_keybinds_v1";
  const ARCADE_ACTIONS = [
    { idx: 4, label: "D-Pad Up", ejsGamepad: "DPAD_UP" },
    { idx: 5, label: "D-Pad Down", ejsGamepad: "DPAD_DOWN" },
    { idx: 6, label: "D-Pad Left", ejsGamepad: "DPAD_LEFT" },
    { idx: 7, label: "D-Pad Right", ejsGamepad: "DPAD_RIGHT" },
    { idx: 8, label: "A Button", ejsGamepad: "BUTTON_1" },
    { idx: 0, label: "B Button", ejsGamepad: "BUTTON_2" },
    { idx: 9, label: "X Button (SNES)", ejsGamepad: "BUTTON_3" },
    { idx: 1, label: "Y Button (SNES)", ejsGamepad: "BUTTON_4" },
    { idx: 10, label: "L Shoulder", ejsGamepad: "LEFT_TOP_SHOULDER" },
    { idx: 11, label: "R Shoulder", ejsGamepad: "RIGHT_TOP_SHOULDER" },
    { idx: 3, label: "Start", ejsGamepad: "START" },
    { idx: 2, label: "Select", ejsGamepad: "SELECT" },
  ];

  const DEFAULT_KEYBINDS = {
    4: { ejs: "up arrow", label: "ArrowUp" },
    5: { ejs: "down arrow", label: "ArrowDown" },
    6: { ejs: "left arrow", label: "ArrowLeft" },
    7: { ejs: "right arrow", label: "ArrowRight" },
    8: { ejs: "z", label: "Z" },
    0: { ejs: "x", label: "X" },
    9: { ejs: "a", label: "A" },
    1: { ejs: "s", label: "S" },
    10: { ejs: "q", label: "Q" },
    11: { ejs: "e", label: "E" },
    3: { ejs: "enter", label: "Enter" },
    2: { ejs: "shift", label: "Shift" },
  };

  const WASD_KEYBINDS = {
    4: { ejs: "w", label: "W" },
    5: { ejs: "s", label: "S" },
    6: { ejs: "a", label: "A" },
    7: { ejs: "d", label: "D" },
    8: { ejs: "j", label: "J" },
    0: { ejs: "k", label: "K" },
    9: { ejs: "u", label: "U" },
    1: { ejs: "i", label: "I" },
    10: { ejs: "q", label: "Q" },
    11: { ejs: "e", label: "E" },
    3: { ejs: "enter", label: "Enter" },
    2: { ejs: "shift", label: "Shift" },
  };

  function loadArcadeKeybinds() {
    try {
      const raw = localStorage.getItem(ARCADE_STORAGE_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed && typeof parsed === "object") {
          return { ...DEFAULT_KEYBINDS, ...parsed };
        }
      }
    } catch (_) {}
    return { ...DEFAULT_KEYBINDS };
  }

  function saveArcadeKeybinds(binds) {
    try {
      localStorage.setItem(ARCADE_STORAGE_KEY, JSON.stringify(binds));
    } catch (_) {}
    updateArcadeBindsHint(binds);
    const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
    if (frame && frame.contentWindow) {
      frame.contentWindow.postMessage({ type: "lootstream_set_binds", controls: toEjsDefaultControls(binds) }, "*");
    }
  }

  function updateArcadeBindsHint(binds) {
    if (!arcadeBindsHint) return;
    const b = binds || loadArcadeKeybinds();
    const g = (id) => (b[id] && b[id].label) || "?";
    arcadeBindsHint.textContent = `D-Pad: ${g(4)}/${g(5)}/${g(6)}/${g(7)} | A: ${g(8)} | B: ${g(0)} | X: ${g(9)} | Y: ${g(1)} | L/R: ${g(10)}/${g(11)} | Start: ${g(3)} | Select: ${g(2)}`;
  }

  function browserEventToEjsKey(e) {
    const k = String(e.key || "");
    const lower = k.toLowerCase();
    const mapSpecial = {
      arrowup: ["up arrow", "ArrowUp"],
      arrowdown: ["down arrow", "ArrowDown"],
      arrowleft: ["left arrow", "ArrowLeft"],
      arrowright: ["right arrow", "ArrowRight"],
      enter: ["enter", "Enter"],
      shift: ["shift", "Shift"],
      control: ["ctrl", "Ctrl"],
      alt: ["alt", "Alt"],
      " ": ["space", "Space"],
      tab: ["tab", "Tab"],
      backspace: ["backspace", "Backspace"],
    };
    if (mapSpecial[lower]) return mapSpecial[lower];
    if (k.length === 1) return [lower, k.toUpperCase()];
    return [lower, k];
  }

  function toEjsDefaultControls(binds) {
    const p0 = {};
    ARCADE_ACTIONS.forEach((act) => {
      const entry = binds[act.idx] || DEFAULT_KEYBINDS[act.idx];
      p0[act.idx] = { value: entry.ejs, value2: act.ejsGamepad };
    });
    return { 0: p0, 1: {}, 2: {}, 3: {} };
  }

  function renderKeybindsGrid() {
    if (!keybindsGrid) return;
    const binds = loadArcadeKeybinds();
    keybindsGrid.innerHTML = "";
    ARCADE_ACTIONS.forEach((act) => {
      const cur = binds[act.idx] || DEFAULT_KEYBINDS[act.idx];
      const row = document.createElement("div");
      row.className = "kb-row";
      const isListening = state.arcadeListeningBtn === act.idx;
      row.innerHTML = `
        <span class="kb-label">${escapeHtml(act.label)}</span>
        <button class="kb-key-btn ${isListening ? "listening" : ""}">${escapeHtml(isListening ? "Press key..." : cur.label)}</button>
      `;
      row.querySelector("button").addEventListener("click", () => {
        state.arcadeListeningBtn = act.idx;
        renderKeybindsGrid();
      });
      keybindsGrid.appendChild(row);
    });
  }

  function openKeybindsModal() {
    state.arcadeListeningBtn = null;
    renderKeybindsGrid();
    if (keybindsModal) keybindsModal.classList.remove("hidden");
  }

  function closeKeybindsModal() {
    state.arcadeListeningBtn = null;
    if (keybindsModal) keybindsModal.classList.add("hidden");
    const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
    if (frame) {
      try {
        frame.focus();
      } catch (_) {}
    }
  }

  document.addEventListener("keydown", (e) => {
    if (state.arcadeListeningBtn === null) return;
    e.preventDefault();
    e.stopPropagation();
    if (e.key === "Escape") {
      state.arcadeListeningBtn = null;
      renderKeybindsGrid();
      return;
    }
    const [ejsVal, dispLabel] = browserEventToEjsKey(e);
    const binds = loadArcadeKeybinds();
    binds[state.arcadeListeningBtn] = { ejs: ejsVal, label: dispLabel };
    state.arcadeListeningBtn = null;
    saveArcadeKeybinds(binds);
    renderKeybindsGrid();
  }, true);

  function pollConnectedGamepadsUI() {
    if (!arcadeGamepadPill) return;
    let connectedNames = [];
    try {
      const pads = navigator.getGamepads ? navigator.getGamepads() : [];
      for (let i = 0; i < pads.length; i++) {
        if (pads[i] && pads[i].connected) {
          connectedNames.push(pads[i].id || `Controller ${i + 1}`);
        }
      }
    } catch (_) {}
    if (connectedNames.length > 0) {
      arcadeGamepadPill.classList.add("connected");
      const shortName = connectedNames[0].replace(/\s*\(STANDARD GAMEPAD.*?\)/i, "").slice(0, 34);
      arcadeGamepadPill.textContent = `Controller Connected: ${shortName}`;
    } else {
      arcadeGamepadPill.classList.remove("connected");
      arcadeGamepadPill.textContent = "Keyboard Active (USB / Bluetooth controller ready)";
    }
  }

  // RetroArch Libretro Preferences, Core Registry, Shaders, Save Slots & Cheats
  const RETROARCH_PREFS_KEY = "lootstream_retroarch_prefs_v1";
  const RETROARCH_SHADERS = [
    { value: "", label: "Clean Pixels (No Shader)" },
    { value: "crt-easymode.glslp", label: "CRT Easymode" },
    { value: "crt-aperture.glslp", label: "CRT Aperture" },
    { value: "crt-geom.glslp", label: "CRT Geom Curved" },
    { value: "crt-mattias.glslp", label: "CRT Mattias VHS" },
    { value: "2xScaleHQ.glslp", label: "2xScaleHQ Smooth" },
    { value: "4xScaleHQ.glslp", label: "4xScaleHQ Smooth" },
  ];
  const LIBRETRO_WEB_CORES = {
    nes: [
      { id: "nestopia", name: "Nestopia UE Libretro (Cycle Accurate)", desc: "High-accuracy NES / FDS core" },
      { id: "fceumm", name: "FCEUmm Libretro (Balanced)", desc: "Wide mapper compatibility" },
    ],
    snes: [
      { id: "snes9x", name: "Snes9x Libretro (SuperFX / SA-1)", desc: "Fast & accurate SNES/SFC/SMC core" },
    ],
  };

  function loadRetroArchPrefs() {
    const defaults = {
      engineMode: "retroarch",
      nesCore: "nestopia",
      snesCore: "snes9x",
      shader: "crt-easymode.glslp",
      fastForwardRatio: "3.0",
      rewindEnabled: true,
      saveSlot: 0,
    };
    try {
      const raw = localStorage.getItem(RETROARCH_PREFS_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        if (parsed && typeof parsed === "object") return { ...defaults, ...parsed };
      }
    } catch (_) {}
    return defaults;
  }

  function saveRetroArchPrefs(patch) {
    const next = { ...loadRetroArchPrefs(), ...(patch || {}) };
    try {
      localStorage.setItem(RETROARCH_PREFS_KEY, JSON.stringify(next));
    } catch (_) {}
    return next;
  }

  function loadCheatsForItem(itemId) {
    if (!itemId) return [];
    try {
      const raw = localStorage.getItem("lootstream_cheats_" + itemId);
      if (raw) {
        const arr = JSON.parse(raw);
        if (Array.isArray(arr)) return arr;
      }
    } catch (_) {}
    return [];
  }

  function saveCheatsForItem(itemId, list) {
    if (!itemId) return;
    try {
      localStorage.setItem("lootstream_cheats_" + itemId, JSON.stringify(list || []));
    } catch (_) {}
  }

  function postToArcadeFrame(payload) {
    const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
    if (frame && frame.contentWindow) {
      frame.contentWindow.postMessage(payload, "*");
    }
  }

  function renderCheatsModalList() {
    if (!cheatsListEl || !state.activeGame) return;
    const list = loadCheatsForItem(state.activeGame.id);
    cheatsListEl.innerHTML = "";
    if (list.length === 0) {
      cheatsListEl.innerHTML = `<div class="empty-card" style="padding:14px;">No cheats added for this ROM yet.</div>`;
      return;
    }
    list.forEach((ch, idx) => {
      const row = document.createElement("div");
      row.className = "cheat-row";
      row.innerHTML = `
        <div class="cheat-row-meta">
          <input type="checkbox" ${ch.enabled ? "checked" : ""} />
          <span>${escapeHtml(ch.desc || "Cheat Code")}</span>
          <span class="cheat-code-pill">${escapeHtml(ch.code || "")}</span>
        </div>
        <button class="btn-ghost btn-pill btn-sm">Delete</button>
      `;
      row.querySelector("input").addEventListener("change", (ev) => {
        const cur = loadCheatsForItem(state.activeGame.id);
        if (cur[idx]) {
          cur[idx].enabled = !!ev.target.checked;
          saveCheatsForItem(state.activeGame.id, cur);
          postToArcadeFrame({ type: "lootstream_apply_cheats", cheats: cur });
        }
      });
      row.querySelector("button").addEventListener("click", () => {
        const cur = loadCheatsForItem(state.activeGame.id);
        cur.splice(idx, 1);
        saveCheatsForItem(state.activeGame.id, cur);
        postToArcadeFrame({ type: "lootstream_apply_cheats", cheats: cur });
        renderCheatsModalList();
      });
      cheatsListEl.appendChild(row);
    });
  }

  function openCheatsModal() {
    if (!cheatsModal || !state.activeGame) return;
    renderCheatsModalList();
    cheatsModal.classList.remove("hidden");
  }

  function closeCheatsModal() {
    if (cheatsModal) cheatsModal.classList.add("hidden");
    const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
    if (frame) {
      try { frame.focus(); } catch (_) {}
    }
  }

  async function launchNativeRetroArchForItem(item, coreId) {
    if (!item) return false;
    try {
      const res = await apiJson("/api/retroarch/launch", {
        method: "POST",
        body: JSON.stringify({ itemId: item.id, coreId: coreId || "" }),
      });
      showToast(res.message || `Launched ${item.title} in Desktop RetroArch`);
      return true;
    } catch (err) {
      showToast("Desktop RetroArch unavailable; using Web Libretro core");
      return false;
    }
  }

  async function fetchHostGameAutoSave(itemId, syncKey) {
    if (!itemId) return null;
    const ctrl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => { try { ctrl.abort(); } catch (_) {} }, 1800) : null;
    const skQ = syncKey ? `?syncKey=${encodeURIComponent(syncKey)}` : "";
    try {
      let res = await fetch(`/api/games/${encodeURIComponent(itemId)}/saves${skQ}`, {
        cache: "no-store",
        signal: ctrl ? ctrl.signal : undefined,
      });
      if (res.status === 404) {
        res = await fetch(`/api/games/${encodeURIComponent(itemId)}/autosave${skQ}`, {
          cache: "no-store",
          signal: ctrl ? ctrl.signal : undefined,
        });
      }
      if (!res.ok) return null;
      const data = await res.json();
      if (!data || !data.exists) return null;
      if (data.slots && typeof data.slots === "object") {
        for (let s = 0; s <= 3; s++) {
          const slotObj = data.slots[String(s)];
          if (slotObj && slotObj.stateBase64) {
            const tsKey = "lootstream_save_" + itemId + "_ts_s" + s;
            const localTs = Number(localStorage.getItem(tsKey) || "0");
            const hostTs = Number(slotObj.updatedAt || data.updatedAt || 0);
            if (hostTs >= localTs || !localStorage.getItem("lootstream_save_" + itemId + "_s" + s)) {
              try {
                localStorage.setItem("lootstream_save_" + itemId + "_s" + s, slotObj.stateBase64);
                localStorage.setItem(tsKey, String(hostTs));
                if (s === 0) localStorage.setItem("lootstream_save_" + itemId, slotObj.stateBase64);
              } catch (_) {}
            }
          }
        }
      }
      return data;
    } catch (_) {
      return null;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function captureAndUploadHostAutoSave(item, romSys, coreId, silent) {
    if (!item || !state.arcadeStarted) return false;
    const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
    if (!frame || !frame.contentWindow || typeof frame.contentWindow.__lsCaptureExitSave !== "function") {
      return false;
    }
    let snap = null;
    try {
      snap = frame.contentWindow.__lsCaptureExitSave();
    } catch (_) {
      snap = null;
    }
    if (!snap || (!snap.stateBase64 && !snap.sramBase64)) {
      return false;
    }
    if (snap.sramBase64) {
      try { localStorage.setItem("lootstream_sram_" + item.id, snap.sramBase64); } catch (_) {}
    }
    if (snap.stateBase64) {
      try { localStorage.setItem("lootstream_autosave_" + item.id, snap.stateBase64); } catch (_) {}
    }
    const ctrl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => { try { ctrl.abort(); } catch (_) {} }, 2800) : null;
    const nowMs = Date.now();
    try {
      const res = await fetch(`/api/games/${encodeURIComponent(item.id)}/saves`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: item.title || "",
          system: romSys || "",
          syncKey: item.syncKey || "",
          coreId: coreId || "",
          updatedAt: nowMs,
          stateUpdatedAt: snap.stateBase64 ? nowMs : 0,
          sramUpdatedAt: snap.sramBase64 ? nowMs : 0,
          stateBase64: snap.stateBase64 || "",
          sramBase64: snap.sramBase64 || "",
        }),
        signal: ctrl ? ctrl.signal : undefined,
      });
      if (res.ok) {
        if (!silent) showToast("Synced progress across devices");
        return true;
      }
      return false;
    } catch (_) {
      return false;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function openArcadeEmulator(item, romSys, opts = {}) {
    closeTheater();
    const prefs = loadRetroArchPrefs();
    const engineMode = opts.engineMode || prefs.engineMode || "retroarch";
    const configuredCore = opts.coreId || (romSys === "snes" ? prefs.snesCore : prefs.nesCore);

    if (!opts.forceWeb && engineMode === "retroarch" && typeof configuredCore === "string" && configuredCore.startsWith("native:")) {
      const natId = configuredCore.slice("native:".length);
      launchNativeRetroArchForItem(item, natId).then((ok) => {
        if (!ok) openArcadeEmulator(item, romSys, { ...opts, forceWeb: true, coreId: romSys === "snes" ? "snes9x" : "nestopia" });
      });
      return;
    }

    const webCores = LIBRETRO_WEB_CORES[romSys] || LIBRETRO_WEB_CORES.nes;
    let activeCoreId = (engineMode === "basic")
      ? (romSys === "snes" ? "snes9x" : "fceumm")
      : (webCores.some((c) => c.id === configuredCore) ? configuredCore : webCores[0].id);

    state.activeGame = item;
    state.arcadeSys = romSys;
    state.arcadeCoreId = activeCoreId;
    state.arcadeMuted = false;
    state.arcadeFfActive = false;
    state.arcadeRewindActive = false;
    state.arcadeMenuOpen = false;
    state.arcadeStarted = false;
    state.arcadeClosing = false;
    if (arcadeMuteBtn) arcadeMuteBtn.textContent = "Mute";
    if (arcadeFfBtn) arcadeFfBtn.classList.remove("toggle-active");
    if (arcadeRewindBtn) arcadeRewindBtn.classList.remove("toggle-active");
    if (arcadeMenuBtn) arcadeMenuBtn.classList.remove("toggle-active");

    if (arcadeSysBadge) {
      arcadeSysBadge.textContent = romSys === "snes" ? "SNES" : "NES";
      arcadeSysBadge.className = "arcade-sys-badge " + (romSys === "snes" ? "snes" : "nes");
    }
    if (arcadeEngineBadge) {
      arcadeEngineBadge.textContent = engineMode === "basic" ? "BASIC ENGINE" : "RETROARCH CORE";
      arcadeEngineBadge.className = "arcade-engine-badge" + (engineMode === "basic" ? " basic" : "");
    }
    const coreObj = webCores.find((c) => c.id === activeCoreId) || webCores[0];
    if (arcadeTitleEl) arcadeTitleEl.textContent = item.title || "Retro Game";
    if (arcadeSubtitleEl) {
      arcadeSubtitleEl.textContent = [
        romSys === "snes" ? "Super Nintendo (SNES)" : "Nintendo (NES)",
        coreObj.name,
        formatSize(item.fileSizeBytes),
      ].filter(Boolean).join(" · ");
    }

    if (arcadeCoreSelect) {
      const nativeCores = ((state.nativeRetroArch && state.nativeRetroArch.cores) || []).filter((c) => c.system === romSys);
      arcadeCoreSelect.innerHTML = webCores
        .map((c) => `<option value="${escapeHtml(c.id)}" ${c.id === activeCoreId ? "selected" : ""}>${escapeHtml(c.name)}</option>`)
        .join("") +
        nativeCores
          .map((c) => `<option value="native:${escapeHtml(c.id)}">Launch Native: ${escapeHtml(c.name)}</option>`)
          .join("");
    }
    if (arcadeShaderSelect) {
      arcadeShaderSelect.value = engineMode === "retroarch" ? (prefs.shader || "") : "";
      arcadeShaderSelect.classList.toggle("hidden", engineMode === "basic");
    }
    if (arcadeSlotSelect) arcadeSlotSelect.value = String(prefs.saveSlot || 0);
    if (arcadeFfBtn) arcadeFfBtn.classList.toggle("hidden", engineMode === "basic");
    if (arcadeRewindBtn) arcadeRewindBtn.classList.toggle("hidden", engineMode === "basic");
    if (arcadeCheatsBtn) arcadeCheatsBtn.classList.toggle("hidden", engineMode === "basic");
    if (arcadeMenuBtn) arcadeMenuBtn.classList.toggle("hidden", engineMode === "basic");
    if (arcadeNativeRaBtn) {
      arcadeNativeRaBtn.classList.toggle("hidden", !(state.nativeRetroArch && state.nativeRetroArch.installed));
    }

    if (arcadeStatusText) {
      arcadeStatusText.textContent = `Checking host cache & loading ${coreObj.name}...`;
    }
    updateArcadeBindsHint();
    if (arcadeModal) arcadeModal.classList.remove("hidden");

    const hostSave = opts.skipAutoResume ? null : await fetchHostGameAutoSave(item.id, item.syncKey || "");
    if (state.activeGame !== item || state.arcadeClosing) return;

    const origin = window.location.origin;
    const romUrl = origin + item.streamUrl + (item.streamUrl.includes("?") ? "&" : "?") + "extract=rom";
    const binds = loadArcadeKeybinds();
    const controlsJson = JSON.stringify(toEjsDefaultControls(binds));
    const gameIdSafe = String(item.id || item.title || "game").replace(/[^a-zA-Z0-9_-]/g, "_");
    const cheatsArr = loadCheatsForItem(item.id).map((ch) => [ch.desc || "Cheat", ch.code || "", !!ch.enabled]);
    const savedSram = (hostSave && hostSave.sramBase64) || localStorage.getItem("lootstream_sram_" + item.id) || "";
    const autoStateB64 = (hostSave && hostSave.stateBase64) || "";
    const shaderVal = engineMode === "retroarch" ? (prefs.shader || "") : "";
    const ffRatio = prefs.fastForwardRatio || "3.0";
    const rewindOn = engineMode === "retroarch" && !!prefs.rewindEnabled;

    const srcDoc = `<!DOCTYPE html>
<html>
<head>
<meta charset="UTF-8" />
<base href="${origin}/" />
<link rel="stylesheet" href="${origin}/emulator/emulator.min.css" />
<style>
  html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
  #game { width: 100%; height: 100%; }
  .ejs_virtualGamepad_parent { display: none !important; }
</style>
</head>
<body>
<div id="game"></div>
<script>
  (function() {
    try {
      var origGetCtx = HTMLCanvasElement.prototype.getContext;
      HTMLCanvasElement.prototype.getContext = function(type, attrs) {
        if (type === "webgl" || type === "webgl2" || type === "experimental-webgl") {
          return origGetCtx.call(this, type, Object.assign({}, attrs || {}, { preserveDrawingBuffer: true }));
        }
        return origGetCtx.call(this, type, attrs);
      };
    } catch (_) {}
  })();
</script>
<script src="${origin}/emulator/emulator.min.js"></script>
<script>
  (function() {
    var controlsObj = ${controlsJson};
    var initialCheats = ${JSON.stringify(cheatsArr)};
    var initialShader = ${JSON.stringify(shaderVal)};
    var initialSram = ${JSON.stringify(savedSram)};
    var initialAutoState = ${JSON.stringify(autoStateB64)};
    var coreStarted = false;

    function bytesToBase64(bytes) {
      if (!bytes || !bytes.length) return "";
      var chunk = 0x8000;
      var parts = [];
      for (var i = 0; i < bytes.length; i += chunk) {
        parts.push(String.fromCharCode.apply(null, bytes.subarray(i, Math.min(i + chunk, bytes.length))));
      }
      return btoa(parts.join(""));
    }

    window.__lsCaptureExitSave = function() {
      var emu = window.EJS_emulator;
      if (!emu || !emu.gameManager || !coreStarted) return null;
      var stateBase64 = "";
      var sramBase64 = "";
      try {
        if (emu.gameManager.saveSaveFiles) emu.gameManager.saveSaveFiles();
      } catch (_) {}
      try {
        if (emu.gameManager.getState) {
          var st = emu.gameManager.getState();
          if (st && st.length) stateBase64 = bytesToBase64(st);
        }
      } catch (_) {}
      try {
        if (emu.gameManager.FS && emu.gameManager.getSaveFilePath) {
          var p = emu.gameManager.getSaveFilePath();
          if (p) {
            var sr = emu.gameManager.FS.readFile(p);
            if (sr && sr.length) sramBase64 = bytesToBase64(sr);
          }
        }
      } catch (_) {}
      if (!stateBase64 && !sramBase64) return null;
      return { stateBase64: stateBase64, sramBase64: sramBase64 };
    };

    var filePaths = {
      "version.json": ${JSON.stringify(origin + "/emulator/version.json")},
      "extractzip.js": ${JSON.stringify(origin + "/emulator/compression/extractzip.js")},
      "extract7z.js": ${JSON.stringify(origin + "/emulator/compression/extract7z.js")},
      "fceumm.json": ${JSON.stringify(origin + "/emulator/cores/reports/fceumm.json")},
      "nestopia.json": ${JSON.stringify(origin + "/emulator/cores/reports/nestopia.json")},
      "snes9x.json": ${JSON.stringify(origin + "/emulator/cores/reports/snes9x.json")},
      "fceumm-wasm.data": ${JSON.stringify(origin + "/emulator/cores/fceumm-legacy-wasm.data")},
      "fceumm-legacy-wasm.data": ${JSON.stringify(origin + "/emulator/cores/fceumm-legacy-wasm.data")},
      "nestopia-wasm.data": ${JSON.stringify(origin + "/emulator/cores/nestopia-legacy-wasm.data")},
      "nestopia-legacy-wasm.data": ${JSON.stringify(origin + "/emulator/cores/nestopia-legacy-wasm.data")},
      "snes9x-wasm.data": ${JSON.stringify(origin + "/emulator/cores/snes9x-legacy-wasm.data")},
      "snes9x-legacy-wasm.data": ${JSON.stringify(origin + "/emulator/cores/snes9x-legacy-wasm.data")}
    };
    var config = {
      gameUrl: ${JSON.stringify(romUrl)},
      dataPath: ${JSON.stringify(origin + "/emulator/")},
      system: ${JSON.stringify(activeCoreId)},
      gameName: ${JSON.stringify(item.title || "Game")},
      gameId: ${JSON.stringify("loot_" + gameIdSafe)},
      color: "#00E5FF",
      backgroundColor: "#000000",
      startOnLoaded: true,
      startOnLoad: true,
      disableCue: true,
      disableDatabases: true,
      forceLegacyCores: true,
      threads: false,
      defaultControllers: controlsObj,
      cheats: initialCheats,
      shaders: (${JSON.stringify(engineMode === "retroarch")} && window.EJS_SHADERS) ? Object.assign({}, window.EJS_SHADERS) : undefined,
      defaultOptions: {
        shader: initialShader || "disabled",
        "ff-ratio": ${JSON.stringify(ffRatio)},
        rewindEnabled: ${JSON.stringify(rewindOn ? "enabled" : "disabled")}
      },
      filePaths: filePaths,
      buttonOpts: {
        fullscreen: true,
        playPause: true,
        restart: true,
        mute: true,
        saveState: true,
        loadState: true,
        saveSavFiles: false,
        loadSavFiles: false,
        cheat: ${JSON.stringify(engineMode === "retroarch")},
        settings: ${JSON.stringify(engineMode === "retroarch")},
        screenshot: true,
        netplay: false,
        cacheManage: false,
        screenRecord: false,
        contextMenu: true
      }
    };

    try {
      var emu = new EmulatorJS("#game", config);
      window.EJS_emulator = emu;

      emu.on("start", function() {
        coreStarted = true;
        try {
          if (emu.toggleVirtualGamepad) emu.toggleVirtualGamepad(false);
          if (initialShader && emu.changeSettingOption) {
            emu.changeSettingOption("shader", initialShader);
          }
          if (emu.gameManager && emu.gameManager.setFastForwardRatio) {
            emu.gameManager.setFastForwardRatio(Number(${JSON.stringify(ffRatio)}) || 3.0);
          }
          if (initialSram && emu.gameManager && emu.gameManager.loadSaveFiles) {
            var rawS = atob(initialSram);
            var arrS = new Uint8Array(rawS.length);
            for (var k = 0; k < rawS.length; k++) arrS[k] = rawS.charCodeAt(k);
            emu.gameManager.FS.writeFile(emu.gameManager.getSaveFilePath(), arrS);
            emu.gameManager.loadSaveFiles();
          }
          if (initialAutoState && emu.gameManager && emu.gameManager.loadState) {
            setTimeout(function() {
              try {
                var rawSt = atob(initialAutoState);
                var arrSt = new Uint8Array(rawSt.length);
                for (var s = 0; s < rawSt.length; s++) arrSt[s] = rawSt.charCodeAt(s);
                emu.gameManager.loadState(arrSt);
                window.parent.postMessage({ type: "lootstream_autosave_resumed" }, "*");
              } catch (_) {}
            }, 180);
          }
          window.parent.postMessage({ type: "lootstream_emu_started" }, "*");
        } catch (err) {
          window.parent.postMessage({ type: "lootstream_emu_started" }, "*");
        }
      });

      emu.on("saveSave", function(data) {
        try {
          if (!data || !data.save) return;
          window.parent.postMessage({ type: "lootstream_sram_saved", data: bytesToBase64(data.save) }, "*");
        } catch (_) {}
      });
    } catch (bootErr) {
      window.parent.postMessage({ type: "lootstream_emu_error", message: String(bootErr) }, "*");
    }

    window.addEventListener("message", function(ev) {
      var msg = ev && ev.data;
      if (!msg || typeof msg !== "object") return;
      var emu = window.EJS_emulator;
      if (!emu) return;
      try {
        if (msg.type === "lootstream_set_binds" && msg.controls) {
          emu.defaultControllers = msg.controls;
          emu.controls = JSON.parse(JSON.stringify(msg.controls));
          if (emu.saveSettings) emu.saveSettings();
        } else if (msg.type === "lootstream_save_state" && emu.gameManager && emu.gameManager.getState) {
          if (emu.gameManager.saveSaveFiles) emu.gameManager.saveSaveFiles();
          var st = emu.gameManager.getState();
          window.parent.postMessage({ type: "lootstream_state_saved", slot: msg.slot || 0, data: bytesToBase64(st) }, "*");
        } else if (msg.type === "lootstream_load_state" && msg.data && emu.gameManager && emu.gameManager.loadState) {
          var raw = atob(msg.data);
          var arr = new Uint8Array(raw.length);
          for (var j = 0; j < raw.length; j++) arr[j] = raw.charCodeAt(j);
          emu.gameManager.loadState(arr);
          window.parent.postMessage({ type: "lootstream_state_loaded", slot: msg.slot || 0 }, "*");
        } else if (msg.type === "lootstream_reset" && emu.gameManager && emu.gameManager.restart) {
          emu.gameManager.restart();
        } else if (msg.type === "lootstream_mute") {
          if (emu.setVolume) emu.setVolume(msg.muted ? 0 : 0.85);
        } else if (msg.type === "lootstream_set_shader") {
          if (emu.changeSettingOption) emu.changeSettingOption("shader", msg.shader || "disabled");
        } else if (msg.type === "lootstream_toggle_ff" && emu.gameManager) {
          if (emu.gameManager.setFastForwardRatio) emu.gameManager.setFastForwardRatio(Number(msg.ratio || 3));
          if (emu.gameManager.toggleFastForward) emu.gameManager.toggleFastForward(msg.active ? 1 : 0);
        } else if (msg.type === "lootstream_toggle_rewind" && emu.gameManager && emu.gameManager.toggleRewind) {
          emu.gameManager.toggleRewind(msg.active ? 1 : 0);
        } else if (msg.type === "lootstream_toggle_menu") {
          if (emu.openSettings) emu.openSettings(msg.open ? true : false);
          else if (emu.toggleSettings) emu.toggleSettings();
        } else if (msg.type === "lootstream_apply_cheats" && emu.gameManager) {
          if (emu.gameManager.resetCheat) emu.gameManager.resetCheat();
          var list = msg.cheats || [];
          for (var c = 0; c < list.length; c++) {
            if (list[c].enabled && emu.gameManager.setCheat) {
              emu.gameManager.setCheat(c, 1, list[c].code);
            }
          }
        } else if (msg.type === "lootstream_sim_input" && emu.gameManager && emu.gameManager.simulateInput) {
          var pPort = Number(msg.player || 0);
          if (isNaN(pPort) || pPort < 0 || pPort > 3) pPort = 0;
          emu.gameManager.simulateInput(pPort, Number(msg.btn), msg.down ? 1 : 0);
        } else if (msg.type === "lootstream_set_p2_keyboard") {
          window.__lsP2KbEnabled = !!msg.enabled;
        } else if (msg.type === "lootstream_capture_frame" && coreStarted) {
          var srcCanvas = document.querySelector("#game canvas");
          if (srcCanvas && srcCanvas.width && srcCanvas.height) {
            var tw = Number(msg.maxWidth || 320);
            var th = Math.max(96, Math.round(tw * (srcCanvas.height / srcCanvas.width)));
            if (!window.__lsCapCanvas) {
              window.__lsCapCanvas = document.createElement("canvas");
              window.__lsCapCtx = window.__lsCapCanvas.getContext("2d");
            }
            if (window.__lsCapCanvas.width !== tw || window.__lsCapCanvas.height !== th) {
              window.__lsCapCanvas.width = tw;
              window.__lsCapCanvas.height = th;
            }
            if (window.__lsCapCtx) {
              window.__lsCapCtx.imageSmoothingEnabled = false;
              window.__lsCapCtx.drawImage(srcCanvas, 0, 0, tw, th);
              var dataUrl = window.__lsCapCanvas.toDataURL("image/jpeg", Number(msg.quality || 0.6));
              window.parent.postMessage({ type: "lootstream_frame_captured", dataUrl: dataUrl }, "*");
            }
          }
        }
      } catch (err) {
        window.parent.postMessage({ type: "lootstream_emu_error", message: String(err) }, "*");
      }
    });

    // Local Player 2 Split Keyboard (when enabled) + 2nd USB/Bluetooth Gamepad -> Port 2
    window.__lsP2KbEnabled = false;
    var p2KeyMap = {
      KeyI: 4, KeyK: 5, KeyJ: 6, KeyL: 7,
      KeyO: 8, KeyU: 0, KeyP: 9, KeyY: 1,
      Digit7: 10, Digit8: 11, KeyN: 2, KeyM: 3
    };
    window.addEventListener("keydown", function(e) {
      if (!window.__lsP2KbEnabled || !coreStarted) return;
      var btn = p2KeyMap[e.code];
      if (btn === undefined) return;
      e.preventDefault();
      if (!e.repeat && window.EJS_emulator && window.EJS_emulator.gameManager) {
        window.EJS_emulator.gameManager.simulateInput(1, btn, 1);
      }
    });
    window.addEventListener("keyup", function(e) {
      if (!window.__lsP2KbEnabled || !coreStarted) return;
      var btn = p2KeyMap[e.code];
      if (btn === undefined) return;
      e.preventDefault();
      if (window.EJS_emulator && window.EJS_emulator.gameManager) {
        window.EJS_emulator.gameManager.simulateInput(1, btn, 0);
      }
    });

    var p2GpPrev = {};
    function pollSecondGamepad() {
      try {
        if (coreStarted && window.EJS_emulator && window.EJS_emulator.gameManager && navigator.getGamepads) {
          var pads = navigator.getGamepads();
          var connected = [];
          for (var g = 0; g < pads.length; g++) {
            if (pads[g] && pads[g].connected) connected.push(pads[g]);
          }
          if (connected.length >= 2) {
            var p2 = connected[1];
            var b = p2.buttons || [];
            var ax = p2.axes || [];
            var st = {
              0: !!(b[0] && b[0].pressed),
              8: !!(b[1] && b[1].pressed),
              1: !!(b[2] && b[2].pressed),
              9: !!(b[3] && b[3].pressed),
              10: !!(b[4] && b[4].pressed),
              11: !!(b[5] && b[5].pressed),
              2: !!(b[8] && b[8].pressed),
              3: !!(b[9] && b[9].pressed),
              4: !!(b[12] && b[12].pressed) || (ax[1] || 0) < -0.45,
              5: !!(b[13] && b[13].pressed) || (ax[1] || 0) > 0.45,
              6: !!(b[14] && b[14].pressed) || (ax[0] || 0) < -0.45,
              7: !!(b[15] && b[15].pressed) || (ax[0] || 0) > 0.45
            };
            Object.keys(st).forEach(function(k) {
              var id = Number(k);
              if (!!p2GpPrev[id] !== st[id]) {
                p2GpPrev[id] = st[id];
                window.EJS_emulator.gameManager.simulateInput(1, id, st[id] ? 1 : 0);
              }
            });
          }
        }
      } catch (_) {}
      requestAnimationFrame(pollSecondGamepad);
    }
    requestAnimationFrame(pollSecondGamepad);
  })();
</script>
</body>
</html>`;

    arcadeMount.innerHTML = "";
    const iframe = document.createElement("iframe");
    iframe.className = "arcade-frame";
    iframe.setAttribute("allow", "autoplay; fullscreen; gamepad");
    iframe.srcdoc = srcDoc;
    arcadeMount.appendChild(iframe);
    setTimeout(() => {
      try {
        iframe.focus();
      } catch (_) {}
    }, 250);

    clearInterval(state.arcadeGamepadTimer);
    pollConnectedGamepadsUI();
    state.arcadeGamepadTimer = setInterval(pollConnectedGamepadsUI, 900);

    clearInterval(state.arcadeAutoSaveTimer);
    state.arcadeAutoSaveTimer = setInterval(() => {
      if (state.activeGame === item && state.arcadeStarted && !state.arcadeClosing) {
        captureAndUploadHostAutoSave(item, romSys, activeCoreId, true);
      }
    }, 30000);
  }

  async function closeArcadeEmulator() {
    if (state.arcadeClosing) return;
    state.arcadeClosing = true;
    clearInterval(state.arcadeGamepadTimer);
    clearInterval(state.arcadeAutoSaveTimer);
    state.arcadeAutoSaveTimer = null;

    const active = state.activeGame;
    const sys = state.arcadeSys;
    const coreId = state.arcadeCoreId;
    if (active && state.arcadeStarted) {
      if (arcadeStatusText) arcadeStatusText.textContent = "Auto-saving progress to host computer cache...";
      await Promise.race([
        captureAndUploadHostAutoSave(active, sys, coreId, false),
        new Promise((resolve) => setTimeout(resolve, 2600)),
      ]);
    }

    stopWebNetplayHostRoom();
    state.arcadeStarted = false;
    state.activeGame = null;
    state.arcadeClosing = false;
    if (arcadeMount) arcadeMount.innerHTML = "";
    if (arcadeModal) arcadeModal.classList.add("hidden");
    closeCheatsModal();
    closeNetplayHostModal();
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
  }

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "hidden" && state.activeGame && state.arcadeStarted && !state.arcadeClosing) {
      captureAndUploadHostAutoSave(state.activeGame, state.arcadeSys, state.arcadeCoreId, true);
    }
  });
  window.addEventListener("pagehide", () => {
    if (state.activeGame && state.arcadeStarted && !state.arcadeClosing) {
      captureAndUploadHostAutoSave(state.activeGame, state.arcadeSys, state.arcadeCoreId, true);
    }
  });

  window.addEventListener("message", (ev) => {
    const msg = ev && ev.data;
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "lootstream_emu_started") {
      state.arcadeStarted = true;
      if (arcadeStatusText) arcadeStatusText.textContent = "Running 60 FPS · Libretro Core Active · Host Auto-Save Ready";
      const frame = arcadeMount ? arcadeMount.querySelector("iframe") : null;
      if (frame) {
        try {
          frame.focus();
        } catch (_) {}
      }
    } else if (msg.type === "lootstream_autosave_resumed") {
      if (arcadeStatusText) arcadeStatusText.textContent = "Resumed from host cache · 60 FPS · Auto-Save Active";
      showToast("Resumed auto-save from host cache");
    } else if (msg.type === "lootstream_state_saved" && msg.data && state.activeGame) {
      const slotNum = Number(msg.slot || 0);
      const nowMs = Date.now();
      const slotKey = "lootstream_save_" + state.activeGame.id + "_s" + slotNum;
      try {
        localStorage.setItem(slotKey, msg.data);
        localStorage.setItem("lootstream_save_" + state.activeGame.id + "_ts_s" + slotNum, String(nowMs));
        if (slotNum === 0) localStorage.setItem("lootstream_save_" + state.activeGame.id, msg.data);
        showToast(`Saved & Synced Slot ${slotNum + 1}!`);
      } catch (_) {
        showToast("Save state too large for browser storage");
      }
      const gItem = state.activeGame;
      const gSys = state.arcadeSys || "nes";
      const gCore = state.arcadeCoreId || "";
      const slotsObj = {};
      slotsObj[String(slotNum)] = { stateBase64: msg.data, updatedAt: nowMs };
      fetch(`/api/games/${encodeURIComponent(gItem.id)}/saves`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: gItem.title || "",
          system: gSys,
          syncKey: gItem.syncKey || "",
          coreId: gCore,
          updatedAt: nowMs,
          slots: slotsObj,
        }),
      }).catch(() => {});
    } else if (msg.type === "lootstream_sram_saved" && msg.data && state.activeGame) {
      const nowMs = Date.now();
      try {
        localStorage.setItem("lootstream_sram_" + state.activeGame.id, msg.data);
      } catch (_) {}
      const gItem = state.activeGame;
      fetch(`/api/games/${encodeURIComponent(gItem.id)}/saves`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: gItem.title || "",
          system: state.arcadeSys || "nes",
          syncKey: gItem.syncKey || "",
          coreId: state.arcadeCoreId || "",
          updatedAt: nowMs,
          sramUpdatedAt: nowMs,
          sramBase64: msg.data,
        }),
      }).catch(() => {});
    } else if (msg.type === "lootstream_state_loaded") {
      showToast(`Loaded Slot ${Number(msg.slot || 0) + 1}!`);
    } else if (msg.type === "lootstream_frame_captured" && msg.dataUrl) {
      handleCapturedNetplayHostFrame(msg.dataUrl);
    } else if (msg.type === "lootstream_emu_error") {
      showToast(msg.message || "Emulator action failed");
    }
  });

  window.addEventListener("gamepadconnected", pollConnectedGamepadsUI);
  window.addEventListener("gamepaddisconnected", pollConnectedGamepadsUI);

  if (arcadeCoreSelect) {
    arcadeCoreSelect.addEventListener("change", () => {
      if (!state.activeGame) return;
      const val = arcadeCoreSelect.value;
      const rSys = state.arcadeSys || detectRomSystem(state.activeGame) || "nes";
      if (val.startsWith("native:")) {
        launchNativeRetroArchForItem(state.activeGame, val.slice("native:".length));
        arcadeCoreSelect.value = state.arcadeCoreId || (rSys === "snes" ? "snes9x" : "nestopia");
        return;
      }
      saveRetroArchPrefs(rSys === "snes" ? { snesCore: val, engineMode: "retroarch" } : { nesCore: val, engineMode: "retroarch" });
      openArcadeEmulator(state.activeGame, rSys, { engineMode: "retroarch", coreId: val, forceWeb: true });
      showToast(`Reloading ROM with ${val}...`);
    });
  }
  if (arcadeShaderSelect) {
    arcadeShaderSelect.addEventListener("change", () => {
      const sh = arcadeShaderSelect.value || "";
      saveRetroArchPrefs({ shader: sh });
      postToArcadeFrame({ type: "lootstream_set_shader", shader: sh });
      showToast(sh ? `Shader: ${sh.replace(".glslp", "")}` : "Shader: Clean Pixels");
    });
  }
  if (arcadeSlotSelect) {
    arcadeSlotSelect.addEventListener("change", () => {
      const slot = Number(arcadeSlotSelect.value || 0);
      saveRetroArchPrefs({ saveSlot: slot });
      showToast(`Selected Save Slot ${slot + 1}`);
    });
  }
  if (arcadeFfBtn) {
    arcadeFfBtn.addEventListener("click", () => {
      state.arcadeFfActive = !state.arcadeFfActive;
      arcadeFfBtn.classList.toggle("toggle-active", state.arcadeFfActive);
      const ratio = loadRetroArchPrefs().fastForwardRatio || "3.0";
      postToArcadeFrame({ type: "lootstream_toggle_ff", active: state.arcadeFfActive, ratio });
    });
  }
  if (arcadeRewindBtn) {
    arcadeRewindBtn.addEventListener("click", () => {
      state.arcadeRewindActive = !state.arcadeRewindActive;
      arcadeRewindBtn.classList.toggle("toggle-active", state.arcadeRewindActive);
      postToArcadeFrame({ type: "lootstream_toggle_rewind", active: state.arcadeRewindActive });
    });
  }
  if (arcadeCheatsBtn) arcadeCheatsBtn.addEventListener("click", openCheatsModal);
  if (arcadeMenuBtn) {
    arcadeMenuBtn.addEventListener("click", () => {
      state.arcadeMenuOpen = !state.arcadeMenuOpen;
      arcadeMenuBtn.classList.toggle("toggle-active", state.arcadeMenuOpen);
      postToArcadeFrame({ type: "lootstream_toggle_menu", open: state.arcadeMenuOpen });
    });
  }
  if (arcadeNativeRaBtn) {
    arcadeNativeRaBtn.addEventListener("click", () => {
      if (state.activeGame) launchNativeRetroArchForItem(state.activeGame, "");
    });
  }

  const cheatsCloseBtn = document.getElementById("cheats-modal-close");
  if (cheatsCloseBtn) cheatsCloseBtn.addEventListener("click", closeCheatsModal);
  const cheatsDoneBtn = document.getElementById("cheats-done-btn");
  if (cheatsDoneBtn) cheatsDoneBtn.addEventListener("click", closeCheatsModal);
  if (cheatsModal) {
    cheatsModal.addEventListener("click", (e) => {
      if (e.target === cheatsModal) closeCheatsModal();
    });
  }
  const cheatAddBtn = document.getElementById("cheat-add-btn");
  if (cheatAddBtn) {
    cheatAddBtn.addEventListener("click", () => {
      if (!state.activeGame) return;
      const desc = (cheatDescInput && cheatDescInput.value.trim()) || "Custom Cheat";
      const code = (cheatCodeInput && cheatCodeInput.value.trim()) || "";
      if (!code) {
        showToast("Enter a cheat code first");
        return;
      }
      const list = loadCheatsForItem(state.activeGame.id);
      list.push({ desc, code, enabled: true });
      saveCheatsForItem(state.activeGame.id, list);
      if (cheatDescInput) cheatDescInput.value = "";
      if (cheatCodeInput) cheatCodeInput.value = "";
      postToArcadeFrame({ type: "lootstream_apply_cheats", cheats: list });
      renderCheatsModalList();
      showToast("Added & applied cheat code");
    });
  }

  const arcadeKeybindsBtn = document.getElementById("arcade-keybinds-btn");
  if (arcadeKeybindsBtn) arcadeKeybindsBtn.addEventListener("click", openKeybindsModal);
  const arcadeSaveBtn = document.getElementById("arcade-save-btn");
  if (arcadeSaveBtn) {
    arcadeSaveBtn.addEventListener("click", () => {
      const slot = Number((arcadeSlotSelect && arcadeSlotSelect.value) || 0);
      postToArcadeFrame({ type: "lootstream_save_state", slot });
    });
  }
  const arcadeLoadBtn = document.getElementById("arcade-load-btn");
  if (arcadeLoadBtn) {
    arcadeLoadBtn.addEventListener("click", () => {
      if (!state.activeGame) return;
      const slot = Number((arcadeSlotSelect && arcadeSlotSelect.value) || 0);
      const slotKey = "lootstream_save_" + state.activeGame.id + "_s" + slot;
      const saved = localStorage.getItem(slotKey) || (slot === 0 ? localStorage.getItem("lootstream_save_" + state.activeGame.id) : null);
      if (!saved) {
        showToast(`No saved state in Slot ${slot + 1} yet`);
        return;
      }
      postToArcadeFrame({ type: "lootstream_load_state", slot, data: saved });
    });
  }
  const arcadeResetBtn = document.getElementById("arcade-reset-btn");
  if (arcadeResetBtn) {
    arcadeResetBtn.addEventListener("click", () => {
      postToArcadeFrame({ type: "lootstream_reset" });
      showToast("Resetting ROM...");
    });
  }
  if (arcadeMuteBtn) {
    arcadeMuteBtn.addEventListener("click", () => {
      state.arcadeMuted = !state.arcadeMuted;
      arcadeMuteBtn.textContent = state.arcadeMuted ? "Unmute" : "Mute";
      postToArcadeFrame({ type: "lootstream_mute", muted: state.arcadeMuted });
    });
  }
  const arcadeFsBtn = document.getElementById("arcade-fullscreen-btn");
  if (arcadeFsBtn && arcadeStage) {
    arcadeFsBtn.addEventListener("click", () => {
      if (document.fullscreenElement) {
        document.exitFullscreen().catch(() => {});
      } else {
        arcadeStage.requestFullscreen().catch(() => {});
      }
    });
  }
  const arcadeCloseBtn = document.getElementById("arcade-close-btn");
  if (arcadeCloseBtn) arcadeCloseBtn.addEventListener("click", closeArcadeEmulator);

  const kbCloseBtn = document.getElementById("keybinds-modal-close");
  if (kbCloseBtn) kbCloseBtn.addEventListener("click", closeKeybindsModal);
  const kbDoneBtn = document.getElementById("keybinds-done-btn");
  if (kbDoneBtn) kbDoneBtn.addEventListener("click", closeKeybindsModal);
  if (keybindsModal) {
    keybindsModal.addEventListener("click", (e) => {
      if (e.target === keybindsModal) closeKeybindsModal();
    });
  }
  const kbPresetArrows = document.getElementById("kb-preset-arrows");
  if (kbPresetArrows) {
    kbPresetArrows.addEventListener("click", () => {
      saveArcadeKeybinds({ ...DEFAULT_KEYBINDS });
      renderKeybindsGrid();
      showToast("Applied Arrows + Z/X preset");
    });
  }
  const kbPresetWasd = document.getElementById("kb-preset-wasd");
  if (kbPresetWasd) {
    kbPresetWasd.addEventListener("click", () => {
      saveArcadeKeybinds({ ...WASD_KEYBINDS });
      renderKeybindsGrid();
      showToast("Applied WASD + J/K/U/I preset");
    });
  }
  const kbResetDefault = document.getElementById("kb-reset-default");
  if (kbResetDefault) {
    kbResetDefault.addEventListener("click", () => {
      saveArcadeKeybinds({ ...DEFAULT_KEYBINDS });
      renderKeybindsGrid();
      showToast("Reset keyboard binds to defaults");
    });
  }

  if (btnDvrHdrPill) {
    btnDvrHdrPill.addEventListener("click", () => {
      state.dvrTab = "recordings";
      switchView("dvr");
    });
  }

  if (btnUnifiedHdrPill) {
    btnUnifiedHdrPill.addEventListener("click", () => {
      switchView("host");
      setTimeout(() => {
        const card = document.getElementById("unified-peers-card");
        if (card && typeof card.scrollIntoView === "function") {
          card.scrollIntoView({ behavior: "smooth", block: "center" });
        }
      }, 60);
    });
  }

  if (btnOptHdrPill) {
    btnOptHdrPill.addEventListener("click", () => {
      switchView("settings");
      setTimeout(() => {
        const box = document.getElementById("idle-opt-live-box");
        if (box && typeof box.scrollIntoView === "function") {
          box.scrollIntoView({ behavior: "smooth", block: "center" });
        }
      }, 60);
    });
  }

  // ===========================================================================
  // 2-Player NES / SNES Multiplayer (Host Room, Join Room, Guest P2 Player)
  // ===========================================================================
  const arcade2pBtn = document.getElementById("arcade-2p-btn");
  const netplayHostModal = document.getElementById("netplay-host-modal");
  const netplayHostClose = document.getElementById("netplay-host-close");
  const netplayHostDone = document.getElementById("netplay-host-done-btn");
  const netplayHostIdle = document.getElementById("netplay-host-idle");
  const netplayHostActive = document.getElementById("netplay-host-active");
  const netplayCreateBtn = document.getElementById("netplay-create-room-btn");
  const netplayRoomCodeDisplay = document.getElementById("netplay-room-code-display");
  const netplayGuestStatus = document.getElementById("netplay-guest-status");
  const netplayShareUrlEl = document.getElementById("netplay-share-url");
  const netplayCopyCodeBtn = document.getElementById("netplay-copy-code-btn");
  const netplayCopyLinkBtn = document.getElementById("netplay-copy-link-btn");
  const netplayCloseRoomBtn = document.getElementById("netplay-close-room-btn");
  const netplayP2KbToggle = document.getElementById("netplay-p2-kb-toggle");
  const netplayLocalPadsInfo = document.getElementById("netplay-local-pads-info");

  const netplayJoinModal = document.getElementById("netplay-join-modal");
  const netplayJoinClose = document.getElementById("netplay-join-close");
  const netplayJoinCodeInput = document.getElementById("netplay-join-code-input");
  const netplayJoinNameInput = document.getElementById("netplay-join-name-input");
  const netplayJoinSubmitBtn = document.getElementById("netplay-join-submit-btn");
  const netplayJoinRefreshBtn = document.getElementById("netplay-join-refresh-btn");
  const netplayOpenRoomsList = document.getElementById("netplay-open-rooms-list");

  const netplayGuestModal = document.getElementById("netplay-guest-modal");
  const netplayGuestSysBadge = document.getElementById("netplay-guest-sys-badge");
  const netplayGuestTitle = document.getElementById("netplay-guest-title");
  const netplayGuestRoomPill = document.getElementById("netplay-guest-room-pill");
  const netplayGuestLeaveBtn = document.getElementById("netplay-guest-leave-btn");
  const netplayGuestScreen = document.getElementById("netplay-guest-screen");
  const netplayGuestWaiting = document.getElementById("netplay-guest-waiting");
  const netplayGuestLiveStatus = document.getElementById("netplay-guest-live-status");

  const netplayState = {
    hostRoom: null,
    hostToken: "",
    hostInputSeq: 0,
    hostFrameTimer: null,
    hostPollTimer: null,
    hostUploading: false,
    hostGuestJoinedNotified: false,
    guestRoom: null,
    guestToken: "",
    guestFrameSeq: 0,
    guestFrameLoopActive: false,
    guestHeartbeatTimer: null,
    guestGamepadRaf: 0,
    guestPressed: {},
    guestGpPrev: {},
  };

  function updateNetplayHostUi() {
    const active = !!netplayState.hostRoom;
    if (netplayHostIdle) netplayHostIdle.classList.toggle("hidden", active);
    if (netplayHostActive) netplayHostActive.classList.toggle("hidden", !active);
    if (arcade2pBtn) arcade2pBtn.classList.toggle("toggle-active", active || !!(netplayP2KbToggle && netplayP2KbToggle.checked));
    if (active && netplayState.hostRoom) {
      const code = netplayState.hostRoom.roomCode || "";
      if (netplayRoomCodeDisplay) {
        netplayRoomCodeDisplay.textContent = code.length === 6 ? `${code.slice(0, 3)}-${code.slice(3)}` : code;
      }
      const shareBase = (state.server && (state.server.lanUrl || state.server.tailscaleUrl)) || window.location.origin;
      const shareUrl = `${String(shareBase).replace(/\/+$/, "")}/?join2p=${encodeURIComponent(code)}`;
      if (netplayShareUrlEl) netplayShareUrlEl.textContent = shareUrl;
    }
    if (netplayLocalPadsInfo && navigator.getGamepads) {
      const pads = Array.from(navigator.getGamepads()).filter((p) => p && p.connected);
      if (pads.length >= 2) {
        netplayLocalPadsInfo.textContent = `2 Controllers Ready: P1 = ${pads[0].id.slice(0, 28)} · P2 = ${pads[1].id.slice(0, 28)}`;
      } else if (pads.length === 1) {
        netplayLocalPadsInfo.textContent = `1 Controller Connected (P1: ${pads[0].id.slice(0, 32)}). Plug in a 2nd controller for instant local P2!`;
      } else {
        netplayLocalPadsInfo.textContent = "Plug in 2 USB/Bluetooth controllers: Controller #1 plays Player 1 and Controller #2 plays Player 2.";
      }
    }
  }

  function openNetplayHostModal() {
    if (!state.activeGame) return;
    updateNetplayHostUi();
    if (netplayHostModal) netplayHostModal.classList.remove("hidden");
  }

  function closeNetplayHostModal() {
    if (netplayHostModal) netplayHostModal.classList.add("hidden");
  }

  function applyNetplayInputEventsToEmulator(events) {
    if (!Array.isArray(events) || !events.length) return;
    for (const ev of events) {
      if (Number(ev.seq || 0) > netplayState.hostInputSeq) {
        netplayState.hostInputSeq = Number(ev.seq || 0);
      }
      postToArcadeFrame({
        type: "lootstream_sim_input",
        player: Number(ev.player === 1 ? 1 : 0),
        btn: Number(ev.btn),
        down: !!ev.down,
      });
    }
  }

  function handleCapturedNetplayHostFrame(dataUrl) {
    if (!netplayState.hostRoom || !netplayState.hostToken || netplayState.hostUploading) return;
    netplayState.hostUploading = true;
    fetch("/api/arcade/netplay/frame", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        roomCode: netplayState.hostRoom.roomCode,
        token: netplayState.hostToken,
        frameBase64: dataUrl,
        sinceSeq: netplayState.hostInputSeq,
      }),
    })
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (!data || !data.ok) return;
        updateHostGuestBadge(data.hasGuest, data.guestName);
        applyNetplayInputEventsToEmulator(data.events);
      })
      .catch(() => {})
      .finally(() => {
        netplayState.hostUploading = false;
      });
  }

  function updateHostGuestBadge(hasGuest, guestName) {
    if (hasGuest && !netplayState.hostGuestJoinedNotified) {
      netplayState.hostGuestJoinedNotified = true;
      showToast(`Player 2 Joined: ${guestName || "Player 2"}`);
    } else if (!hasGuest) {
      netplayState.hostGuestJoinedNotified = false;
    }
    if (netplayGuestStatus) {
      netplayGuestStatus.textContent = hasGuest
        ? `Player 2 Connected: ${guestName || "Player 2"}`
        : "Waiting for Player 2 to join...";
    }
    if (arcadeStatusText && netplayState.hostRoom) {
      arcadeStatusText.textContent = hasGuest
        ? `2P Live · Room ${netplayState.hostRoom.roomCode} · P2: ${guestName || "Player 2"}`
        : `2P Room ${netplayState.hostRoom.roomCode} Open · Waiting for Player 2...`;
    }
  }

  async function startWebNetplayHostRoom() {
    if (!state.activeGame) return;
    try {
      const resp = await fetch("/api/arcade/netplay/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          itemId: state.activeGame.id || "",
          title: state.activeGame.title || "Retro Game",
          system: state.arcadeSys || "nes",
          coreId: state.arcadeCoreId || "",
          hostName: (state.server && state.server.serverName) || "PC Host (P1)",
        }),
      });
      const data = await resp.json();
      if (!resp.ok || !data.ok || !data.room) {
        showToast(data.error || "Could not create 2P room");
        return;
      }
      netplayState.hostRoom = data.room;
      netplayState.hostToken = data.hostToken;
      netplayState.hostInputSeq = 0;
      netplayState.hostGuestJoinedNotified = false;
      updateNetplayHostUi();
      showToast(`2P Room ${data.room.roomCode} Ready!`);

      clearInterval(netplayState.hostFrameTimer);
      netplayState.hostFrameTimer = setInterval(() => {
        if (!netplayState.hostRoom || !state.arcadeStarted) return;
        postToArcadeFrame({ type: "lootstream_capture_frame", maxWidth: 320, quality: 0.62 });
      }, 65);

      clearInterval(netplayState.hostPollTimer);
      netplayState.hostPollTimer = setInterval(() => {
        if (!netplayState.hostRoom || !netplayState.hostToken) return;
        const url = `/api/arcade/netplay/poll?room=${encodeURIComponent(netplayState.hostRoom.roomCode)}&roomToken=${encodeURIComponent(netplayState.hostToken)}&since=${netplayState.hostInputSeq}`;
        fetch(url)
          .then((r) => (r.ok ? r.json() : null))
          .then((d) => {
            if (!d || !d.ok) return;
            updateHostGuestBadge(d.hasGuest, d.guestName);
            applyNetplayInputEventsToEmulator(d.events);
          })
          .catch(() => {});
      }, 42);
    } catch (err) {
      showToast("Failed to host 2P room");
    }
  }

  function stopWebNetplayHostRoom() {
    clearInterval(netplayState.hostFrameTimer);
    clearInterval(netplayState.hostPollTimer);
    netplayState.hostFrameTimer = null;
    netplayState.hostPollTimer = null;
    netplayState.hostUploading = false;
    if (netplayState.hostRoom && netplayState.hostToken) {
      const code = netplayState.hostRoom.roomCode;
      const tok = netplayState.hostToken;
      fetch("/api/arcade/netplay/leave", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ roomCode: code, token: tok }),
      }).catch(() => {});
    }
    netplayState.hostRoom = null;
    netplayState.hostToken = "";
    netplayState.hostInputSeq = 0;
    netplayState.hostGuestJoinedNotified = false;
    updateNetplayHostUi();
  }

  async function refreshOpenNetplayRooms() {
    if (!netplayOpenRoomsList) return;
    netplayOpenRoomsList.innerHTML = `<div style="font-size:12px;color:var(--text-sec);">Checking active rooms...</div>`;
    try {
      const r = await fetch("/api/arcade/netplay/rooms");
      const data = await r.json();
      const rooms = (data && data.rooms) || [];
      if (!rooms.length) {
        netplayOpenRoomsList.innerHTML = `<div style="font-size:12px;color:var(--text-sec);">No open 2-Player rooms right now. Launch an NES or SNES game and click <strong>2P Co-Op</strong> to host one.</div>`;
        return;
      }
      netplayOpenRoomsList.innerHTML = rooms
        .map((rm) => `
          <div class="netplay-room-row">
            <div>
              <div style="font-weight:800;font-size:13px;color:var(--text);">
                <span class="arcade-sys-badge ${rm.system === "snes" ? "snes" : "nes"}">${escapeHtml((rm.system || "nes").toUpperCase())}</span>
                ${escapeHtml(rm.title || "Retro Game")}
              </div>
              <div style="font-size:11px;color:var(--text-sec);margin-top:3px;">
                Code: <strong>${escapeHtml(rm.roomCode)}</strong> · Host: ${escapeHtml(rm.hostName || "Player 1")} · ${rm.playerCount || 1}/2 Players
              </div>
            </div>
            <button class="btn-primary btn-pill btn-sm" data-join-code="${escapeHtml(rm.roomCode)}">Join P2</button>
          </div>
        `)
        .join("");
      netplayOpenRoomsList.querySelectorAll("[data-join-code]").forEach((btn) => {
        btn.addEventListener("click", () => joinWebNetplayRoom(btn.getAttribute("data-join-code")));
      });
    } catch (_) {
      netplayOpenRoomsList.innerHTML = `<div style="font-size:12px;color:#f87171;">Could not load active rooms.</div>`;
    }
  }

  function openNetplayJoinModal(prefillCode) {
    if (netplayJoinCodeInput && prefillCode) {
      netplayJoinCodeInput.value = String(prefillCode).toUpperCase();
    }
    if (netplayJoinModal) netplayJoinModal.classList.remove("hidden");
    refreshOpenNetplayRooms();
  }

  function closeNetplayJoinModal() {
    if (netplayJoinModal) netplayJoinModal.classList.add("hidden");
  }

  function sendGuestNetplayEvents(events) {
    if (!netplayState.guestRoom || !netplayState.guestToken || !events.length) return;
    fetch("/api/arcade/netplay/input", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        roomCode: netplayState.guestRoom.roomCode,
        token: netplayState.guestToken,
        events,
      }),
      keepalive: true,
    }).catch(() => {});
  }

  function setGuestNetplayBtn(btnId, down) {
    if (!!netplayState.guestPressed[btnId] === !!down) return;
    netplayState.guestPressed[btnId] = !!down;
    sendGuestNetplayEvents([{ btn: btnId, down: !!down, player: 1 }]);
  }

  async function guestFrameFetchLoop() {
    while (netplayState.guestFrameLoopActive && netplayState.guestRoom) {
      try {
        const url = `/api/arcade/netplay/frame?room=${encodeURIComponent(netplayState.guestRoom.roomCode)}&since=${netplayState.guestFrameSeq}`;
        const resp = await fetch(url, { cache: "no-store" });
        if (resp.status === 200) {
          const seqHdr = Number(resp.headers.get("X-Frame-Seq") || "0");
          if (seqHdr > netplayState.guestFrameSeq) netplayState.guestFrameSeq = seqHdr;
          const blob = await resp.blob();
          const objUrl = URL.createObjectURL(blob);
          if (netplayGuestScreen) {
            const old = netplayGuestScreen.dataset.blobUrl;
            netplayGuestScreen.src = objUrl;
            netplayGuestScreen.dataset.blobUrl = objUrl;
            if (old) URL.revokeObjectURL(old);
          }
          if (netplayGuestWaiting) netplayGuestWaiting.classList.add("hidden");
          if (netplayGuestLiveStatus) netplayGuestLiveStatus.textContent = `Live 2P Stream · Frame #${netplayState.guestFrameSeq}`;
          await new Promise((r) => setTimeout(r, 40));
        } else if (resp.status === 404) {
          if (netplayGuestLiveStatus) netplayGuestLiveStatus.textContent = "Host closed the 2P room";
          showToast("Player 1 closed the 2P room");
          break;
        } else {
          await new Promise((r) => setTimeout(r, 65));
        }
      } catch (_) {
        await new Promise((r) => setTimeout(r, 150));
      }
    }
  }

  function pollGuestWebGamepad() {
    if (!netplayState.guestRoom) return;
    try {
      const pads = navigator.getGamepads ? navigator.getGamepads() : [];
      let pad = null;
      for (let i = 0; i < pads.length; i++) {
        if (pads[i] && pads[i].connected) { pad = pads[i]; break; }
      }
      if (pad) {
        const b = pad.buttons || [];
        const ax = pad.axes || [];
        const st = {
          0: !!(b[0] && b[0].pressed),
          8: !!(b[1] && b[1].pressed),
          1: !!(b[2] && b[2].pressed),
          9: !!(b[3] && b[3].pressed),
          10: !!(b[4] && b[4].pressed),
          11: !!(b[5] && b[5].pressed),
          2: !!(b[8] && b[8].pressed),
          3: !!(b[9] && b[9].pressed),
          4: !!(b[12] && b[12].pressed) || (ax[1] || 0) < -0.45,
          5: !!(b[13] && b[13].pressed) || (ax[1] || 0) > 0.45,
          6: !!(b[14] && b[14].pressed) || (ax[0] || 0) < -0.45,
          7: !!(b[15] && b[15].pressed) || (ax[0] || 0) > 0.45,
        };
        const evs = [];
        Object.keys(st).forEach((k) => {
          const id = Number(k);
          if (!!netplayState.guestGpPrev[id] !== st[id]) {
            netplayState.guestGpPrev[id] = st[id];
            evs.push({ btn: id, down: st[id], player: 1 });
          }
        });
        if (evs.length) sendGuestNetplayEvents(evs);
      }
    } catch (_) {}
    netplayState.guestGamepadRaf = requestAnimationFrame(pollGuestWebGamepad);
  }

  async function joinWebNetplayRoom(rawCode) {
    const code = String(rawCode || (netplayJoinCodeInput && netplayJoinCodeInput.value) || "").trim().toUpperCase();
    const guestName = String((netplayJoinNameInput && netplayJoinNameInput.value) || "Player 2").trim() || "Player 2";
    if (!code) {
      showToast("Enter a 6-character Room Code");
      return;
    }
    try {
      const resp = await fetch("/api/arcade/netplay/join", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ roomCode: code, guestName }),
      });
      const data = await resp.json();
      if (!resp.ok || !data.ok || !data.room) {
        showToast(data.error || "Could not join room");
        return;
      }
      closeNetplayJoinModal();
      netplayState.guestRoom = data.room;
      netplayState.guestToken = data.guestToken;
      netplayState.guestFrameSeq = 0;
      netplayState.guestPressed = {};
      netplayState.guestGpPrev = {};
      netplayState.guestFrameLoopActive = true;

      if (netplayGuestSysBadge) {
        const isSnes = data.room.system === "snes";
        netplayGuestSysBadge.textContent = isSnes ? "SNES" : "NES";
        netplayGuestSysBadge.className = "arcade-sys-badge " + (isSnes ? "snes" : "nes");
      }
      if (netplayGuestTitle) netplayGuestTitle.textContent = data.room.title || "Retro Game";
      if (netplayGuestRoomPill) netplayGuestRoomPill.textContent = `Room ${data.room.roomCode}`;
      if (netplayGuestWaiting) netplayGuestWaiting.classList.remove("hidden");
      if (netplayGuestLiveStatus) netplayGuestLiveStatus.textContent = `Joined ${data.room.hostName || "Player 1"} as Player 2`;
      if (netplayGuestModal) netplayGuestModal.classList.remove("hidden");

      guestFrameFetchLoop();
      clearInterval(netplayState.guestHeartbeatTimer);
      netplayState.guestHeartbeatTimer = setInterval(() => {
        if (!netplayState.guestRoom || !netplayState.guestToken) return;
        fetch(`/api/arcade/netplay/poll?room=${encodeURIComponent(netplayState.guestRoom.roomCode)}&roomToken=${encodeURIComponent(netplayState.guestToken)}&since=0`).catch(() => {});
      }, 3500);
      cancelAnimationFrame(netplayState.guestGamepadRaf);
      netplayState.guestGamepadRaf = requestAnimationFrame(pollGuestWebGamepad);
      showToast(`Joined Room ${data.room.roomCode} as Player 2!`);
    } catch (_) {
      showToast("Failed to join 2P room");
    }
  }

  function closeNetplayGuestModal() {
    netplayState.guestFrameLoopActive = false;
    clearInterval(netplayState.guestHeartbeatTimer);
    cancelAnimationFrame(netplayState.guestGamepadRaf);
    if (netplayState.guestRoom && netplayState.guestToken) {
      fetch("/api/arcade/netplay/leave", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          roomCode: netplayState.guestRoom.roomCode,
          token: netplayState.guestToken,
        }),
      }).catch(() => {});
    }
    netplayState.guestRoom = null;
    netplayState.guestToken = "";
    netplayState.guestPressed = {};
    if (netplayGuestModal) netplayGuestModal.classList.add("hidden");
  }

  const GUEST_KB_MAP = {
    ArrowUp: 4, KeyW: 4,
    ArrowDown: 5, KeyS: 5,
    ArrowLeft: 6, KeyA: 6,
    ArrowRight: 7, KeyD: 7,
    KeyZ: 8, KeyK: 8,
    KeyX: 0, KeyJ: 0,
    KeyC: 9, KeyI: 9,
    KeyV: 1, KeyU: 1,
    KeyQ: 10, KeyE: 11,
    Enter: 3, ShiftRight: 2, ShiftLeft: 2, Space: 2,
  };
  window.addEventListener("keydown", (e) => {
    if (!netplayState.guestRoom) return;
    const id = GUEST_KB_MAP[e.code];
    if (id === undefined) return;
    e.preventDefault();
    if (!e.repeat) setGuestNetplayBtn(id, true);
  });
  window.addEventListener("keyup", (e) => {
    if (!netplayState.guestRoom) return;
    const id = GUEST_KB_MAP[e.code];
    if (id === undefined) return;
    e.preventDefault();
    setGuestNetplayBtn(id, false);
  });

  document.querySelectorAll("[data-np-btn]").forEach((el) => {
    const id = Number(el.getAttribute("data-np-btn"));
    const downFn = (e) => { e.preventDefault(); el.classList.add("pressed"); setGuestNetplayBtn(id, true); };
    const upFn = (e) => { e.preventDefault(); el.classList.remove("pressed"); setGuestNetplayBtn(id, false); };
    el.addEventListener("pointerdown", downFn);
    el.addEventListener("pointerup", upFn);
    el.addEventListener("pointercancel", upFn);
    el.addEventListener("pointerleave", upFn);
  });

  if (arcade2pBtn) arcade2pBtn.addEventListener("click", openNetplayHostModal);
  if (netplayHostClose) netplayHostClose.addEventListener("click", closeNetplayHostModal);
  if (netplayHostDone) netplayHostDone.addEventListener("click", closeNetplayHostModal);
  if (netplayCreateBtn) netplayCreateBtn.addEventListener("click", startWebNetplayHostRoom);
  if (netplayCloseRoomBtn) netplayCloseRoomBtn.addEventListener("click", stopWebNetplayHostRoom);
  if (netplayCopyCodeBtn) {
    netplayCopyCodeBtn.addEventListener("click", () => {
      if (netplayState.hostRoom && navigator.clipboard) {
        navigator.clipboard.writeText(netplayState.hostRoom.roomCode).then(() => showToast("Copied 2P Room Code!"));
      }
    });
  }
  if (netplayCopyLinkBtn) {
    netplayCopyLinkBtn.addEventListener("click", () => {
      const txt = netplayShareUrlEl ? netplayShareUrlEl.textContent : "";
      if (txt && navigator.clipboard) {
        navigator.clipboard.writeText(txt).then(() => showToast("Copied 2P Join Link!"));
      }
    });
  }
  if (netplayP2KbToggle) {
    netplayP2KbToggle.addEventListener("change", () => {
      postToArcadeFrame({ type: "lootstream_set_p2_keyboard", enabled: !!netplayP2KbToggle.checked });
      updateNetplayHostUi();
      showToast(netplayP2KbToggle.checked ? "Split Keyboard Player 2 Enabled (IJKL + O/U/P/Y)" : "Split Keyboard Player 2 Disabled");
    });
  }
  if (netplayJoinClose) netplayJoinClose.addEventListener("click", closeNetplayJoinModal);
  if (netplayJoinRefreshBtn) netplayJoinRefreshBtn.addEventListener("click", refreshOpenNetplayRooms);
  if (netplayJoinSubmitBtn) netplayJoinSubmitBtn.addEventListener("click", () => joinWebNetplayRoom(""));
  if (netplayGuestLeaveBtn) netplayGuestLeaveBtn.addEventListener("click", closeNetplayGuestModal);

  window.addEventListener("hashchange", handleHashAutoPlay);
  refreshState().then(() => {
    startIdleOptPolling();
    try {
      const params = new URLSearchParams(window.location.search || "");
      const joinCode = (params.get("join2p") || "").trim();
      if (joinCode) {
        openNetplayJoinModal(joinCode);
      }
    } catch (_) {}
  });
  setTimeout(async () => {
    const res = await pollStartupUpdateStatus();
    if (!res || res.status === "checking" || res.status === "idle") {
      setTimeout(pollStartupUpdateStatus, 3500);
    }
  }, 2600);
})();
