(() => {
  "use strict";

  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));

  const loginView = $("#login-view");
  const loginForm = $("#login-form");
  const registerForm = $("#register-form");
  const appShell = $("#app-shell");
  const view = $("#view");
  const modalRoot = $("#modal-root");
  const toastRoot = $("#toast-root");
  const navList = $("#nav-list");
  const topbarActions = $("#topbar-actions");
  const pageKicker = $("#page-kicker");
  const pageHeading = $("#page-heading");

  const state = {
    user: null,
    routeVersion: 0,
    countdownTimer: null,
    browseDate: dateKey(addDays(new Date(), 1)),
    selectedCinemaId: null,
    seatContext: null,
    selectedSeats: new Map(),
    lockRequestId: null,
    adminCinemaId: null,
    adminScheduleDate: dateKey(addDays(new Date(), 1)),
    adminOrderPage: 1,
    adminOrderFilter: { status: "", memberId: "", keyword: "" },
    adminRefundPage: 1,
    adminRefundFilter: { status: "", keyword: "" },
    change: null
  };

  class ApiError extends Error {
    constructor(message, code = 0, status = 0) {
      super(message);
      this.name = "ApiError";
      this.code = code;
      this.status = status;
    }
  }

  async function api(path, options = {}) {
    const init = {
      method: options.method || "GET",
      credentials: "same-origin",
      headers: { Accept: "application/json", ...(options.headers || {}) }
    };
    if (options.body !== undefined) {
      if (options.body instanceof FormData) {
        init.body = options.body;
      } else {
        init.headers["Content-Type"] = "application/json";
        init.body = JSON.stringify(options.body);
      }
    }
    const response = await fetch(path, init);
    const text = await response.text();
    let payload = null;
    if (text) {
      try {
        payload = JSON.parse(text);
      } catch {
        throw new ApiError("服务返回了无法解析的响应", 0, response.status);
      }
    }
    if (!response.ok) {
      throw new ApiError(payload?.msg || `请求失败（HTTP ${response.status}）`, payload?.code || response.status, response.status);
    }
    if (!payload || typeof payload.code !== "number") {
      throw new ApiError("服务响应格式不正确", 0, response.status);
    }
    if (payload.code !== 0) {
      throw new ApiError(payload.msg || "操作失败", payload.code, response.status);
    }
    return payload.data;
  }

  function icon(name) {
    return `<svg class="icon" aria-hidden="true"><use href="#i-${name}"></use></svg>`;
  }

  function escapeHtml(value) {
    return String(value ?? "")
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;")
      .replaceAll("'", "&#039;");
  }

  function pad(value) {
    return String(value).padStart(2, "0");
  }

  function dateKey(date) {
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
  }

  function addDays(date, days) {
    const copy = new Date(date);
    copy.setHours(12, 0, 0, 0);
    copy.setDate(copy.getDate() + days);
    return copy;
  }

  function parseDate(value) {
    if (!value) return null;
    return new Date(String(value).replace(" ", "T"));
  }

  function formatDate(value) {
    if (!value) return "-";
    const date = typeof value === "string" && /^\d{4}-\d{2}-\d{2}$/.test(value)
      ? new Date(`${value}T12:00:00`)
      : parseDate(value);
    if (!date || Number.isNaN(date.getTime())) return String(value);
    return new Intl.DateTimeFormat("zh-CN", {
      month: "2-digit",
      day: "2-digit"
    }).format(date);
  }

  function formatDateTime(value) {
    const date = parseDate(value);
    if (!date || Number.isNaN(date.getTime())) return value || "-";
    return new Intl.DateTimeFormat("zh-CN", {
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false
    }).format(date);
  }

  function formatTime(value) {
    const date = parseDate(value);
    if (!date || Number.isNaN(date.getTime())) return "-";
    return `${pad(date.getHours())}:${pad(date.getMinutes())}`;
  }

  function dayLabel(value) {
    const date = value instanceof Date ? value : new Date(`${value}T12:00:00`);
    const today = new Date();
    const tomorrow = addDays(today, 1);
    if (dateKey(date) === dateKey(today)) return "今天";
    if (dateKey(date) === dateKey(tomorrow)) return "明天";
    return new Intl.DateTimeFormat("zh-CN", { weekday: "short" }).format(date);
  }

  function money(value) {
    const amount = Number(value ?? 0);
    return `¥${amount.toFixed(2)}`;
  }

  function formatScreenSize(hall, fallback = "尺寸待配置") {
    const width = Number(hall?.screenWidthMeters);
    const height = Number(hall?.screenHeightMeters);
    if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
      return fallback;
    }
    return `${width.toFixed(1)} × ${height.toFixed(1)} m`;
  }

  function screenStageStyle(hall) {
    const width = Number(hall?.screenWidthMeters);
    const height = Number(hall?.screenHeightMeters);
    if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
      return "";
    }
    const visualWidth = Math.min(92, Math.max(58, 48 + (width / 40) * 44));
    const visualRatio = Math.min(0.7, Math.max(0.22, height / width));
    return `style="--screen-width:${visualWidth.toFixed(1)}%;--screen-ratio:${visualRatio.toFixed(3)}"`;
  }

  function durationLabel(value) {
    const minutes = Number(value);
    if (!Number.isFinite(minutes) || minutes <= 0) return "片长待定";
    const hours = Math.floor(minutes / 60);
    const rest = minutes % 60;
    if (!hours) return `${minutes} 分钟`;
    return rest ? `${hours} 小时 ${rest} 分钟` : `${hours} 小时`;
  }

  function randomId(prefix = "req") {
    if (globalThis.crypto?.randomUUID) {
      return `${prefix}-${globalThis.crypto.randomUUID()}`;
    }
    return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2)}`;
  }

  function setPage(kicker, heading, actions = "") {
    pageKicker.textContent = kicker;
    pageHeading.textContent = heading;
    topbarActions.innerHTML = actions;
  }

  function setBusy(button, busy, busyText = "处理中…") {
    if (!button) return;
    if (busy) {
      button.dataset.originalHtml = button.innerHTML;
      button.disabled = true;
      button.innerHTML = `${icon("refresh")}${busyText}`;
    } else {
      button.disabled = false;
      if (button.dataset.originalHtml) {
        button.innerHTML = button.dataset.originalHtml;
        delete button.dataset.originalHtml;
      }
    }
  }

  function showToast(message, tone = "info") {
    const node = document.createElement("div");
    node.className = `toast ${tone === "success" ? "success" : tone === "error" ? "error" : ""}`;
    node.innerHTML = `${icon(tone === "error" ? "alert" : tone === "success" ? "check" : "film")}<span>${escapeHtml(message)}</span>`;
    toastRoot.appendChild(node);
    window.setTimeout(() => node.remove(), 4200);
  }

  function loadingHtml(label = "正在载入…") {
    return `<div class="loading-state"><span class="spinner"></span><span>${escapeHtml(label)}</span></div>`;
  }

  function errorHtml(message) {
    return `<div class="error-panel">${icon("alert")}<strong>页面载入失败</strong><p>${escapeHtml(message)}</p></div>`;
  }

  function emptyHtml(title, detail, iconName = "film") {
    return `<div class="empty-state">${icon(iconName)}<strong>${escapeHtml(title)}</strong><p>${escapeHtml(detail)}</p></div>`;
  }

  function renderLoading(label) {
    view.innerHTML = loadingHtml(label);
  }

  function closeModal() {
    modalRoot.hidden = true;
    modalRoot.innerHTML = "";
    state.change = null;
  }

  function openModal({ title, subtitle = "", body = "", actions = "", wide = false }) {
    modalRoot.hidden = false;
    modalRoot.innerHTML = `
      <div class="modal-backdrop" data-action="close-modal"></div>
      <section class="modal ${wide ? "modal-wide" : ""}" role="dialog" aria-modal="true" aria-label="${escapeHtml(title)}">
        <header class="modal-head">
          <div><h2>${escapeHtml(title)}</h2>${subtitle ? `<p>${escapeHtml(subtitle)}</p>` : ""}</div>
          <button class="icon-btn" type="button" data-action="close-modal" title="关闭" aria-label="关闭">${icon("x")}</button>
        </header>
        <div class="modal-body">${body}</div>
        ${actions ? `<footer class="modal-foot">${actions}</footer>` : ""}
      </section>`;
    const focusTarget = $("input, select, textarea, button", $(".modal", modalRoot));
    focusTarget?.focus();
  }

  function statusInfo(status) {
    const values = {
      10: ["待支付", "pending"],
      20: ["已支付", "success"],
      30: ["已出票", "success"],
      40: ["已观影", "neutral"],
      50: ["退票中", "warning"],
      60: ["已退票", "neutral"],
      70: ["已改签", "neutral"],
      90: ["已取消", "danger"]
    };
    return values[status] || ["未知状态", "neutral"];
  }

  function statusBadge(status, label) {
    const info = statusInfo(status);
    return `<span class="status ${info[1]}">${escapeHtml(label || info[0])}</span>`;
  }

  function refundStatusInfo(status) {
    return {
      0: ["申请中", "warning"],
      1: ["退款成功", "success"],
      2: ["退款失败", "danger"]
    }[status] || ["未知", "neutral"];
  }

  function posterFor(movie) {
    if (movie?.posterUrl) return movie.posterUrl;
    const fallback = [
      "/assets/posters/wandering-earth-2.jpg",
      "/assets/posters/lost-in-the-stars.jpg",
      "/assets/posters/changan.jpg"
    ];
    return fallback[Math.abs(Number(movie?.id || 0)) % fallback.length];
  }

  function actorText(movie) {
    return [movie?.director ? `导演 ${movie.director}` : "", movie?.actors || ""].filter(Boolean).join(" · ") || "影片信息待补充";
  }

  function ratingText(movie) {
    return movie?.rating == null ? "暂无评分" : `${Number(movie.rating).toFixed(1)} / 10`;
  }

  function posterPreviewHtml(posterUrl, movieName = "") {
    if (!posterUrl) {
      return `<div class="poster-placeholder">${icon("film")}<span>暂无海报</span></div>`;
    }
    return `<img src="${escapeHtml(posterUrl)}" alt="${escapeHtml(movieName || "影片")}海报">`;
  }

  function updateMoviePosterPreview(posterUrl, movieName = "") {
    const preview = $("#movie-poster-preview");
    const input = $("#movie-poster-url");
    const removeButton = $("#remove-movie-poster");
    if (!preview || !input) return;
    input.value = posterUrl || "";
    preview.innerHTML = posterPreviewHtml(posterUrl, movieName);
    if (removeButton) removeButton.hidden = !posterUrl;
  }

  function sessionHallName(session, halls) {
    return halls.find((hall) => Number(hall.id) === Number(session.hallId))?.name || `影厅 ${session.hallId}`;
  }

  function userNav() {
    return [
      ["#/browse", "选片购票", "film"],
      ["#/orders", "我的订单", "ticket"]
    ];
  }

  function adminNav() {
    return [
      ["#/admin/dashboard", "运营总览", "dashboard"],
      ["#/admin/movies", "影片管理", "movie"],
      ["#/admin/venues", "影院影厅", "building"],
      ["#/admin/schedules", "排片管理", "calendar"],
      ["#/admin/orders", "订单中心", "bag"],
      ["#/admin/refunds", "退款记录", "refund"],
      ["#/admin/reconcile", "对账运维", "shield"]
    ];
  }

  function renderNav() {
    const links = state.user?.role === "ADMIN" ? adminNav() : userNav();
    navList.innerHTML = links.map(([href, label, iconName]) =>
      `<a class="nav-link" href="${href}" data-nav="${href}">${icon(iconName)}<span>${escapeHtml(label)}</span></a>`
    ).join("");
  }

  function markNav(path) {
    $$(".nav-link").forEach((link) => {
      const href = link.dataset.nav.slice(1);
      const active = path === href || path.startsWith(`${href}/`);
      link.classList.toggle("active", active);
    });
  }

  function setDrawer(open) {
    document.body.classList.toggle("drawer-open", open);
    $("#drawer-scrim").hidden = !open;
  }

  function setAuthMode(mode) {
    const showRegister = mode === "register";
    loginForm.hidden = showRegister;
    registerForm.hidden = !showRegister;
    $("#login-error").textContent = "";
    $("#register-error").textContent = "";
  }

  function showLogin(message = "") {
    state.user = null;
    window.clearInterval(state.countdownTimer);
    closeModal();
    appShell.hidden = true;
    loginView.hidden = false;
    document.body.dataset.mode = "user";
    loginForm.reset();
    registerForm.reset();
    setAuthMode("login");
    $("#login-error").textContent = message;
  }

  function showApp(user) {
    state.user = user;
    loginView.hidden = true;
    appShell.hidden = false;
    document.body.dataset.mode = user.role === "ADMIN" ? "admin" : "user";
    $("#workspace-label").textContent = user.role === "ADMIN" ? "影院运营台" : "购票中心";
    $("#user-name").textContent = user.nickname || user.username;
    $("#user-role").textContent = user.role === "ADMIN" ? "管理员" : "普通用户";
    $("#user-avatar").textContent = (user.nickname || user.username || "U").slice(0, 1).toUpperCase();
    renderNav();
  }

  async function finishAuthentication(user, message) {
    showApp(user);
    if (!location.hash || location.hash === "#/") location.hash = defaultRoute();
    else await renderRoute();
    showToast(message, "success");
  }

  function defaultRoute() {
    return state.user?.role === "ADMIN" ? "#/admin/dashboard" : "#/browse";
  }

  function parseRoute() {
    const raw = location.hash.replace(/^#/, "") || defaultRoute().slice(1);
    const [pathPart, queryPart = ""] = raw.split("?");
    return {
      path: pathPart.startsWith("/") ? pathPart : `/${pathPart}`,
      query: new URLSearchParams(queryPart)
    };
  }

  function guardRoute(path) {
    if (!state.user) return false;
    if (state.user.role === "ADMIN" && !path.startsWith("/admin/")) {
      return true;
    }
    if (state.user.role !== "ADMIN" && path.startsWith("/admin/")) {
      location.hash = defaultRoute();
      showToast("当前账号没有管理权限", "error");
      return false;
    }
    return true;
  }

  async function renderRoute() {
    if (!state.user) return;
    const version = ++state.routeVersion;
    window.clearInterval(state.countdownTimer);
    setDrawer(false);
    closeModal();
    const route = parseRoute();
    if (!guardRoute(route.path)) return;
    markNav(route.path);

    try {
      if (route.path === "/browse") {
        setPage("星河影城", "发现好电影", `<a class="btn btn-secondary" href="#/orders">${icon("ticket")}<span>我的订单</span></a>`);
        renderLoading("正在整理影片与场次…");
        await renderBrowse(route.query);
      } else if (/^\/movies\/\d+$/.test(route.path)) {
        const id = Number(route.path.split("/").pop());
        setPage("影片详情", "选择场次", `<a class="btn btn-secondary" href="#/browse">${icon("chevron")}<span>返回选片</span></a>`);
        renderLoading("正在读取影片场次…");
        await renderMovieDetail(id, route.query);
      } else if (route.path === "/seats") {
        setPage("选座购票", "选择座位", `<a class="btn btn-secondary" href="#/browse">${icon("film")}<span>返回选片</span></a>`);
        renderLoading("正在读取实时座位图…");
        await renderSeatPage(route.query.get("session"));
      } else if (route.path === "/orders") {
        setPage("我的订单", "订单与票券", `<a class="btn btn-secondary" href="#/browse">${icon("film")}<span>继续购票</span></a>`);
        renderLoading("正在读取订单…");
        await renderOrders(route.query);
      } else if (/^\/orders\/\d+$/.test(route.path)) {
        const id = Number(route.path.split("/").pop());
        await renderOrderDetail(id, false);
      } else if (route.path === "/admin/dashboard") {
        setPage("运营总览", "影院运营", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>刷新</span></button>`);
        renderLoading("正在汇总运营数据…");
        await renderAdminDashboard();
      } else if (route.path === "/admin/movies") {
        setPage("影片管理", "影片与上架状态", `<button class="btn btn-primary" type="button" data-action="new-movie">${icon("plus")}<span>新增影片</span></button>`);
        renderLoading("正在读取影片…");
        await renderAdminMovies();
      } else if (route.path === "/admin/venues") {
        setPage("影院与影厅", "放映资源", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>刷新</span></button>`);
        renderLoading("正在读取影院资源…");
        await renderAdminVenues();
      } else if (route.path === "/admin/schedules") {
        setPage("排片管理", "场次编排", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>刷新</span></button>`);
        renderLoading("正在读取排片…");
        await renderAdminSchedules();
      } else if (/^\/admin\/orders\/\d+$/.test(route.path)) {
        const id = Number(route.path.split("/").pop());
        await renderOrderDetail(id, true);
      } else if (route.path === "/admin/orders") {
        setPage("订单中心", "全量订单", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>刷新</span></button>`);
        renderLoading("正在读取订单…");
        await renderAdminOrders();
      } else if (route.path === "/admin/refunds") {
        setPage("退款记录", "退款与手续费", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>刷新</span></button>`);
        renderLoading("正在读取退款记录…");
        await renderAdminRefunds();
      } else if (route.path === "/admin/reconcile") {
        setPage("对账运维", "一致性检查", `<button class="btn btn-secondary" type="button" data-action="refresh-route">${icon("refresh")}<span>重新检查</span></button>`);
        renderLoading("正在执行一致性检查…");
        await renderAdminReconcile();
      } else {
        location.hash = defaultRoute();
      }
    } catch (error) {
      if (version !== state.routeVersion) return;
      if (error instanceof ApiError && (error.code === 401 || error.status === 401)) {
        showLogin("登录状态已失效，请重新登录");
        return;
      }
      view.innerHTML = errorHtml(error.message || "未知错误");
    }
  }

  function splitMovieOptions(movies, field) {
    const values = new Set();
    for (const movie of movies) {
      const raw = String(movie?.[field] || "").trim();
      if (!raw) continue;
      raw.split(/[\/、,，]/).map((item) => item.trim()).filter(Boolean).forEach((item) => values.add(item));
    }
    return [...values].sort((left, right) => left.localeCompare(right, "zh-CN"));
  }

  function browseSearchParams(query) {
    const params = new URLSearchParams();
    const keyword = String(query.get("q") || "").trim().slice(0, 64);
    const genre = String(query.get("genre") || "").trim().slice(0, 64);
    const language = String(query.get("language") || "").trim().slice(0, 32);
    const ratingValue = Number(query.get("rating"));
    const minRating = Number.isFinite(ratingValue) && ratingValue >= 0 && ratingValue <= 10 ? ratingValue : null;
    const requestedSort = String(query.get("sort") || "latest");
    const sort = ["latest", "rating", "release"].includes(requestedSort) ? requestedSort : "latest";
    if (keyword) params.set("q", keyword);
    if (genre) params.set("genre", genre);
    if (language) params.set("language", language);
    if (minRating != null && minRating > 0) params.set("rating", String(minRating));
    if (sort !== "latest") params.set("sort", sort);
    return params;
  }

  async function renderBrowse(query = new URLSearchParams()) {
    const filters = browseSearchParams(query);
    const keyword = filters.get("q") || "";
    const genre = filters.get("genre") || "";
    const language = filters.get("language") || "";
    const rating = filters.get("rating") || "";
    const sort = filters.get("sort") || "latest";
    const apiParams = new URLSearchParams();
    if (keyword) apiParams.set("keyword", keyword);
    if (genre) apiParams.set("genre", genre);
    if (language) apiParams.set("language", language);
    if (rating) apiParams.set("minRating", rating);
    apiParams.set("sort", sort);

    const [cinemas, catalogMovies, movies] = await Promise.all([
      api("/cinema/list"),
      api("/movie/list"),
      api(`/movie/search?${apiParams.toString()}`)
    ]);
    if (!state.selectedCinemaId || !cinemas.some((item) => Number(item.id) === Number(state.selectedCinemaId))) {
      state.selectedCinemaId = cinemas.length ? Number(cinemas[0].id) : null;
    }
    const cinemaId = state.selectedCinemaId;
    const [halls, sessions] = cinemaId
      ? await Promise.all([
        api(`/cinema/${cinemaId}/halls`),
        api(`/session/list?cinemaId=${cinemaId}&date=${encodeURIComponent(state.browseDate)}&availableOnly=true`)
      ])
      : [[], []];

    const dateButtons = Array.from({ length: 7 }, (_, index) => {
      const date = addDays(new Date(), index);
      const key = dateKey(date);
      return `
        <button class="date-chip ${key === state.browseDate ? "active" : ""}" type="button"
          data-action="select-date" data-date="${key}">
          <strong>${dayLabel(date)}</strong>
          <span>${pad(date.getMonth() + 1)}月${pad(date.getDate())}日</span>
        </button>`;
    }).join("");

    const availableSessions = sessions
      .filter((item) => item.status === 1 && !item.rebuilding)
      .sort((a, b) => String(a.startTime).localeCompare(String(b.startTime)));
    const sessionsByMovie = new Map();
    availableSessions.forEach((session) => {
      const key = Number(session.movieId);
      if (!sessionsByMovie.has(key)) sessionsByMovie.set(key, []);
      sessionsByMovie.get(key).push(session);
    });

    const featuredMovie = [...movies].sort((left, right) => {
      const sessionDifference = (sessionsByMovie.get(Number(right.id))?.length || 0)
        - (sessionsByMovie.get(Number(left.id))?.length || 0);
      return sessionDifference || Number(right.id) - Number(left.id);
    })[0];
    const featuredSessions = featuredMovie ? sessionsByMovie.get(Number(featuredMovie.id)) || [] : [];
    const featuredSession = featuredSessions[0];
    const genreOptions = splitMovieOptions(catalogMovies, "genre");
    const languageOptions = splitMovieOptions(catalogMovies, "language");
    const activeFilters = [keyword, genre, language, rating].filter(Boolean).length;

    const movieCards = movies.map((movie, index) => {
      const movieSessions = sessionsByMovie.get(Number(movie.id)) || [];
      const detailHref = `#/movies/${movie.id}`;
      return `
        <article class="movie-card" id="movie-${movie.id}" style="--card-index:${Math.min(index, 9)}">
          <div class="poster-wrap">
            <a class="movie-poster-link" href="${detailHref}" aria-label="查看 ${escapeHtml(movie.name)} 详情">
              <img src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie.name)}海报" loading="lazy">
            </a>
            <span class="movie-poster-badge">正在热映</span>
            <span class="movie-score">${movie.rating == null ? "暂无评分" : escapeHtml(Number(movie.rating).toFixed(1))}</span>
          </div>
          <div class="movie-body">
            <div class="movie-title-row">
              <a class="movie-title-link" href="${detailHref}"><h3>${escapeHtml(movie.name)}</h3></a>
              <span class="movie-rating-label">${escapeHtml(ratingText(movie))}</span>
            </div>
            <p class="movie-meta">${escapeHtml(movie.genre || "类型待补充")} · ${durationLabel(movie.durationMinutes)} · ${escapeHtml(movie.language || "语言待补充")}</p>
            <p class="movie-credits">${escapeHtml(actorText(movie))}</p>
            <p class="movie-synopsis">${escapeHtml(movie.synopsis || "影片简介待补充。")}</p>
            <div class="showtime-head">
              <strong>选择场次</strong>
              <div class="showtime-head-meta">
                <span>${escapeHtml(dayLabel(state.browseDate))} ${escapeHtml(formatDate(state.browseDate))}</span>
                <a class="movie-detail-link" href="${detailHref}">详情${icon("chevron")}</a>
              </div>
            </div>
            <div class="showtime-list">
              ${movieSessions.length ? movieSessions.map((session) => `
                <a class="showtime" href="#/seats?session=${session.id}" aria-label="${escapeHtml(movie.name)} ${formatTime(session.startTime)} ${escapeHtml(sessionHallName(session, halls))}">
                  <span class="showtime-time">${formatTime(session.startTime)}</span>
                  <span class="showtime-detail">
                    <strong>${escapeHtml(sessionHallName(session, halls))}</strong>
                    <small>${escapeHtml(money(session.basePrice))} 起</small>
                  </span>
                </a>`).join("") : `<div class="no-showtimes">${icon("clock")}<span>当天暂无场次，<a href="${detailHref}">查看其他日期</a></span></div>`}
            </div>
          </div>
        </article>`;
    }).join("");

    const reelMovies = catalogMovies.length ? catalogMovies : movies;
    const reelCardHtml = (movie, duplicate = false) => {
      const detailHref = `#/movies/${movie.id}`;
      const focusAttribute = duplicate ? ' tabindex="-1"' : "";
      return `
        <a class="movie-reel-card" href="${detailHref}"${focusAttribute} aria-label="查看 ${escapeHtml(movie.name)} 详情">
          <span class="movie-reel-poster">
            <img src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie.name)}海报" loading="lazy" draggable="false">
            <span class="movie-reel-score">${movie.rating == null ? "暂无评分" : escapeHtml(Number(movie.rating).toFixed(1))}</span>
          </span>
          <span class="movie-reel-copy">
            <strong>${escapeHtml(movie.name)}</strong>
            <small>${escapeHtml(movie.genre || "类型待补充")}</small>
          </span>
        </a>`;
    };
    const reelCards = reelMovies.map((movie) => reelCardHtml(movie)).join("");
    const reelDuplicateCards = reelMovies.map((movie) => reelCardHtml(movie, true)).join("");
    const movieReel = reelMovies.length ? `
      <section class="movie-reel-section" aria-label="热映电影片单">
        <div class="movie-reel-head">
          <div>
            <span class="movie-reel-eyebrow">${icon("film")}本周片单</span>
            <h2>光影正在巡游</h2>
          </div>
          <span class="movie-reel-meta">${reelMovies.length} 部热映 · 悬停暂停</span>
        </div>
        <div class="movie-reel-viewport">
          <div class="movie-reel-track">
            <div class="movie-reel-group">${reelCards}</div>
            <div class="movie-reel-group" aria-hidden="true">${reelDuplicateCards}</div>
          </div>
        </div>
      </section>` : "";

    const selectedCinema = cinemas.find((item) => Number(item.id) === cinemaId);
    const heroAction = featuredSession
      ? `<a class="btn hero-primary" href="#/seats?session=${featuredSession.id}">${icon("ticket")}<span>立即选座</span></a>`
      : `<a class="btn hero-primary" href="#/movies/${featuredMovie?.id || ""}">${icon("calendar")}<span>查看场次</span></a>`;
    view.innerHTML = `
      <div class="browse-page">
        ${featuredMovie ? `
          <section class="cinema-hero hero-entrance">
            <img class="cinema-hero-backdrop" src="${escapeHtml(posterFor(featuredMovie))}" alt="">
            <div class="cinema-hero-shade"></div>
            <div class="hero-copy">
              <div class="hero-labels">
                <span>${activeFilters ? "筛选推荐" : "正在热映"}</span>
                <span>${escapeHtml(ratingText(featuredMovie))}</span>
              </div>
              <h2>${escapeHtml(featuredMovie.name)}</h2>
              <p class="hero-meta">${escapeHtml(featuredMovie.genre || "类型待补充")} · ${durationLabel(featuredMovie.durationMinutes)} · ${escapeHtml(featuredMovie.country || "中国大陆")}</p>
              <p class="hero-synopsis">${escapeHtml(featuredMovie.synopsis || "影片简介待补充。")}</p>
              <p class="hero-credits">${escapeHtml(actorText(featuredMovie))}</p>
              <div class="hero-actions">
                ${heroAction}
                <a class="btn hero-secondary" href="#/movies/${featuredMovie.id}">影片详情</a>
              </div>
            </div>
            <div class="hero-poster">
              <img src="${escapeHtml(posterFor(featuredMovie))}" alt="${escapeHtml(featuredMovie.name)}海报">
            </div>
          </section>` : `
          <section class="cinema-hero cinema-hero-empty">
            <div class="hero-copy">
              <div class="hero-labels"><span>${activeFilters ? "搜索结果" : "星河影城"}</span></div>
              <h2>${activeFilters ? "没有找到匹配影片" : "好电影，正在路上"}</h2>
              <p class="hero-synopsis">${activeFilters ? "调整关键词或筛选条件后再试。" : "管理员上架影片后，这里会展示正在热映的影片与场次。"}</p>
            </div>
          </section>
        `}
        ${movieReel}
        <section class="booking-dock">
          <div class="booking-venue">
            <span class="booking-label">观影影院</span>
            ${cinemas.length ? `
              <label class="venue-select">
                ${icon("building")}
                <select id="cinema-select" aria-label="选择影院">
                  ${cinemas.map((cinema) => `<option value="${cinema.id}" ${Number(cinema.id) === cinemaId ? "selected" : ""}>${escapeHtml(cinema.name)}</option>`).join("")}
                </select>
                ${icon("chevron")}
              </label>
              <p>${escapeHtml(selectedCinema?.address || "地址待补充")}</p>` : `<p class="booking-empty">暂无可选影院</p>`}
          </div>
          <div class="booking-dates">
            <span class="booking-label">观影日期</span>
            <div class="date-strip">${dateButtons}</div>
          </div>
          <span class="mock-payment-pill">${icon("credit")} Mock 支付</span>
        </section>
        <section class="movie-search-panel" aria-label="影片搜索与筛选">
          <form class="movie-search-form" id="movie-search-form">
            <label class="search-keyword">
              ${icon("search")}
              <input name="q" value="${escapeHtml(keyword)}" maxlength="64" placeholder="搜索片名、导演、演员或类型" aria-label="搜索影片">
            </label>
            <label class="search-select">
              <span>类型</span>
              <select name="genre">
                <option value="">全部类型</option>
                ${genreOptions.map((item) => `<option value="${escapeHtml(item)}" ${item === genre ? "selected" : ""}>${escapeHtml(item)}</option>`).join("")}
              </select>
            </label>
            <label class="search-select">
              <span>语言</span>
              <select name="language">
                <option value="">全部语言</option>
                ${languageOptions.map((item) => `<option value="${escapeHtml(item)}" ${item === language ? "selected" : ""}>${escapeHtml(item)}</option>`).join("")}
              </select>
            </label>
            <label class="search-select">
              <span>评分</span>
              <select name="rating">
                <option value="">不限评分</option>
                ${[7, 8, 9].map((item) => `<option value="${item}" ${String(item) === rating ? "selected" : ""}>${item} 分以上</option>`).join("")}
              </select>
            </label>
            <label class="search-select">
              <span>排序</span>
              <select name="sort">
                <option value="latest" ${sort === "latest" ? "selected" : ""}>最新上架</option>
                <option value="rating" ${sort === "rating" ? "selected" : ""}>评分优先</option>
                <option value="release" ${sort === "release" ? "selected" : ""}>上映时间</option>
              </select>
            </label>
            <button class="btn btn-primary search-submit" type="submit">${icon("search")}<span>搜索</span></button>
            ${activeFilters ? `<button class="btn btn-secondary search-clear" type="button" data-action="clear-movie-filters">${icon("x")}<span>清除</span></button>` : ""}
          </form>
          <div class="search-result-copy">
            <span>${activeFilters ? `已应用 ${activeFilters} 项筛选` : "输入关键词，快速找到想看的电影"}</span>
            <strong>${movies.length} 部影片</strong>
          </div>
        </section>
        <section class="movie-section" id="browse-movies">
          <div class="section-head">
            <div><h2>${activeFilters ? "筛选结果" : "正在热映"}</h2><p>${escapeHtml(formatDate(state.browseDate))} · ${availableSessions.length} 个可售场次</p></div>
            <span class="section-note">${icon("shield")} 实时座位状态</span>
          </div>
          ${movies.length ? `<div class="movie-grid">${movieCards}</div>` : emptyHtml(
            activeFilters ? "没有找到匹配影片" : "暂无上架影片",
            activeFilters ? "尝试更换关键词，或清除筛选条件查看全部影片。" : "影片上架后会在这里展示排片与购票入口。",
            activeFilters ? "search" : "film"
          )}
        </section>
        <p class="payment-disclaimer">支付流程仅用于毕业设计演示，不会产生真实扣款。</p>
      </div>`;

    $("#cinema-select")?.addEventListener("change", (event) => {
      state.selectedCinemaId = Number(event.target.value);
      renderRoute();
    });
  }

  async function renderMovieDetail(movieId, query = new URLSearchParams()) {
    if (!Number.isInteger(movieId) || movieId <= 0) {
      throw new ApiError("影片参数无效");
    }
    const dateOptions = Array.from({ length: 7 }, (_, index) => addDays(new Date(), index));
    const requestedDate = query.get("date");
    const selectedDate = dateOptions.some((date) => dateKey(date) === requestedDate)
      ? requestedDate
      : dateKey(dateOptions[0]);
    const [movie, cinemas, sessions] = await Promise.all([
      api(`/movie/${movieId}`),
      api("/cinema/list"),
      api(`/session/by-movie?movieId=${movieId}&date=${encodeURIComponent(selectedDate)}`)
    ]);

    const now = Date.now();
    const visibleSessions = sessions
      .filter((session) => session.status === 1 && !session.rebuilding)
      .filter((session) => {
        const start = parseDate(session.startTime);
        return start && !Number.isNaN(start.getTime()) && start.getTime() > now;
      })
      .sort((left, right) => String(left.startTime).localeCompare(String(right.startTime)));
    const cinemaIds = [...new Set(visibleSessions.map((session) => Number(session.cinemaId)))];
    const hallsByCinema = new Map();
    await Promise.all(cinemaIds.map(async (cinemaId) => {
      try {
        hallsByCinema.set(cinemaId, await api(`/cinema/${cinemaId}/halls`));
      } catch {
        hallsByCinema.set(cinemaId, []);
      }
    }));

    const availableSeats = new Map();
    await Promise.all(visibleSessions.map(async (session) => {
      try {
        const seatMap = await api(`/session/${session.id}/seatmap?need=1`);
        const count = flattenSeatMap(seatMap).filter((seat) => seat.status === 0).length;
        availableSeats.set(Number(session.id), count);
      } catch {
        availableSeats.set(Number(session.id), null);
      }
    }));

    const groups = new Map();
    visibleSessions.forEach((session) => {
      const key = Number(session.cinemaId);
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(session);
    });
    const dateButtons = dateOptions.map((date) => {
      const key = dateKey(date);
      return `
        <a class="date-chip ${key === selectedDate ? "active" : ""}" href="#/movies/${movieId}?date=${key}">
          <strong>${dayLabel(date)}</strong>
          <span>${pad(date.getMonth() + 1)}月${pad(date.getDate())}日</span>
        </a>`;
    }).join("");
    const sessionGroups = [...groups.entries()].map(([cinemaId, cinemaSessions]) => {
      const cinema = cinemas.find((item) => Number(item.id) === cinemaId);
      const halls = hallsByCinema.get(cinemaId) || [];
      return `
        <section class="cinema-session-group">
          <div class="cinema-session-head">
            <div>
              <strong>${escapeHtml(cinema?.name || `影院 ${cinemaId}`)}</strong>
              <span>${escapeHtml(cinema?.address || "地址待补充")}</span>
            </div>
            <span>${cinemaSessions.length} 场</span>
          </div>
          <div class="detail-showtime-grid">
            ${cinemaSessions.map((session) => {
              const seats = availableSeats.get(Number(session.id));
              const availability = seats == null
                ? "选座查看余票"
                : seats === 0 ? "已满座" : `余 ${seats} 座`;
              return `
                <a class="detail-showtime ${seats === 0 ? "sold-out" : ""}" href="#/seats?session=${session.id}">
                  <span class="detail-showtime-time">${formatTime(session.startTime)}</span>
                  <span class="detail-showtime-copy">
                    <strong>${escapeHtml(sessionHallName(session, halls))}</strong>
                    <small>${escapeHtml(money(session.basePrice))} 起</small>
                  </span>
                  <span class="seat-availability ${seats != null && seats <= 10 ? "limited" : ""}">${escapeHtml(availability)}</span>
                </a>`;
            }).join("")}
          </div>
        </section>`;
    }).join("");

    view.innerHTML = `
      <div class="movie-detail-page">
        <section class="movie-detail-hero">
          <div class="movie-detail-poster">
            <img src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie.name)}海报">
          </div>
          <div class="movie-detail-copy">
            <div class="hero-labels">
              <span>影片详情</span>
              <span>${escapeHtml(movie.language || "语言待补充")}</span>
            </div>
            <h2>${escapeHtml(movie.name)}</h2>
            <div class="movie-detail-meta">
              <span>${escapeHtml(movie.genre || "类型待补充")}</span>
              <span>${durationLabel(movie.durationMinutes)}</span>
              <span>${escapeHtml(movie.country || "地区待补充")}</span>
              ${movie.releaseDate ? `<span>${escapeHtml(formatDate(movie.releaseDate))} 上映</span>` : ""}
            </div>
            <div class="movie-detail-rating">
              <strong>${movie.rating == null ? "--" : escapeHtml(Number(movie.rating).toFixed(1))}</strong>
              <span>观众评分</span>
            </div>
            <p class="movie-detail-synopsis">${escapeHtml(movie.synopsis || "影片简介待补充。")}</p>
            <div class="movie-credit-grid">
              <div><span>导演</span><strong>${escapeHtml(movie.director || "待补充")}</strong></div>
              <div><span>主演</span><strong>${escapeHtml(movie.actors || "待补充")}</strong></div>
            </div>
            <a class="btn btn-primary" href="#/browse">${icon("film")}<span>返回选片</span></a>
          </div>
        </section>
        <section class="detail-schedule-panel">
          <div class="detail-schedule-head">
            <div>
              <span class="booking-label">SELECT A SHOWTIME</span>
              <h2>选择观影日期</h2>
              <p>${escapeHtml(formatDate(selectedDate))} · ${visibleSessions.length} 个可售场次</p>
            </div>
            <span class="section-note">${icon("shield")} 实时余座</span>
          </div>
          <div class="date-strip detail-date-strip">${dateButtons}</div>
          <div class="cinema-session-list">
            ${sessionGroups || emptyHtml("当天暂无场次", "可以切换到其他日期，查看该影片的放映安排。", "calendar")}
          </div>
        </section>
        <p class="payment-disclaimer">支付流程仅用于毕业设计演示，不会产生真实扣款。</p>
      </div>`;
  }

  function flattenSeatMap(seatMap) {
    const seats = [];
    for (const row of seatMap.rows || []) {
      for (const seat of row.seats || []) {
        seats.push({ ...seat, rowNo: row.rowNo });
      }
    }
    return seats;
  }

  function seatClass(seat, selected = false) {
    const classes = [];
    if (selected) classes.push("selected");
    else if (seat.status === 1) classes.push("locked");
    else if (seat.status === 2) classes.push("sold");
    else if (seat.status === 3) classes.push("unavailable");
    if (seat.seatType === 2) classes.push("couple");
    if (seat.seatType === 3) classes.push("accessible");
    return classes.join(" ");
  }

  function seatTypeName(type) {
    return { 1: "普通座", 2: "情侣座", 3: "无障碍座", 4: "损坏座" }[Number(type)] || "座位";
  }

  function seatMapHtml(seatMap, selectedIds, action = "toggle-seat", options = {}) {
    return (seatMap.rows || []).map((row) => {
      const seatsByColumn = new Map((row.seats || []).map((seat) => [Number(seat.colNo), seat]));
      const occupiedColumns = [...seatsByColumn.keys()];
      const firstSeatColumn = occupiedColumns.length ? Math.min(...occupiedColumns) : 1;
      const lastSeatColumn = occupiedColumns.length ? Math.max(...occupiedColumns) : 0;
      return `
        <div class="seat-row">
          <span class="row-label">${row.rowNo}</span>
          <div class="seat-grid" style="--cols:${seatMap.colCount}">
            ${Array.from({ length: Number(seatMap.colCount) || 0 }, (_, index) => {
              const colNo = index + 1;
              const seat = seatsByColumn.get(colNo);
              if (!seat) {
                const insideSeatBand = colNo > firstSeatColumn && colNo < lastSeatColumn;
                return insideSeatBand
                  ? `<span class="seat-aisle" title="${row.rowNo}排${colNo}列 · 过道" aria-hidden="true"></span>`
                  : `<span class="seat-void" aria-hidden="true"></span>`;
              }
              const selected = selectedIds.has(Number(seat.seatId));
              const disabled = seat.status !== 0 && !selected;
              return `<button class="seat ${seatClass(seat, selected)}" type="button"
                data-action="${action}" data-seat-id="${seat.seatId}" data-row="${row.rowNo}"
                data-col="${seat.colNo}" data-price="${seat.price ?? 0}"
                ${disabled ? "disabled" : ""}
                title="${row.rowNo}排${seat.colNo}座 · ${escapeHtml(seatTypeName(seat.seatType))} · ${escapeHtml(seat.area || "")}区 · ${money(seat.price)}"><span>${seat.colNo}</span></button>`;
            }).join("")}
          </div>
        </div>`;
    }).join("");
  }

  async function renderSeatPage(sessionIdValue) {
    const sessionId = Number(sessionIdValue);
    if (!sessionId) throw new ApiError("场次参数无效");
    const [session, seatMap] = await Promise.all([
      api(`/session/${sessionId}`),
      api(`/session/${sessionId}/seatmap?need=2`)
    ]);
    const [movie, hall, cinema, halls] = await Promise.all([
      api(`/movie/${session.movieId}`),
      api(`/cinema/hall/${session.hallId}`),
      api(`/cinema/${session.cinemaId}`),
      api(`/cinema/${session.cinemaId}/halls`)
    ]);
    const seats = flattenSeatMap(seatMap);
    const seatsById = new Map(seats.map((seat) => [Number(seat.seatId), seat]));
    if (state.seatContext?.sessionId !== sessionId) {
      state.selectedSeats = new Map();
      state.lockRequestId = null;
    }
    state.seatContext = { sessionId, session, seatMap, seatsById, movie, hall, cinema, halls };
    const recommendationHtml = (seatMap.recommend || []).map((columns, index) => {
      const rowNo = seatMap.recommendRows?.[index];
      const row = seatMap.rows.find((item) => Number(item.rowNo) === Number(rowNo));
      if (!row) return "";
      const ids = columns.map((column) => row.seats.find((seat) => Number(seat.colNo) === Number(column))?.seatId).filter(Boolean);
      if (!ids.length) return "";
      return `<button class="recommend-chip" type="button" data-action="recommend-seats" data-seat-ids="${ids.join(",")}">${rowNo}排 ${columns.join("、")}座</button>`;
    }).join("");

    view.innerHTML = `
      <div class="seat-page">
        <section class="seat-stage">
          <div class="seat-stage-head">
            <div>
              <h2>${escapeHtml(movie.name)}</h2>
              <p>${escapeHtml(cinema.name)} · ${escapeHtml(hall.name)} · ${formatDateTime(session.startTime)}</p>
            </div>
            <div class="legend">
              <span><i class="legend-dot"></i>可售</span>
              <span><i class="legend-dot selected"></i>已选</span>
              <span><i class="legend-dot locked"></i>已锁</span>
              <span><i class="legend-dot sold"></i>已售</span>
              <span><i class="legend-dot couple"></i>情侣座</span>
              <span><i class="legend-dot accessible"></i>无障碍</span>
              <span><i class="legend-dot unavailable"></i>不可售</span>
            </div>
          </div>
          <div class="screen-wrap" ${screenStageStyle(hall)}>
            <div class="screen"></div>
            <span class="screen-label">SCREEN · ${escapeHtml(formatScreenSize(hall))}</span>
          </div>
          ${recommendationHtml ? `<div class="recommend-row"><span>连座推荐</span>${recommendationHtml}</div>` : ""}
          <div class="seat-scroll">
            <div class="seat-map" id="seat-map">${seatMapHtml(seatMap, state.selectedSeats, "toggle-seat")}</div>
          </div>
        </section>
        <aside class="checkout-panel">
          <h3>选座确认</h3>
          <div class="checkout-session">
            <strong>${escapeHtml(movie.name)}</strong>
            <span>${formatDateTime(session.startTime)} · ${escapeHtml(hall.name)}</span>
            <span>基础价 ${money(session.basePrice)} · 单笔最多 6 张</span>
          </div>
          <div class="selected-list" id="selected-list"></div>
          <div class="checkout-total">
            <span>应付金额</span>
            <strong id="checkout-total">¥0.00</strong>
          </div>
          <button class="btn btn-primary btn-wide" id="lock-order-btn" type="button" data-action="lock-order" disabled>${icon("chair")}确认选座</button>
          <p class="checkout-note">锁座成功后请在倒计时结束前完成 Mock 支付。</p>
        </aside>
      </div>`;
    updateSeatSummary();
    const seatScroller = $(".seat-scroll");
    if (seatScroller && seatScroller.scrollWidth > seatScroller.clientWidth) {
      seatScroller.scrollLeft = (seatScroller.scrollWidth - seatScroller.clientWidth) / 2;
    }
  }

  function currentSelectedSeats() {
    if (!state.seatContext) return [];
    return [...state.selectedSeats.keys()]
      .map((id) => state.seatContext.seatsById.get(Number(id)))
      .filter(Boolean)
      .sort((a, b) => a.rowNo - b.rowNo || a.colNo - b.colNo);
  }

  function updateSeatSummary() {
    const selected = currentSelectedSeats();
    $$(".seat", $("#seat-map")).forEach((seatNode) => {
      const selectedNow = state.selectedSeats.has(Number(seatNode.dataset.seatId));
      seatNode.classList.toggle("selected", selectedNow);
    });
    const list = $("#selected-list");
    if (list) {
      list.innerHTML = selected.length
        ? selected.map((seat) => `
          <div class="selected-seat">
            <strong>${seat.rowNo}排${seat.colNo}座</strong>
            <span>${escapeHtml(seat.area || "")}区 · ${money(seat.price)}</span>
          </div>`).join("")
        : `<div class="selected-empty">请在左侧座位图选择座位</div>`;
    }
    const total = selected.reduce((sum, seat) => sum + Number(seat.price || 0), 0);
    if ($("#checkout-total")) $("#checkout-total").textContent = money(total);
    const lockButton = $("#lock-order-btn");
    if (lockButton) {
      lockButton.disabled = selected.length === 0;
      lockButton.innerHTML = `${icon("chair")}${selected.length ? `确认选座（${selected.length}）` : "确认选座"}`;
    }
  }

  function toggleSeat(seatId) {
    const seat = state.seatContext?.seatsById.get(Number(seatId));
    if (!seat || seat.status !== 0) {
      showToast("该座位当前不可选", "error");
      return;
    }
    if (state.selectedSeats.has(Number(seatId))) {
      state.selectedSeats.delete(Number(seatId));
    } else {
      if (state.selectedSeats.size >= 6) {
        showToast("单笔最多选择 6 个座位", "error");
        return;
      }
      state.selectedSeats.set(Number(seatId), true);
    }
    state.lockRequestId = null;
    updateSeatSummary();
  }

  async function lockOrder(button) {
    if (!state.seatContext || !state.selectedSeats.size) return;
    setBusy(button, true, "正在锁座…");
    if (!state.lockRequestId) state.lockRequestId = randomId("lock");
    try {
      const order = await api("/order/lock", {
        method: "POST",
        body: {
          sessionId: state.seatContext.sessionId,
          seatIds: [...state.selectedSeats.keys()],
          requestId: state.lockRequestId
        }
      });
      state.selectedSeats.clear();
      state.lockRequestId = null;
      showToast("座位已锁定，请完成 Mock 支付", "success");
      location.hash = `#/orders/${order.id}`;
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
      if (error.message.includes("座位") || error.message.includes("已售") || error.message.includes("锁定")) {
        window.setTimeout(renderRoute, 500);
      }
    }
  }

  function walletOrderIsUpcoming(order, now = Date.now()) {
    if (![20, 30].includes(Number(order.status))) return false;
    const start = parseDate(order.startTime);
    return Boolean(start && !Number.isNaN(start.getTime()) && start.getTime() > now);
  }

  function walletOrderMatchesTab(order, tab, now = Date.now()) {
    if (tab === "pending") return Number(order.status) === 10;
    if (tab === "upcoming") return walletOrderIsUpcoming(order, now);
    if (tab === "history") {
      return Number(order.status) !== 10 && !walletOrderIsUpcoming(order, now);
    }
    return true;
  }

  function walletOrderMatchesKeyword(order, keyword) {
    if (!keyword) return true;
    const normalized = keyword.toLocaleLowerCase("zh-CN");
    return [
      order.movieName,
      order.cinemaName,
      order.hallName,
      order.orderNo,
      order.seatLabels,
      order.statusDesc
    ].some((value) => String(value || "").toLocaleLowerCase("zh-CN").includes(normalized));
  }

  function walletHash(tab, keyword) {
    const params = new URLSearchParams();
    if (tab && tab !== "all") params.set("tab", tab);
    if (keyword) params.set("q", keyword);
    const query = params.toString();
    return `#/orders${query ? `?${query}` : ""}`;
  }

  async function navigateWallet(tab, keyword) {
    const hash = walletHash(tab, keyword);
    if (location.hash === hash) {
      await renderRoute();
    } else {
      location.hash = hash;
    }
  }

  function walletDateInfo(value) {
    const date = parseDate(value);
    if (!date || Number.isNaN(date.getTime())) {
      return { month: "待定", day: "--", weekday: "场次" };
    }
    return {
      month: `${pad(date.getMonth() + 1)}月`,
      day: pad(date.getDate()),
      weekday: new Intl.DateTimeFormat("zh-CN", { weekday: "short" }).format(date)
    };
  }

  async function renderOrders(query = new URLSearchParams()) {
    const requestedTab = String(query.get("tab") || "all");
    const activeTab = ["all", "pending", "upcoming", "history"].includes(requestedTab)
      ? requestedTab
      : "all";
    const keyword = String(query.get("q") || "").trim().slice(0, 64);
    const rawOrders = await api("/order/list");
    const orders = Array.isArray(rawOrders) ? rawOrders : [];
    const details = await Promise.all(orders.map(async (order) => {
      try {
        return await api(`/order/${order.id}`);
      } catch {
        return {
          ...order,
          movieName: order.movieName || "电影票",
          statusDesc: statusInfo(order.status)[0],
          detailUnavailable: true
        };
      }
    }));
    const now = Date.now();
    const tabDefinitions = [
      ["all", "全部", "ticket"],
      ["pending", "待支付", "credit"],
      ["upcoming", "即将观影", "calendar"],
      ["history", "历史订单", "clock"]
    ];
    const tabCounts = Object.fromEntries(tabDefinitions.map(([tab]) => [
      tab,
      details.filter((order) => walletOrderMatchesTab(order, tab, now)).length
    ]));
    const filteredOrders = details.filter((order) => (
      walletOrderMatchesTab(order, activeTab, now) && walletOrderMatchesKeyword(order, keyword)
    ));
    const activeTabLabel = tabDefinitions.find(([tab]) => tab === activeTab)?.[1] || "全部";
    const activeUpcomingCount = tabCounts.upcoming;
    const activePendingCount = tabCounts.pending;

    const tabHtml = tabDefinitions.map(([tab, label, iconName]) => `
      <button class="wallet-tab ${tab === activeTab ? "active" : ""}" type="button"
        role="tab" aria-selected="${tab === activeTab}" data-action="wallet-tab" data-tab="${tab}">
        ${icon(iconName)}<span>${label}</span><strong>${tabCounts[tab]}</strong>
      </button>`).join("");

    const emptyMarkup = details.length
      ? `
        <div class="wallet-empty">
          ${icon("search")}
          <strong>没有匹配的订单</strong>
          <p>换个关键词，或查看其他订单状态。</p>
          ${keyword ? `<button class="btn btn-secondary btn-small" type="button" data-action="clear-wallet-search" data-tab="${activeTab}">${icon("x")}清除搜索</button>` : ""}
        </div>`
      : `
        <div class="wallet-empty">
          ${icon("ticket")}
          <strong>电影票夹还是空的</strong>
          <p>选一场电影和座位，第一张票会出现在这里。</p>
          <a class="btn btn-primary btn-small" href="#/browse">${icon("film")}去选片</a>
        </div>`;

    view.innerHTML = `
      <div class="page-stack wallet-page">
        <section class="wallet-overview">
          <div class="wallet-overview-copy">
            <p class="eyebrow">MY TICKETS</p>
            <h2>我的电影票夹</h2>
            <p>集中查看待支付、即将观影和历史订单，电子票与售后操作都在这里。</p>
          </div>
          <div class="wallet-overview-stats">
            <div><strong>${details.length}</strong><span>全部订单</span></div>
            <div><strong>${activePendingCount}</strong><span>待支付</span></div>
            <div><strong>${activeUpcomingCount}</strong><span>即将观影</span></div>
          </div>
        </section>
        <section class="wallet-panel">
          <div class="wallet-toolbar">
            <div class="wallet-tabs" role="tablist" aria-label="订单状态">
              ${tabHtml}
            </div>
            <form class="wallet-search" id="wallet-filter-form" role="search">
              <label class="wallet-search-field">
                ${icon("search")}
                <input name="q" value="${escapeHtml(keyword)}" maxlength="64"
                  placeholder="搜索影片、影院、订单号或座位" aria-label="搜索我的订单">
              </label>
              <button class="btn btn-primary btn-small" type="submit">${icon("search")}搜索</button>
              ${keyword ? `<button class="btn btn-secondary btn-small" type="button" data-action="clear-wallet-search" data-tab="${activeTab}">${icon("x")}清除</button>` : ""}
            </form>
          </div>
          <div class="wallet-result-copy">
            <span>${activeTabLabel}${keyword ? ` · “${escapeHtml(keyword)}”` : ""}</span>
            <strong>${filteredOrders.length} 张电影票</strong>
          </div>
          ${filteredOrders.length ? `
            <div class="wallet-list">
              ${filteredOrders.map((order) => {
                const date = walletDateInfo(order.startTime);
                const status = Number(order.status);
                const cinemaHall = [order.cinemaName, order.hallName].filter(Boolean).join(" · ") || "影院信息待补充";
                return `
                  <article class="wallet-card ${status === 10 ? "is-pending" : ""}">
                    <div class="wallet-date">
                      <span>${escapeHtml(date.month)}</span>
                      <strong>${escapeHtml(date.day)}</strong>
                      <small>${escapeHtml(date.weekday)}</small>
                    </div>
                    <div class="wallet-card-main">
                      <div class="wallet-card-head">
                        <div>
                          <span class="wallet-order-no">订单 ${escapeHtml(order.orderNo)}</span>
                          <h3>${escapeHtml(order.movieName || "电影票")}</h3>
                        </div>
                        ${statusBadge(status, order.statusDesc)}
                      </div>
                      <div class="wallet-facts">
                        <span>${icon("clock")}${escapeHtml(formatDateTime(order.startTime))}</span>
                        <span>${icon("building")}${escapeHtml(cinemaHall)}</span>
                        <span>${icon("chair")}${escapeHtml(order.seatLabels || "座位信息待补充")}</span>
                      </div>
                      ${order.detailUnavailable ? `<p class="wallet-warning">${icon("alert")}场次详情暂不可用，订单核心信息仍可操作。</p>` : ""}
                    </div>
                    <div class="wallet-card-side">
                      <div class="wallet-amount">
                        <span>实付金额</span>
                        <strong>${money(order.payAmount)}</strong>
                        <small>下单 ${escapeHtml(formatDateTime(order.createdAt))}</small>
                      </div>
                      <div class="wallet-actions">
                        <a class="btn btn-secondary btn-small" href="#/orders/${order.id}">${icon("chevron")}详情</a>
                        ${status === 10 ? `<button class="btn btn-primary btn-small" type="button" data-action="mock-pay" data-order-id="${order.id}" data-order-no="${escapeHtml(order.orderNo)}">${icon("credit")}Mock 支付</button>` : ""}
                        ${[20, 30].includes(status) ? `
                          <button class="btn btn-secondary btn-small" type="button" data-action="change-order" data-order-id="${order.id}">${icon("calendar")}改签</button>
                          <button class="btn btn-danger btn-small" type="button" data-action="refund-order" data-order-id="${order.id}">${icon("refund")}退票</button>` : ""}
                      </div>
                    </div>
                  </article>`;
              }).join("")}
            </div>` : emptyMarkup}
        </section>
        <p class="payment-disclaimer">支付流程仅用于毕业设计演示，不会产生真实扣款。</p>
      </div>`;
  }

  async function renderOrderDetail(orderId, admin) {
    setPage(admin ? "订单中心" : "订单详情", admin ? "订单明细" : "电子票",
      `<a class="btn btn-secondary" href="${admin ? "#/admin/orders" : "#/orders"}">${icon("chevron")}<span>返回列表</span></a>`);
    renderLoading("正在读取订单详情…");
    const order = await api(`/order/${orderId}`);
    const changes = await api(`/order/${orderId}/changes`).catch(() => []);
    const itemsBySeat = new Map((order.items || []).map((item) => [Number(item.seatId), item]));
    const countdown = order.status === 10 && parseDate(order.lockExpireAt)
      ? `<div class="countdown-box" id="order-countdown" data-expire-at="${escapeHtml(order.lockExpireAt)}">${icon("clock")}<span>请在 <strong>--:--</strong> 内完成支付，超时将自动释放座位。</span></div>`
      : "";
    const actions = [];
    if (!admin && order.status === 10) {
      actions.push(`<button class="btn btn-secondary" type="button" data-action="cancel-order" data-order-id="${order.id}">取消订单</button>`);
    }
    if (order.status === 10 || (order.status === 20 && !(order.tickets || []).length)) {
      actions.push(`<button class="btn btn-primary" type="button" data-action="mock-pay" data-order-id="${order.id}" data-order-no="${escapeHtml(order.orderNo)}">${icon("credit")}${order.status === 20 ? "继续完成出票" : "Mock 支付"}</button>`);
    }
    if ([20, 30].includes(order.status)) {
      actions.push(`<button class="btn btn-secondary" type="button" data-action="change-order" data-order-id="${order.id}">${icon("calendar")}改签</button>`);
      actions.push(`<button class="btn btn-danger" type="button" data-action="refund-order" data-order-id="${order.id}">${icon("refund")}申请退票</button>`);
    }

    view.innerHTML = `
      <div class="page-stack">
        <section class="detail-panel">
          <div class="detail-head">
            <div>
              ${statusBadge(order.status, order.statusDesc)}
              <h2>${escapeHtml(order.movieName || "电影票")}</h2>
              <p>${escapeHtml(order.cinemaName || "")} ${order.hallName ? `· ${escapeHtml(order.hallName)}` : ""} · ${formatDateTime(order.startTime)}</p>
            </div>
            <div class="order-money"><strong>${money(order.payAmount)}</strong><span>订单实付</span></div>
          </div>
          ${countdown}
          <div class="detail-grid">
            <div class="detail-item"><span>订单号</span><strong>${escapeHtml(order.orderNo)}</strong></div>
            <div class="detail-item"><span>座位</span><strong>${escapeHtml(order.seatLabels)}</strong></div>
            <div class="detail-item"><span>场次结束</span><strong>${formatDateTime(order.endTime)}</strong></div>
            <div class="detail-item"><span>下单时间</span><strong>${formatDateTime(order.createdAt)}</strong></div>
            <div class="detail-item"><span>支付时间</span><strong>${formatDateTime(order.paidAt)}</strong></div>
            <div class="detail-item"><span>订单金额</span><strong>${money(order.totalAmount)}</strong></div>
          </div>
          ${(order.tickets || []).length ? `
            <div class="section-head" style="margin-top:22px"><div><h2>电子票</h2><p>每张票对应一个取票码，仅用于本项目演示。</p></div></div>
            <div class="ticket-list">
              ${order.tickets.map((ticket) => {
                const item = itemsBySeat.get(Number(ticket.seatId));
                return `<article class="ticket-card">
                  <div class="ticket-top">
                    <div><h3>${escapeHtml(item?.seatLabel || `座位 ${ticket.seatId}`)}</h3><p>${escapeHtml(order.movieName || "")} · ${formatDateTime(order.startTime)}</p></div>
                    <span class="ticket-price">${money(ticket.price)}</span>
                  </div>
                  <div class="ticket-stub">
                    <div><span>取票码</span><strong class="verify-code">${escapeHtml(ticket.verifyCode)}</strong></div>
                    <span class="status success">未核销</span>
                  </div>
                </article>`;
              }).join("")}
            </div>` : ""}
          ${actions.length ? `<div class="section-head" style="margin-top:22px"></div><div class="order-actions" style="justify-content:flex-start">${actions.join("")}</div>` : ""}
        </section>
        ${changes.length ? `
          <section class="data-panel">
            <div class="data-panel-head"><div><h2>改签记录</h2><p>保留原场次、新场次与补款信息</p></div></div>
            <div class="table-wrap">
              <table class="data-table">
                <thead><tr><th>新场次</th><th>新座位</th><th>差价</th><th>状态</th><th>时间</th></tr></thead>
                <tbody>${changes.map((change) => `
                  <tr>
                    <td>${change.newSessionId}</td>
                    <td>${escapeHtml(change.newSeatLabels)}</td>
                    <td>${money(change.diffAmount)}</td>
                    <td>${change.status === 1 ? statusBadge(70, "已生效") : change.status === 2 ? statusBadge(10, "待补款") : statusBadge(90, "已回滚")}</td>
                    <td>${formatDateTime(change.createdAt)}</td>
                  </tr>`).join("")}</tbody>
              </table>
            </div>
          </section>` : ""}
      </div>`;
    startCountdown(order.lockExpireAt, order.status === 10);
  }

  function startCountdown(expireAt, enabled) {
    window.clearInterval(state.countdownTimer);
    const node = $("#order-countdown");
    if (!enabled || !node) return;
    const expire = parseDate(expireAt);
    if (!expire || Number.isNaN(expire.getTime())) return;
    const tick = () => {
      const seconds = Math.max(0, Math.ceil((expire.getTime() - Date.now()) / 1000));
      const strong = $("strong", node);
      if (strong) strong.textContent = `${pad(Math.floor(seconds / 60))}:${pad(seconds % 60)}`;
      if (seconds === 0) {
        window.clearInterval(state.countdownTimer);
        showToast("锁座时间已到，正在刷新订单状态", "error");
        window.setTimeout(renderRoute, 800);
      }
    };
    tick();
    state.countdownTimer = window.setInterval(tick, 1000);
  }

  function openMockPay(orderId, orderNo) {
    openModal({
      title: "Mock 支付确认",
      subtitle: "仅用于毕业设计演示，不会发生真实资金扣款。",
      body: `
        <div class="mock-band">${icon("credit")}<div><strong>MOCK PAYMENT</strong><br>确认后将走与支付回调一致的订单状态机和出票流程。</div></div>
        <div class="detail-grid">
          <div class="detail-item"><span>订单号</span><strong>${escapeHtml(orderNo)}</strong></div>
          <div class="detail-item"><span>支付环境</span><strong>本地演示</strong></div>
        </div>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" type="button" data-action="confirm-pay" data-order-id="${orderId}" data-order-no="${escapeHtml(orderNo)}">${icon("check")}确认 Mock 支付</button>`
    });
  }

  async function confirmPay(button, orderNo) {
    setBusy(button, true, "支付处理中…");
    try {
      const message = await api(`/payment/${encodeURIComponent(orderNo)}/pay`, { method: "POST" });
      closeModal();
      showToast(message || "Mock 支付完成", "success");
      await renderRoute();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  function openCancelOrder(orderId) {
    openModal({
      title: "取消待支付订单",
      body: `<p class="muted">取消后会释放已锁定座位。该操作不可撤销。</p>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">保留订单</button>
        <button class="btn btn-danger" type="button" data-action="confirm-cancel" data-order-id="${orderId}">确认取消</button>`
    });
  }

  async function confirmCancel(button, orderId) {
    setBusy(button, true, "正在取消…");
    try {
      await api(`/order/${orderId}/cancel`, { method: "POST" });
      closeModal();
      showToast("订单已取消，座位释放任务已登记", "success");
      await renderRoute();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  function openRefund(orderId) {
    openModal({
      title: "申请退票",
      subtitle: "手续费按距开场时间阶梯计算，最终金额以服务端结果为准。",
      body: `
        <label class="field"><span>退票原因</span>
          <textarea id="refund-reason" placeholder="例如：临时有事">临时有事</textarea>
        </label>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-danger" type="button" data-action="confirm-refund" data-order-id="${orderId}">${icon("refund")}确认退票</button>`
    });
  }

  async function confirmRefund(button, orderId) {
    const reason = $("#refund-reason")?.value.trim() || "用户申请退票";
    setBusy(button, true, "正在退票…");
    try {
      const result = await api(`/order/${orderId}/refund?reason=${encodeURIComponent(reason)}`, { method: "POST" });
      closeModal();
      showToast(`退票完成，实退 ${money(result.refundAmount)}，手续费 ${money(result.fee)}`, "success");
      await renderRoute();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  async function openChange(orderId) {
    const order = await api(`/order/${orderId}`);
    const currentSession = await api(`/session/${order.sessionId}`);
    const dates = Array.from({ length: 8 }, (_, index) => dateKey(addDays(new Date(), index)));
    const [movies, cinemas, halls, groups] = await Promise.all([
      api("/movie/list"),
      api("/cinema/list"),
      api(`/cinema/${currentSession.cinemaId}/halls`),
      Promise.all(dates.map((date) => api(`/session/list?cinemaId=${currentSession.cinemaId}&date=${date}`).catch(() => [])))
    ]);
    const now = Date.now();
    const sessions = groups.flat()
      .filter((session) => session.status === 1 && !session.rebuilding)
      .filter((session) => parseDate(session.startTime)?.getTime() > now)
      .sort((a, b) => String(a.startTime).localeCompare(String(b.startTime)));
    const requiredSeats = (order.items || []).length || String(order.seatIds || "").split(",").filter(Boolean).length;
    state.change = {
      order,
      sessions,
      movies,
      cinemas,
      halls,
      requiredSeats,
      selectedSessionId: null,
      seatMap: null,
      selectedSeatIds: new Map(),
      result: null
    };
    renderChangeModal();
  }

  function renderChangeModal() {
    if (!state.change) return;
    const change = state.change;
    if (change.result) {
      const result = change.result;
      openModal({
        title: "改签结果",
        body: `
          <div class="health-band ${result.needPay ? "unhealthy" : "healthy"}">
            ${icon(result.needPay ? "clock" : "check")}
            <div><strong>${result.needPay ? "改签座位已锁定，待补款" : "改签已生效"}</strong>
            <span>${escapeHtml(result.message || "")}${result.needPay ? `，补款截止 ${formatDateTime(result.payExpireAt)}` : ""}</span></div>
          </div>
          <div class="detail-grid">
            <div class="detail-item"><span>订单号</span><strong>${escapeHtml(result.orderNo)}</strong></div>
            <div class="detail-item"><span>${result.needPay ? "补款金额" : "改签差额"}</span><strong>${money(result.diffAmount)}</strong></div>
          </div>`,
        actions: result.needPay
          ? `<button class="btn btn-secondary" type="button" data-action="close-modal">稍后处理</button>
             <button class="btn btn-primary" type="button" data-action="confirm-change-pay" data-change-id="${result.changeId}">${icon("credit")}Mock 补款</button>`
          : `<button class="btn btn-primary" type="button" data-action="close-modal">完成</button>`
      });
      return;
    }
    const options = change.sessions.map((session) => {
      const movie = change.movies.find((item) => Number(item.id) === Number(session.movieId));
      const hall = change.halls.find((item) => Number(item.id) === Number(session.hallId));
      return `<button class="change-session ${Number(change.selectedSessionId) === Number(session.id) ? "active" : ""}"
        type="button" data-action="change-session" data-session-id="${session.id}">
        <strong>${escapeHtml(movie?.name || `影片 ${session.movieId}`)}</strong>
        <span>${formatDateTime(session.startTime)} · ${escapeHtml(hall?.name || "影厅")}</span>
      </button>`;
    }).join("");
    const selectedHall = change.halls.find((hall) => Number(hall.id) === Number(change.seatMap?.hallId))
      || change.halls.find((hall) => change.sessions.some((session) => (
        Number(session.id) === Number(change.selectedSessionId)
        && Number(session.hallId) === Number(hall.id)
      )));
    const seatArea = change.seatMap
      ? `<div class="seat-stage">
          <div class="seat-stage-head"><div><h3>选择 ${change.requiredSeats} 个新座位</h3><p>新座位会先锁定，再释放原座位。</p></div></div>
          <div class="screen-wrap" ${screenStageStyle(selectedHall)}>
            <div class="screen"></div>
            <span class="screen-label">SCREEN · ${escapeHtml(formatScreenSize(selectedHall))}</span>
          </div>
          <div class="seat-scroll"><div class="seat-map">${seatMapHtml(change.seatMap, change.selectedSeatIds, "toggle-change-seat")}</div></div>
          <div class="change-summary">
            <div><span>已选 ${change.selectedSeatIds.size} / ${change.requiredSeats} 座</span><strong>${change.selectedSeatIds.size === change.requiredSeats ? "可以提交改签" : "请选择相同数量的座位"}</strong></div>
          </div>
        </div>`
      : `<div class="empty-state">${icon("chair")}<strong>先选择新场次</strong><p>随后会载入该场次的实时座位图。</p></div>`;
    openModal({
      title: "改签",
      subtitle: "新座位先锁定成功，再释放原座位；差额为正时需要 Mock 补款。",
      wide: true,
      body: `
        <div class="change-layout">
          <div class="change-options">
            ${options || emptyHtml("暂无可改签场次", "请先由管理员发布未来场次。", "calendar")}
          </div>
          <div class="change-seat-area">${seatArea}</div>
        </div>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" id="change-submit" type="button" data-action="submit-change"
          ${change.seatMap && change.selectedSeatIds.size === change.requiredSeats ? "" : "disabled"}>${icon("calendar")}提交改签</button>`
    });
  }

  async function selectChangeSession(button, sessionId) {
    if (!state.change) return;
    setBusy(button, true, "载入座位…");
    try {
      const seatMap = await api(`/session/${sessionId}/seatmap?need=${state.change.requiredSeats}`);
      state.change.selectedSessionId = Number(sessionId);
      state.change.seatMap = seatMap;
      state.change.selectedSeatIds.clear();
      renderChangeModal();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  function toggleChangeSeat(seatId) {
    if (!state.change?.seatMap) return;
    let seat = null;
    for (const row of state.change.seatMap.rows) {
      const found = row.seats.find((item) => Number(item.seatId) === Number(seatId));
      if (found) {
        seat = found;
        break;
      }
    }
    if (!seat || seat.status !== 0) {
      showToast("该座位不可选", "error");
      return;
    }
    if (state.change.selectedSeatIds.has(Number(seatId))) {
      state.change.selectedSeatIds.delete(Number(seatId));
    } else {
      if (state.change.selectedSeatIds.size >= state.change.requiredSeats) {
        showToast(`本次改签需要选择 ${state.change.requiredSeats} 个座位`, "error");
        return;
      }
      state.change.selectedSeatIds.set(Number(seatId), true);
    }
    renderChangeModal();
  }

  async function submitChange(button) {
    if (!state.change?.selectedSessionId || !state.change.selectedSeatIds.size) return;
    setBusy(button, true, "正在改签…");
    try {
      const result = await api("/order/change", {
        method: "POST",
        body: {
          orderId: state.change.order.id,
          newSessionId: state.change.selectedSessionId,
          newSeatIds: [...state.change.selectedSeatIds.keys()]
        }
      });
      state.change.result = result;
      renderChangeModal();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  async function confirmChangePay(button, changeId) {
    setBusy(button, true, "补款处理中…");
    try {
      const result = await api(`/order/change/${changeId}/pay`, { method: "POST" });
      showToast(result.message || "改签补款完成", "success");
      closeModal();
      await renderRoute();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  function dashboardTrendHtml(dashboard) {
    const points = Array.isArray(dashboard.dailyTrend) ? dashboard.dailyTrend : [];
    if (!points.length) {
      return emptyHtml("暂无趋势数据", "产生订单后会显示最近七天的订单与收入变化。", "calendar");
    }
    const orderMax = Math.max(1, ...points.map((point) => Number(point.orderCount) || 0));
    const incomeMax = Math.max(1, ...points.map((point) => Number(point.income) || 0));
    return `
      <div class="dashboard-trend" data-dashboard-trend>
        ${points.map((point) => {
          const orders = Math.max(0, Number(point.orderCount) || 0);
          const income = Math.max(0, Number(point.income) || 0);
          const orderHeight = Math.max(3, Math.round((orders / orderMax) * 100));
          const incomeHeight = Math.max(3, Math.round((income / incomeMax) * 100));
          const date = point.date ? new Date(`${point.date}T12:00:00`) : null;
          const dateLabel = date && !Number.isNaN(date.getTime()) ? `${pad(date.getMonth() + 1)}/${pad(date.getDate())}` : "-";
          return `
            <div class="dashboard-trend-day">
              <div class="dashboard-trend-bars">
                <span class="dashboard-trend-bar is-order" style="height:${orderHeight}%" title="${escapeHtml(point.date)} · ${orders} 单"></span>
                <span class="dashboard-trend-bar is-income" style="height:${incomeHeight}%" title="${escapeHtml(point.date)} · ${money(income)}"></span>
              </div>
              <strong>${dateLabel}</strong>
              <span>${orders} 单</span>
              <small>${money(income)}</small>
            </div>`;
        }).join("")}
      </div>
      <div class="dashboard-chart-legend">
        <span><i class="is-order"></i>订单量</span>
        <span><i class="is-income"></i>实收金额</span>
      </div>`;
  }

  function dashboardStatusHtml(dashboard) {
    const distribution = Array.isArray(dashboard.statusDistribution) ? dashboard.statusDistribution : [];
    const total = distribution.reduce((sum, item) => sum + (Number(item.count) || 0), 0);
    if (!distribution.length) {
      return emptyHtml("暂无订单状态", "订单生成后会在这里显示状态分布。", "bag");
    }
    return `
      <div class="dashboard-status-list" data-dashboard-status>
        ${distribution.map((item) => {
          const count = Number(item.count) || 0;
          const percent = total ? (count / total) * 100 : 0;
          return `
            <div class="dashboard-status-row status-tone-${Number(item.status) || 0}">
              <div><strong>${escapeHtml(item.label || `状态 ${item.status}`)}</strong><span>${count} 单 · ${percent.toFixed(1)}%</span></div>
              <span class="dashboard-status-track"><i style="width:${Math.max(count ? 3 : 0, percent).toFixed(2)}%"></i></span>
            </div>`;
        }).join("")}
      </div>`;
  }

  async function renderAdminDashboard() {
    const [dashboard, report] = await Promise.all([
      api("/order/admin/dashboard"),
      api("/order/admin/reconcile/issues")
    ]);
    const issues = Array.isArray(report.issues) ? report.issues : [];
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro">
          <div><h2>影院运营看板</h2><p>今日经营、七日趋势、资源规模与一致性检查在同一视图汇总。</p></div>
          <button class="btn btn-primary" type="button" data-action="repair-issue" data-repair-type="BITMAP_REBUILD">${icon("refresh")}重建座位位图</button>
        </section>
        <div class="metric-grid">
          <article class="metric metric-orders"><div class="metric-label"><span>今日订单</span>${icon("bag")}</div><strong>${dashboard.todayOrderCount || 0}</strong><small>累计订单 ${dashboard.orderCount || 0} 单</small></article>
          <article class="metric metric-revenue"><div class="metric-label"><span>今日实收</span>${icon("credit")}</div><strong>${money(dashboard.todayIncome)}</strong><small>今日场次 ${dashboard.todaySessionCount || 0} 场</small></article>
          <article class="metric metric-sessions"><div class="metric-label"><span>平均客单价</span>${icon("ticket")}</div><strong>${money(dashboard.averageOrderValue)}</strong><small>有效支付订单 ${dashboard.paidOrderCount || 0} 单</small></article>
          <article class="metric metric-sessions"><div class="metric-label"><span>未来 7 天场次</span>${icon("calendar")}</div><strong>${dashboard.futureSevenDaySessionCount || 0}</strong><small>含已发布待开场场次</small></article>
          <article class="metric metric-orders"><div class="metric-label"><span>影院数量</span>${icon("building")}</div><strong>${dashboard.cinemaCount || 0}</strong><small>当前运营网点</small></article>
          <article class="metric metric-orders"><div class="metric-label"><span>影厅数量</span>${icon("grid")}</div><strong>${dashboard.hallCount || 0}</strong><small>普通、情侣与特效厅</small></article>
          <article class="metric metric-orders"><div class="metric-label"><span>影片数量</span>${icon("film")}</div><strong>${dashboard.movieCount || 0}</strong><small>片库累计收录</small></article>
          <article class="metric metric-revenue"><div class="metric-label"><span>累计实收</span>${icon("dashboard")}</div><strong>${money(dashboard.grossIncome)}</strong><small>累计退款 ${money(dashboard.refundAmount)}</small></article>
        </div>
        <div class="dashboard-analytics-grid">
          <section class="data-panel dashboard-trend-panel">
            <div class="data-panel-head">
              <div><h2>近 7 日经营趋势</h2><p>按订单创建日期汇总订单量与有效实收。</p></div>
              <span class="dashboard-generated">更新于 ${formatDateTime(dashboard.generatedAt)}</span>
            </div>
            <div class="data-panel-body">${dashboardTrendHtml(dashboard)}</div>
          </section>
          <section class="data-panel dashboard-status-panel">
            <div class="data-panel-head"><div><h2>订单状态分布</h2><p>识别待支付、退票与改签等状态占比。</p></div></div>
            <div class="data-panel-body">${dashboardStatusHtml(dashboard)}</div>
          </section>
        </div>
        <section class="health-band ${report.healthy ? "healthy" : "unhealthy"}">
          ${icon(report.healthy ? "shield" : "alert")}
          <div><strong>${report.healthy ? "业务数据一致" : "发现需处理的对账事件"}</strong>
          <span>最近检查 ${formatDateTime(report.checkedAt)} · 待释放任务 ${dashboard.pendingReleaseTasks} · 待处理退款 ${dashboard.pendingRefundRecords}</span></div>
          <a class="btn btn-secondary btn-small health-band-action" href="#/admin/reconcile">查看详情</a>
        </section>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>对账事件</h2><p>异常不是统计数字，需执行具体修复动作。</p></div></div>
          ${issues.length ? `
            <div class="table-wrap"><table class="data-table">
              <thead><tr><th>级别</th><th>类型</th><th>订单</th><th>说明</th><th></th></tr></thead>
              <tbody>${issues.slice(0, 8).map((issue) => `
                <tr>
                  <td>${statusBadge(issue.severity === "CRITICAL" ? 90 : 10, issue.severity)}</td>
                  <td class="table-primary">${escapeHtml(issue.type)}</td>
                  <td>${escapeHtml(issue.orderNo || issue.affectedId)}</td>
                  <td>${escapeHtml(issue.reason)}</td>
                  <td>${issue.repairType ? repairButton(issue) : "-"}</td>
                </tr>`).join("")}</tbody>
            </table></div>` : `<div class="data-panel-body">${emptyHtml("当前没有对账事件", "订单、票根、座位释放任务状态一致。", "shield")}</div>`}
        </section>
      </div>`;
  }

  function repairButton(issue) {
    const taskId = issue.type === "SEAT_RELEASE_FAILED" ? ` data-task-id="${escapeHtml(issue.affectedId)}"` : "";
    const orderNo = issue.orderNo ? ` data-order-no="${escapeHtml(issue.orderNo)}"` : "";
    return `<button class="btn btn-secondary btn-small" type="button" data-action="repair-issue"
      data-repair-type="${escapeHtml(issue.repairType)}"${orderNo}${taskId}>${icon("edit")}修复</button>`;
  }

  async function renderAdminMovies() {
    const movies = await api("/movie/list?onShelfOnly=false");
    const onShelfCount = movies.filter((movie) => movie.status === 1).length;
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro">
          <div><h2>影片目录</h2><p>维护海报、类型、评分、语言、主创、剧情简介与上架状态。</p></div>
          <div class="page-intro-meta"><strong>${onShelfCount}</strong><span>部影片可排片</span></div>
        </section>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>全部影片</h2><p>共 ${movies.length} 部，下架影片不会出现在购票页和排片影片列表中。</p></div></div>
          ${movies.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>影片</th><th>类型 / 评分</th><th>语言 / 地区</th><th>主创</th><th>片长 / 上映</th><th>状态</th><th></th></tr></thead>
            <tbody>${movies.map((movie) => `
              <tr>
                <td>
                  <div class="movie-admin-cell">
                    <img class="poster-thumb" src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie.name)}海报" loading="lazy">
                    <div><span class="table-primary">${escapeHtml(movie.name)}</span><span class="table-secondary">ID ${movie.id}</span></div>
                  </div>
                </td>
                <td><span class="table-primary">${escapeHtml(movie.genre || "未分类")}</span><span class="table-secondary">${escapeHtml(ratingText(movie))}</span></td>
                <td><span class="table-primary">${escapeHtml(movie.language || "-")}</span><span class="table-secondary">${escapeHtml(movie.country || "-")}</span></td>
                <td><span class="cell-clamp">${escapeHtml(actorText(movie))}</span></td>
                <td><span class="table-primary">${escapeHtml(movie.durationMinutes)} 分钟</span><span class="table-secondary">${escapeHtml(movie.releaseDate || "未设置上映日期")}</span></td>
                <td>${movie.status === 1 ? statusBadge(30, "已上架") : statusBadge(90, "已下架")}</td>
                <td><div class="table-actions">
                  <button class="btn btn-secondary btn-small" type="button" data-action="edit-movie" data-movie-id="${movie.id}">${icon("edit")}编辑</button>
                  <button class="btn btn-secondary btn-small" type="button" data-action="toggle-movie" data-movie-id="${movie.id}" data-status="${movie.status}">${icon("power")}${movie.status === 1 ? "下架" : "上架"}</button>
                  ${movie.status === 1 ? `<a class="btn btn-secondary btn-small" href="#/admin/schedules?movieId=${movie.id}">${icon("calendar")}去排片</a>` : ""}
                </div></td>
              </tr>`).join("")}</tbody>
          </table></div>` : `<div class="data-panel-body">${emptyHtml("暂无影片", "点击右上角新增第一部影片。")}</div>`}
        </section>
      </div>`;
  }

  async function openMovieEditor(movieId) {
    const movie = movieId ? await api(`/movie/${movieId}`) : null;
    openModal({
      title: movie ? "编辑影片" : "新增影片",
      subtitle: "保存后可在排片管理中选择该影片。海报上传限制为 PNG、JPEG 或 WebP，最大 5MB。",
      wide: true,
      body: `
        <form id="movie-form" class="movie-editor-form" data-movie-id="${movie?.id || ""}">
          <div class="movie-editor-layout">
            <aside class="poster-editor">
              <div class="poster-editor-preview" id="movie-poster-preview">${posterPreviewHtml(movie?.posterUrl || "", movie?.name || "")}</div>
              <input type="hidden" name="posterUrl" id="movie-poster-url" value="${escapeHtml(movie?.posterUrl || "")}">
              <label class="btn btn-secondary btn-wide poster-upload">
                ${icon("plus")}<span>上传海报</span>
                <input id="movie-poster-file" type="file" accept="image/png,image/jpeg,image/webp" hidden>
              </label>
              <button class="btn btn-text poster-remove" id="remove-movie-poster" type="button" data-action="remove-movie-poster" ${movie?.posterUrl ? "" : "hidden"}>${icon("x")}移除海报</button>
              <p class="poster-editor-note" id="movie-poster-status">支持竖版海报，建议比例 2:3。</p>
            </aside>
            <div class="movie-editor-fields">
              <div class="form-grid">
                <label class="field full"><span>影片名称</span><input name="name" required maxlength="64" value="${escapeHtml(movie?.name || "")}"></label>
                <label class="field"><span>影片类型</span><input name="genre" maxlength="64" placeholder="科幻 / 冒险" value="${escapeHtml(movie?.genre || "")}"></label>
                <label class="field"><span>片长（分钟）</span><input name="durationMinutes" type="number" min="1" max="600" required value="${movie?.durationMinutes || 120}"></label>
                <label class="field"><span>评分（0-10）</span><input name="rating" type="number" min="0" max="10" step="0.1" value="${movie?.rating == null ? "" : escapeHtml(movie.rating)}"></label>
                <label class="field"><span>上映日期</span><input name="releaseDate" type="date" value="${escapeHtml(movie?.releaseDate || dateKey(new Date()))}"></label>
                <label class="field"><span>语言</span><input name="language" maxlength="32" placeholder="普通话" value="${escapeHtml(movie?.language || "")}"></label>
                <label class="field"><span>制片地区</span><input name="country" maxlength="64" placeholder="中国大陆" value="${escapeHtml(movie?.country || "")}"></label>
                <label class="field"><span>导演</span><input name="director" maxlength="64" value="${escapeHtml(movie?.director || "")}"></label>
                <label class="field"><span>上架状态</span><select name="status">
                  <option value="1" ${movie?.status !== 0 ? "selected" : ""}>上架，可排片</option>
                  <option value="0" ${movie?.status === 0 ? "selected" : ""}>下架，不参与排片</option>
                </select></label>
                <label class="field full"><span>主要演员</span><input name="actors" maxlength="255" placeholder="演员姓名，可用顿号分隔" value="${escapeHtml(movie?.actors || "")}"></label>
                <label class="field full"><span>剧情简介</span><textarea name="synopsis" rows="6" maxlength="1000" placeholder="用于购票详情和影片介绍">${escapeHtml(movie?.synopsis || "")}</textarea></label>
              </div>
            </div>
          </div>
        </form>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" type="submit" form="movie-form">${icon("check")}保存影片</button>`
    });
    $("#movie-poster-file")?.addEventListener("change", uploadMoviePoster);
    $("#movie-form [name='name']")?.addEventListener("input", (event) => {
      const posterUrl = $("#movie-poster-url")?.value || "";
      const preview = $("#movie-poster-preview img");
      if (preview) preview.alt = `${event.target.value.trim() || "影片"}海报`;
      if (!posterUrl) updateMoviePosterPreview("", event.target.value.trim());
    });
  }

  async function saveMovie(form) {
    const data = Object.fromEntries(new FormData(form));
    const movieId = Number(form.dataset.movieId) || null;
    const payload = {
      name: String(data.name || "").trim(),
      genre: String(data.genre || "").trim(),
      durationMinutes: Number(data.durationMinutes),
      rating: data.rating === "" ? null : Number(data.rating),
      releaseDate: data.releaseDate || null,
      language: String(data.language || "").trim(),
      country: String(data.country || "").trim(),
      director: String(data.director || "").trim(),
      actors: String(data.actors || "").trim(),
      synopsis: String(data.synopsis || "").trim(),
      posterUrl: String(data.posterUrl || "").trim(),
      status: Number(data.status)
    };
    const path = movieId ? `/movie/${movieId}` : "/movie";
    await api(path, { method: movieId ? "PUT" : "POST", body: payload });
    closeModal();
    showToast(movieId ? "影片资料已更新" : "影片已创建", "success");
    await renderRoute();
  }

  async function uploadMoviePoster(event) {
    const input = event.currentTarget;
    const file = input.files?.[0];
    if (!file) return;
    const status = $("#movie-poster-status");
    const movieName = $("#movie-form [name='name']")?.value || "";
    input.disabled = true;
    if (status) status.textContent = "正在校验并上传海报…";
    try {
      const formData = new FormData();
      formData.append("file", file);
      const posterUrl = await api("/movie/poster", { method: "POST", body: formData });
      updateMoviePosterPreview(posterUrl, movieName);
      if (status) status.textContent = "海报上传成功，保存影片后生效。";
      showToast("海报已上传", "success");
    } catch (error) {
      if (status) status.textContent = "上传失败，请检查图片格式和大小。";
      showToast(error.message || "海报上传失败", "error");
    } finally {
      input.disabled = false;
      input.value = "";
    }
  }

  async function renderAdminVenues() {
    const cinemas = await api("/cinema/list");
    if (!state.adminCinemaId || !cinemas.some((cinema) => Number(cinema.id) === Number(state.adminCinemaId))) {
      state.adminCinemaId = Number(cinemas[0]?.id || 0);
    }
    const halls = state.adminCinemaId ? await api(`/cinema/${state.adminCinemaId}/halls?includeInactive=true`) : [];
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro"><div><h2>影院与影厅</h2><p>维护放映资源，按真实影厅绘制座位、过道、情侣区与无障碍区，系统自动完成 A/B/C 价格分区。</p></div></section>
        <div class="two-column">
          <section class="data-panel">
            <div class="data-panel-head"><div><h2>新建影院</h2><p>影院是排片、场次和票务的归属单位。</p></div></div>
            <div class="data-panel-body">
              <form id="cinema-form" class="form-grid">
                <label class="field full"><span>影院名称</span><input name="name" required maxlength="64" placeholder="星河影城（门店名）"></label>
                <label class="field"><span>城市编码</span><input name="cityCode" required maxlength="16" value="360100"></label>
                <label class="field"><span>清场分钟</span><input name="cleanupMinutes" type="number" min="0" max="120" value="15"></label>
                <label class="field full"><span>地址</span><input name="address" required maxlength="255"></label>
                <div class="field full"><button class="btn btn-primary" type="submit">${icon("plus")}创建影院</button></div>
              </form>
            </div>
          </section>
          <section class="data-panel">
            <div class="data-panel-head"><div><h2>新建影厅</h2><p>先确定行列网格，再用画笔标出真实座位与过道。</p></div></div>
            <div class="data-panel-body">
              <form id="hall-form" class="form-grid hall-form">
                <label class="field full"><span>所属影院</span><select name="cinemaId">${cinemas.map((cinema) => `<option value="${cinema.id}" ${Number(cinema.id) === state.adminCinemaId ? "selected" : ""}>${escapeHtml(cinema.name)}</option>`).join("")}</select></label>
                <label class="field"><span>影厅名称</span><input name="name" required maxlength="32" placeholder="5号厅"></label>
                <label class="field"><span>厅型</span><select name="hallType" id="hall-layout-type"><option value="1">普通</option><option value="2">情侣</option><option value="3">IMAX</option><option value="4">杜比</option></select></label>
                <label class="field"><span>行数</span><input name="rowCount" id="hall-layout-rows" type="number" min="1" max="40" value="10"></label>
                <label class="field"><span>列数</span><input name="colCount" id="hall-layout-cols" type="number" min="1" max="64" value="20"></label>
                <label class="field"><span>银幕宽度（米）</span><input name="screenWidthMeters" type="number" min="2" max="40" step="0.1" required value="16"></label>
                <label class="field"><span>银幕高度（米）</span><input name="screenHeightMeters" type="number" min="1" max="20" step="0.1" required value="7"></label>
                <div class="field full hall-layout-editor">
                  <input type="hidden" name="layoutJson" id="hall-layout-json">
                  <div class="hall-layout-head">
                    <div>
                      <span class="field-label">座位布局</span>
                      <p id="hall-layout-summary">正在生成布局…</p>
                    </div>
                    <div class="layout-templates" aria-label="布局模板">
                      <button class="btn btn-secondary btn-small" type="button" data-hall-template="standard">${icon("grid")}标准厅</button>
                      <button class="btn btn-secondary btn-small" type="button" data-hall-template="aisle">${icon("columns")}含过道</button>
                      <button class="btn btn-secondary btn-small" type="button" data-hall-template="couple">${icon("heart")}情侣后排</button>
                    </div>
                  </div>
                  <div class="paint-palette" aria-label="座位画笔">
                    <button class="paint-option active" type="button" data-hall-paint="1">${icon("chair")}普通</button>
                    <button class="paint-option" type="button" data-hall-paint="2">${icon("heart")}情侣</button>
                    <button class="paint-option" type="button" data-hall-paint="3">${icon("accessibility")}无障碍</button>
                    <button class="paint-option" type="button" data-hall-paint="4">${icon("alert")}损坏</button>
                    <button class="paint-option" type="button" data-hall-paint="0">${icon("more")}过道</button>
                  </div>
                  <div class="layout-grid-scroll">
                    <div class="layout-grid" id="hall-layout-grid"></div>
                  </div>
                  <div class="layout-stats" id="hall-layout-stats"></div>
                </div>
                <div class="field full"><button class="btn btn-primary" type="submit">${icon("plus")}创建影厅与座位</button></div>
              </form>
            </div>
          </section>
        </div>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>放映资源</h2><p>选择影院查看影厅</p></div>
            <select class="control" id="admin-cinema-select">${cinemas.map((cinema) => `<option value="${cinema.id}" ${Number(cinema.id) === state.adminCinemaId ? "selected" : ""}>${escapeHtml(cinema.name)}</option>`).join("")}</select>
          </div>
          ${cinemas.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>影院</th><th>城市</th><th>地址</th><th>清场</th><th>状态</th><th></th></tr></thead>
            <tbody>${cinemas.map((cinema) => `<tr>
              <td class="table-primary">${escapeHtml(cinema.name)}</td>
              <td>${escapeHtml(cinema.cityCode || "-")}</td>
              <td>${escapeHtml(cinema.address)}</td>
              <td>${cinema.cleanupMinutes} 分钟</td>
              <td>${cinema.status === 1 ? statusBadge(30, "营业中") : statusBadge(90, "已停业")}</td>
              <td><div class="table-actions">
                <button class="btn btn-secondary btn-small" type="button" data-action="edit-cinema" data-cinema-id="${cinema.id}">${icon("edit")}编辑</button>
                <button class="btn btn-secondary btn-small" type="button" data-action="toggle-cinema" data-cinema-id="${cinema.id}" data-status="${cinema.status}">${icon("power")}${cinema.status === 1 ? "停业" : "恢复营业"}</button>
              </div></td>
            </tr>`).join("")}</tbody>
          </table></div>` : ""}
          <div class="data-panel-head"><div><h2>${escapeHtml(cinemas.find((item) => Number(item.id) === state.adminCinemaId)?.name || "影厅")}</h2><p>共 ${halls.length} 个影厅</p></div></div>
          ${halls.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>影厅</th><th>厅型</th><th>银幕尺寸</th><th>布局网格</th><th>实际座位</th><th>状态</th><th></th></tr></thead>
            <tbody>${halls.map((hall) => `<tr>
              <td class="table-primary">${escapeHtml(hall.name)}</td>
              <td>${hallTypeName(hall.hallType)}</td>
              <td><span class="table-primary">${escapeHtml(formatScreenSize(hall, "待配置"))}</span></td>
              <td><span class="table-primary">${hall.rowCount} 排 × ${hall.colCount} 列</span><span class="table-secondary">${hall.layoutLocked ? "已有场次，布局已锁定" : `位图容量 ${hall.rowCount * hall.colCount}`}</span></td>
              <td><span class="table-primary">${hall.actualSeatCount ?? hall.rowCount * hall.colCount} 座</span><span class="table-secondary">按真实布局统计</span></td>
              <td>${hall.status === 1 ? statusBadge(30, "启用") : statusBadge(90, "停用")}</td>
              <td><div class="table-actions">
                <button class="btn btn-secondary btn-small" type="button" data-action="view-hall-layout" data-hall-id="${hall.id}">${icon("grid")}查看布局</button>
                <button class="btn btn-secondary btn-small" type="button" data-action="edit-hall" data-hall-id="${hall.id}">${icon("edit")}编辑</button>
                ${hall.status === 1 ? `<a class="btn btn-secondary btn-small" href="#/admin/schedules?hallId=${hall.id}">${icon("calendar")}去排片</a>` : ""}
                <button class="btn btn-secondary btn-small" type="button" data-action="toggle-hall" data-hall-id="${hall.id}" data-status="${hall.status}">${icon("power")}${hall.status === 1 ? "停用" : "启用"}</button>
              </div></td>
            </tr>`).join("")}</tbody>
          </table></div>` : `<div class="data-panel-body">${emptyHtml("该影院暂无影厅", "使用上方表单创建影厅。", "building")}</div>`}
        </section>
      </div>`;
    setupHallLayoutDesigner();
    $("#admin-cinema-select")?.addEventListener("change", (event) => {
      state.adminCinemaId = Number(event.target.value);
      renderRoute();
    });
  }

  function setupHallLayoutDesigner(options = {}) {
    const form = options.form || $("#hall-form");
    const grid = options.grid || $("#hall-layout-grid");
    if (!form || !grid) return;
    const rowInput = options.rowInput || $("#hall-layout-rows", form);
    const colInput = options.colInput || $("#hall-layout-cols", form);
    const hallTypeInput = options.hallTypeInput || $("#hall-layout-type", form);
    const hidden = options.hidden || $("#hall-layout-json", form);
    const stats = options.stats || $("#hall-layout-stats", form);
    const summary = options.summary || $("#hall-layout-summary", form);
    const initialSeats = Array.isArray(options.initialSeats) ? options.initialSeats : [];
    const sparse = initialSeats.length > 0;
    const locked = Boolean(options.locked);
    let cells = new Map();
    let areas = new Map(initialSeats
      .filter((seat) => seat?.areaCode)
      .map((seat) => [`${Number(seat.rowNo)}:${Number(seat.colNo)}`, String(seat.areaCode).toUpperCase()]));
    let paintType = 1;
    let drawing = false;

    const defaultType = () => Number(hallTypeInput?.value) === 2 ? 2 : 1;
    const keyOf = (row, col) => `${row}:${col}`;
    const clampInt = (value, min, max) => Math.min(max, Math.max(min, Number(value) || min));

    const updateMetrics = () => {
      const rows = clampInt(rowInput?.value, 1, 40);
      const cols = clampInt(colInput?.value, 1, 64);
      const counts = { 1: 0, 2: 0, 3: 0, 4: 0, 0: 0 };
      for (let row = 1; row <= rows; row++) {
        for (let col = 1; col <= cols; col++) {
          counts[cells.get(keyOf(row, col)) ?? 0] += 1;
        }
      }
      const seatCount = counts[1] + counts[2] + counts[3] + counts[4];
      const layout = [];
      for (let row = 1; row <= rows; row++) {
        for (let col = 1; col <= cols; col++) {
          const type = cells.get(keyOf(row, col)) ?? 0;
          if (type !== 0) {
            const areaCode = areas.get(keyOf(row, col));
            layout.push({ rowNo: row, colNo: col, seatType: type, ...(areaCode ? { areaCode } : {}) });
          }
        }
      }
      if (hidden) hidden.value = JSON.stringify(layout);
      if (summary) summary.textContent = `${rows} 排 × ${cols} 列 · 实际 ${seatCount} 个座位 · ${counts[0]} 个过道位`;
      if (stats) {
        stats.innerHTML = [
          ["普通", counts[1], "normal"],
          ["情侣", counts[2], "couple"],
          ["无障碍", counts[3], "accessible"],
          ["损坏", counts[4], "broken"],
          ["过道", counts[0], "aisle"]
        ].map(([label, value, tone]) => `<span class="layout-stat ${tone}"><strong>${value}</strong>${label}</span>`).join("");
      }
    };

    const cellClass = (type) => {
      if (type === 0) return "layout-cell is-aisle";
      return `layout-cell seat-type-${type}`;
    };

    const render = () => {
      const rows = clampInt(rowInput?.value, 1, 40);
      const cols = clampInt(colInput?.value, 1, 64);
      rowInput.value = rows;
      colInput.value = cols;
      grid.style.setProperty("--layout-cols", cols);
      const next = new Map();
      const html = [];
      for (let row = 1; row <= rows; row++) {
        for (let col = 1; col <= cols; col++) {
          const key = keyOf(row, col);
          const type = cells.has(key) ? cells.get(key) : (sparse ? 0 : defaultType());
          next.set(key, type);
          html.push(`<button class="${cellClass(type)}" type="button" data-layout-row="${row}" data-layout-col="${col}" aria-label="${row}排${col}列 ${type === 0 ? "过道" : seatTypeName(type)}"></button>`);
        }
      }
      cells = next;
      grid.innerHTML = html.join("");
      updateMetrics();
    };

    const paintCell = (node, type) => {
      if (!node) return;
      const row = Number(node.dataset.layoutRow);
      const col = Number(node.dataset.layoutCol);
      cells.set(keyOf(row, col), type);
      if (type === 0) areas.delete(keyOf(row, col));
      node.className = cellClass(type);
      node.setAttribute("aria-label", `${row}排${col}列 ${type === 0 ? "过道" : seatTypeName(type)}`);
      updateMetrics();
    };

    const applyTemplate = (template) => {
      const rows = clampInt(rowInput?.value, 1, 40);
      const cols = clampInt(colInput?.value, 1, 64);
      const baseType = defaultType();
      const sideAisleLeft = Math.max(2, Math.round(cols * 0.23));
      const sideAisleRight = Math.min(cols - 1, cols - sideAisleLeft + 1);
      const centerLeft = Math.floor(cols / 2);
      const centerRight = Math.min(cols, centerLeft + 1);
      const maxFrontInset = Math.max(1, Math.round(cols * 0.16));
      cells = new Map();
      areas = new Map();
      for (let row = 1; row <= rows; row++) {
        const frontInset = row === 1
          ? maxFrontInset
          : row === 2
            ? Math.max(1, maxFrontInset - 1)
            : row === 3
              ? Math.max(1, Math.round(maxFrontInset / 2))
              : row === 4
                ? Math.max(0, Math.round(maxFrontInset / 3))
                : 0;
        const rowStart = 1 + frontInset;
        const rowEnd = cols - frontInset;
        for (let col = 1; col <= cols; col++) {
          let type = baseType;
          if (col < rowStart || col > rowEnd) {
            type = 0;
          } else if (template === "standard") {
            if (col === sideAisleLeft || col === sideAisleRight) type = 0;
          } else if (template === "aisle") {
            if (col === centerLeft || col === centerRight) type = 0;
          } else if (template === "couple") {
            if (col === centerLeft || col === centerRight) type = 0;
            if (row >= Math.ceil(rows * 0.65)) type = 2;
            if (row === rows && (col === rowStart || col === rowEnd)) type = 3;
            if (row === rows - 1 && col === rowStart + 1) type = 4;
          }
          cells.set(keyOf(row, col), type);
        }
      }
      render();
    };

    grid.addEventListener("pointerdown", (event) => {
      if (locked) return;
      const node = event.target.closest("[data-layout-row]");
      if (!node) return;
      event.preventDefault();
      drawing = true;
      paintCell(node, paintType);
      window.addEventListener("pointerup", () => { drawing = false; }, { once: true });
      window.addEventListener("pointercancel", () => { drawing = false; }, { once: true });
    });
    grid.addEventListener("pointerover", (event) => {
      if (locked) return;
      if (!drawing) return;
      paintCell(event.target.closest("[data-layout-row]"), paintType);
    });
    grid.addEventListener("click", (event) => {
      if (locked) return;
      if (event.detail !== 0) return;
      paintCell(event.target.closest("[data-layout-row]"), paintType);
    });
    $$(".paint-option", form).forEach((button) => {
      button.addEventListener("click", () => {
        if (locked) return;
        paintType = Number(button.dataset.hallPaint);
        $$(".paint-option", form).forEach((item) => item.classList.toggle("active", item === button));
      });
    });
    $$("[data-hall-template]", form).forEach((button) => {
      button.addEventListener("click", () => {
        if (!locked) applyTemplate(button.dataset.hallTemplate);
      });
    });
    rowInput?.addEventListener("change", () => {
      if (!locked) render();
    });
    colInput?.addEventListener("change", () => {
      if (!locked) render();
    });
    hallTypeInput?.addEventListener("change", () => {
      if (locked) return;
      const nextType = defaultType();
      for (const [key, type] of cells.entries()) {
        if (type === 1 || type === 2) cells.set(key, nextType);
      }
      render();
    });
    if (locked) {
      rowInput?.setAttribute("readonly", "readonly");
      colInput?.setAttribute("readonly", "readonly");
      $$(".paint-option", form).forEach((button) => {
        button.disabled = true;
      });
      $$("[data-hall-template]", form).forEach((button) => {
        button.disabled = true;
      });
      grid.classList.add("is-locked");
    }
    if (initialSeats.length) {
      initialSeats.forEach((seat) => {
        if (seat?.rowNo && seat?.colNo) {
          cells.set(keyOf(Number(seat.rowNo), Number(seat.colNo)), Number(seat.seatType) || 1);
        }
      });
      render();
    } else {
      applyTemplate(options.initialTemplate || "aisle");
    }
  }

  async function openCinemaEditor(cinemaId) {
    const cinema = await api(`/cinema/${cinemaId}`);
    openModal({
      title: `编辑影院 · ${cinema.name}`,
      subtitle: "营业状态与基础资料分开维护，保存资料不会改变当前营业状态。",
      body: `
        <form id="cinema-edit-form" class="form-grid">
          <input type="hidden" name="cinemaId" value="${cinema.id}">
          <label class="field full"><span>影院名称</span><input name="name" required maxlength="64" value="${escapeHtml(cinema.name)}"></label>
          <label class="field"><span>城市编码</span><input name="cityCode" required maxlength="16" value="${escapeHtml(cinema.cityCode)}"></label>
          <label class="field"><span>清场分钟</span><input name="cleanupMinutes" type="number" min="0" max="120" required value="${Number(cinema.cleanupMinutes ?? 15)}"></label>
          <label class="field full"><span>地址</span><input name="address" required maxlength="255" value="${escapeHtml(cinema.address)}"></label>
        </form>`,
      actions: `
        <button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" type="submit" form="cinema-edit-form">${icon("check")}保存影院</button>`
    });
  }

  async function openHallEditor(hallId) {
    const [hall, seats] = await Promise.all([
      api(`/cinema/hall/${hallId}`),
      api(`/cinema/hall/${hallId}/seats`)
    ]);
    const locked = Boolean(hall.layoutLocked);
    openModal({
      title: `编辑影厅 · ${hall.name}`,
      subtitle: `${hall.rowCount} 排 × ${hall.colCount} 列 · ${seats.length} 个实际座位`,
      wide: true,
      body: `
        <form id="hall-edit-form" class="form-grid hall-form">
          <input type="hidden" name="hallId" value="${hall.id}">
          ${locked ? `<div class="inline-notice warning field full">${icon("alert")}<span>该影厅已有场次或票务记录，厅型、行列和座位布局已锁定；仍可修改影厅名称和银幕尺寸。</span></div>` : ""}
          <label class="field"><span>影厅名称</span><input name="name" required maxlength="32" value="${escapeHtml(hall.name)}"></label>
          <label class="field"><span>厅型</span>
            <select id="hall-edit-type" ${locked ? "" : 'name="hallType"'} ${locked ? "disabled" : ""}>
              ${[[1, "普通"], [2, "情侣"], [3, "IMAX"], [4, "杜比"]].map(([value, label]) => `<option value="${value}" ${Number(hall.hallType) === value ? "selected" : ""}>${label}</option>`).join("")}
            </select>
            ${locked ? `<input type="hidden" name="hallType" value="${hall.hallType}">` : ""}
          </label>
          <label class="field"><span>行数</span><input name="rowCount" id="hall-edit-rows" type="number" min="1" max="40" value="${hall.rowCount}" ${locked ? "readonly" : ""}></label>
          <label class="field"><span>列数</span><input name="colCount" id="hall-edit-cols" type="number" min="1" max="64" value="${hall.colCount}" ${locked ? "readonly" : ""}></label>
          <label class="field"><span>银幕宽度（米）</span><input name="screenWidthMeters" type="number" min="2" max="40" step="0.1" required value="${escapeHtml(hall.screenWidthMeters ?? 16)}"></label>
          <label class="field"><span>银幕高度（米）</span><input name="screenHeightMeters" type="number" min="1" max="20" step="0.1" required value="${escapeHtml(hall.screenHeightMeters ?? 7)}"></label>
          <div class="field full hall-layout-editor">
            <input type="hidden" name="layoutJson" id="hall-edit-layout-json">
            <div class="hall-layout-head">
              <div>
                <span class="field-label">座位布局</span>
                <p id="hall-edit-layout-summary">读取布局中…</p>
              </div>
              <div class="layout-templates" aria-label="布局模板">
                <button class="btn btn-secondary btn-small" type="button" data-hall-template="standard" ${locked ? "disabled" : ""}>${icon("grid")}标准厅</button>
                <button class="btn btn-secondary btn-small" type="button" data-hall-template="aisle" ${locked ? "disabled" : ""}>${icon("columns")}含过道</button>
                <button class="btn btn-secondary btn-small" type="button" data-hall-template="couple" ${locked ? "disabled" : ""}>${icon("heart")}情侣后排</button>
              </div>
            </div>
            <div class="paint-palette" aria-label="座位画笔">
              <button class="paint-option active" type="button" data-hall-paint="1" ${locked ? "disabled" : ""}>${icon("chair")}普通</button>
              <button class="paint-option" type="button" data-hall-paint="2" ${locked ? "disabled" : ""}>${icon("heart")}情侣</button>
              <button class="paint-option" type="button" data-hall-paint="3" ${locked ? "disabled" : ""}>${icon("accessibility")}无障碍</button>
              <button class="paint-option" type="button" data-hall-paint="4" ${locked ? "disabled" : ""}>${icon("alert")}损坏</button>
              <button class="paint-option" type="button" data-hall-paint="0" ${locked ? "disabled" : ""}>${icon("more")}过道</button>
            </div>
            <div class="layout-grid-scroll">
              <div class="layout-grid" id="hall-edit-layout-grid"></div>
            </div>
            <div class="layout-stats" id="hall-edit-layout-stats"></div>
          </div>
        </form>`,
      actions: `
        <button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" type="submit" form="hall-edit-form">${icon("check")}保存影厅</button>`
    });
    setupHallLayoutDesigner({
      form: $("#hall-edit-form"),
      grid: $("#hall-edit-layout-grid"),
      rowInput: $("#hall-edit-rows"),
      colInput: $("#hall-edit-cols"),
      hallTypeInput: $("#hall-edit-type"),
      hidden: $("#hall-edit-layout-json"),
      stats: $("#hall-edit-layout-stats"),
      summary: $("#hall-edit-layout-summary"),
      initialSeats: seats,
      locked
    });
  }

  function parseHallForm(form) {
    const data = Object.fromEntries(new FormData(form));
    if (data.cinemaId !== undefined) data.cinemaId = Number(data.cinemaId);
    data.hallType = Number(data.hallType);
    data.rowCount = Number(data.rowCount);
    data.colCount = Number(data.colCount);
    data.screenWidthMeters = Number(data.screenWidthMeters);
    data.screenHeightMeters = Number(data.screenHeightMeters);
    if (!Number.isFinite(data.screenWidthMeters) || data.screenWidthMeters < 2 || data.screenWidthMeters > 40) {
      throw new Error("银幕宽度需在 2 到 40 米之间");
    }
    if (!Number.isFinite(data.screenHeightMeters) || data.screenHeightMeters < 1 || data.screenHeightMeters > 20) {
      throw new Error("银幕高度需在 1 到 20 米之间");
    }
    let layout;
    try {
      layout = JSON.parse(data.layoutJson || "[]");
    } catch (error) {
      throw new Error("座位布局数据格式不正确，请重新绘制");
    }
    delete data.layoutJson;
    if (!Array.isArray(layout)) {
      throw new Error("座位布局数据格式不正确");
    }
    data.layout = layout
      .map((seat) => ({
        rowNo: Number(seat.rowNo),
        colNo: Number(seat.colNo),
        seatType: Number(seat.seatType),
        ...(seat.areaCode ? { areaCode: String(seat.areaCode) } : {})
      }))
      .filter((seat) => Number.isInteger(seat.rowNo)
        && seat.rowNo >= 1
        && seat.rowNo <= data.rowCount
        && Number.isInteger(seat.colNo)
        && seat.colNo >= 1
        && seat.colNo <= data.colCount
        && Number.isInteger(seat.seatType)
        && seat.seatType >= 1
        && seat.seatType <= 4);
    if (!data.layout.length) {
      throw new Error("影厅至少需要绘制一个有效座位");
    }
    return data;
  }

  async function openHallLayout(hallId) {
    const [hall, seats] = await Promise.all([
      api(`/cinema/hall/${hallId}`),
      api(`/cinema/hall/${hallId}/seats`)
    ]);
    const seatByCoordinate = new Map(seats.map((seat) => [`${seat.rowNo}:${seat.colNo}`, seat]));
    const cells = [];
    const counts = { 1: 0, 2: 0, 3: 0, 4: 0 };
    for (let row = 1; row <= hall.rowCount; row++) {
      const rowSeats = seats.filter((seat) => Number(seat.rowNo) === row);
      const occupiedColumns = rowSeats.map((seat) => Number(seat.colNo));
      const firstSeatColumn = occupiedColumns.length ? Math.min(...occupiedColumns) : 1;
      const lastSeatColumn = occupiedColumns.length ? Math.max(...occupiedColumns) : 0;
      for (let col = 1; col <= hall.colCount; col++) {
        const seat = seatByCoordinate.get(`${row}:${col}`);
        if (!seat) {
          const insideSeatBand = col > firstSeatColumn && col < lastSeatColumn;
          cells.push(insideSeatBand
            ? `<span class="layout-cell is-aisle" title="${row}排${col}列 · 过道"></span>`
            : `<span class="layout-cell is-void" aria-hidden="true"></span>`);
          continue;
        }
        counts[seat.seatType] = (counts[seat.seatType] || 0) + 1;
        cells.push(`<span class="layout-cell seat-type-${seat.seatType}" title="${row}排${col}座 · ${seatTypeName(seat.seatType)} · ${escapeHtml(seat.areaCode || "")}区"></span>`);
      }
    }
    openModal({
      title: `${hall.name} · 座位布局`,
      subtitle: `${hall.rowCount} 排 × ${hall.colCount} 列，实际 ${seats.length} 个座位；空白为厅外区域，虚线格为过道。`,
      wide: true,
      body: `
        <div class="hall-layout-preview">
          <div class="layout-legend">
            <span><i class="layout-swatch seat-type-1"></i>普通 ${counts[1] || 0}</span>
            <span><i class="layout-swatch seat-type-2"></i>情侣 ${counts[2] || 0}</span>
            <span><i class="layout-swatch seat-type-3"></i>无障碍 ${counts[3] || 0}</span>
            <span><i class="layout-swatch seat-type-4"></i>损坏 ${counts[4] || 0}</span>
            <span><i class="layout-swatch is-aisle"></i>过道</span>
          </div>
          <div class="layout-grid-scroll">
            <div class="layout-grid layout-grid-readonly" style="--layout-cols:${hall.colCount}">${cells.join("")}</div>
          </div>
        </div>`,
      actions: `<button class="btn btn-secondary" type="button" data-action="close-modal">关闭</button>`
    });
  }

  function hallTypeName(type) {
    return { 1: "普通", 2: "情侣", 3: "IMAX", 4: "杜比" }[type] || `类型 ${type}`;
  }

  async function renderAdminSchedules() {
    const routeQuery = parseRoute().query;
    const requestedMovieId = Number(routeQuery.get("movieId"));
    const requestedHallId = Number(routeQuery.get("hallId"));
    if (requestedHallId > 0) {
      try {
        const requestedHall = await api(`/cinema/hall/${requestedHallId}`);
        state.adminCinemaId = Number(requestedHall.cinemaId);
      } catch (error) {
        // An invalid or deleted deep-link target falls back to the current cinema.
      }
    }
    const [cinemas, movieList] = await Promise.all([
      api("/cinema/list"),
      api("/movie/list?onShelfOnly=false")
    ]);
    const movies = movieList.filter((movie) => movie.status === 1 && Number(movie.durationMinutes) > 0);
    if (!state.adminCinemaId || !cinemas.some((cinema) => Number(cinema.id) === Number(state.adminCinemaId))) {
      state.adminCinemaId = Number(cinemas[0]?.id || 0);
    }
    let halls = state.adminCinemaId ? await api(`/cinema/${state.adminCinemaId}/halls?includeInactive=true`) : [];
    const sessions = state.adminCinemaId
      ? await api(`/session/list?cinemaId=${state.adminCinemaId}&date=${encodeURIComponent(state.adminScheduleDate)}`)
      : [];
    const movieById = new Map(movies.map((movie) => [Number(movie.id), movie]));
    let hallById = new Map(halls.map((hall) => [Number(hall.id), hall]));
    const selectedCinema = cinemas.find((cinema) => Number(cinema.id) === state.adminCinemaId);
    const activeHalls = halls.filter((hall) => hall.status === 1);
    const selectedMovie = movies.find((movie) => Number(movie.id) === requestedMovieId) || movies[0] || null;
    const selectedHall = activeHalls.find((hall) => Number(hall.id) === requestedHallId) || activeHalls[0] || null;
    const movieOptions = movies.length
      ? movies.map((movie) => `<option value="${movie.id}" ${Number(movie.id) === Number(selectedMovie?.id) ? "selected" : ""}>${escapeHtml(movie.name)} · ${escapeHtml(movie.genre || "未分类")} · ${escapeHtml(movie.durationMinutes)} 分钟</option>`).join("")
      : `<option value="">暂无可排片的上架影片</option>`;
    const hallOptions = activeHalls.length
      ? activeHalls.map((hall) => `<option value="${hall.id}" ${Number(hall.id) === Number(selectedHall?.id) ? "selected" : ""}>${escapeHtml(hall.name)} · ${hallTypeName(hall.hallType)} · ${hall.actualSeatCount ?? hall.rowCount * hall.colCount} 座</option>`).join("")
      : `<option value="">该影院暂无启用影厅</option>`;

    const moviePreviewHtml = (movie) => movie ? `
      <img class="schedule-movie-poster" src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie.name)}海报">
      <div class="schedule-preview-copy">
        <strong>${escapeHtml(movie.name)}</strong>
        <span>${escapeHtml(movie.genre || "未分类")} · ${escapeHtml(ratingText(movie))}</span>
        <span>${escapeHtml(movie.language || "语言未设置")} · ${escapeHtml(movie.country || "地区未设置")} · ${escapeHtml(movie.durationMinutes)} 分钟</span>
        <p>${escapeHtml(movie.synopsis || actorText(movie))}</p>
      </div>` : emptyHtml("没有可排片影片", "请先在影片管理中上架影片并填写片长。", "film");

    const hallPreviewHtml = (hall) => hall ? `
      <div class="schedule-hall-icon">${icon("chair")}</div>
      <div class="schedule-preview-copy">
        <strong>${escapeHtml(hall.name)}</strong>
        <span>${hallTypeName(hall.hallType)} · ${escapeHtml(hall.rowCount)} 排 × ${escapeHtml(hall.colCount)} 列</span>
        <span>${hall.actualSeatCount ?? hall.rowCount * hall.colCount} 个座位 · ${hall.status === 1 ? "启用中" : "已停用"}</span>
      </div>
      <div class="schedule-hall-layout" id="schedule-hall-layout"><span>正在读取真实座位布局...</span></div>` : emptyHtml("没有启用影厅", "请先到影院与影厅页面创建并启用影厅。", "building");

    const hallSeatCache = new Map();
    const loadHallSeats = async (hallId) => {
      if (!hallSeatCache.has(hallId)) {
        hallSeatCache.set(hallId, await api(`/cinema/hall/${hallId}/seats`));
      }
      return hallSeatCache.get(hallId);
    };

    const hallLayoutMiniHtml = (hall, seats) => {
      const seatByCoordinate = new Map(seats.map((seat) => [`${seat.rowNo}:${seat.colNo}`, seat]));
      const cells = [];
      for (let row = 1; row <= hall.rowCount; row++) {
        const rowSeats = seats.filter((seat) => Number(seat.rowNo) === row);
        const occupiedColumns = rowSeats.map((seat) => Number(seat.colNo));
        const firstSeatColumn = occupiedColumns.length ? Math.min(...occupiedColumns) : 1;
        const lastSeatColumn = occupiedColumns.length ? Math.max(...occupiedColumns) : 0;
        for (let col = 1; col <= hall.colCount; col++) {
          const seat = seatByCoordinate.get(`${row}:${col}`);
          if (seat) {
            cells.push(`<span class="schedule-hall-seat seat-type-${seat.seatType}" title="${row}排${col}列 · ${seatTypeName(seat.seatType)}"></span>`);
          } else {
            const insideSeatBand = col > firstSeatColumn && col < lastSeatColumn;
            cells.push(insideSeatBand
              ? `<span class="schedule-hall-seat is-aisle" title="${row}排${col}列 · 过道"></span>`
              : `<span class="schedule-hall-seat is-void" aria-hidden="true"></span>`);
          }
        }
      }
      return `<div class="schedule-hall-map-scroll"><div class="schedule-hall-map" style="--layout-cols:${hall.colCount}">${cells.join("")}</div></div>
        <span class="schedule-hall-note">${hall.layoutLocked ? "已有场次，布局已锁定" : "当前真实座位布局"}</span>`;
    };

    const sessionBodyHtml = (sessionList, hallMap) => {
      if (!sessionList.length) {
        return `<div class="data-panel-body">${emptyHtml("该日期暂无场次", "选择其他日期，或使用上方表单创建场次。", "calendar")}</div>`;
      }
      return `<div class="table-wrap"><table class="data-table">
        <thead><tr><th>影片</th><th>影厅</th><th>开场</th><th>结束</th><th>基础价</th><th>状态</th><th></th></tr></thead>
        <tbody>${sessionList.map((session) => {
          const movie = movieById.get(Number(session.movieId));
          const hall = hallMap.get(Number(session.hallId));
          return `
            <tr>
              <td>
                <div class="movie-admin-cell">
                  <img class="poster-thumb poster-thumb-small" src="${escapeHtml(posterFor(movie))}" alt="${escapeHtml(movie?.name || "影片")}海报">
                  <div><span class="table-primary">${escapeHtml(movie?.name || `影片 ${session.movieId}`)}</span><span class="table-secondary">${escapeHtml(movie?.genre || "")}</span></div>
                </div>
              </td>
              <td><span class="table-primary">${escapeHtml(hall?.name || `影厅 ${session.hallId}`)}</span><span class="table-secondary">${hall ? `${escapeHtml(hallTypeName(hall.hallType))} · ${escapeHtml(hall.rowCount)} × ${escapeHtml(hall.colCount)}` : ""}</span></td>
              <td>${formatDateTime(session.startTime)}</td>
              <td>${formatDateTime(session.endTime)}</td>
              <td>${money(session.basePrice)}</td>
              <td>${session.status === 1 ? statusBadge(30, "可售") : session.status === 0 ? statusBadge(10, "停售") : statusBadge(90, "已取消")}</td>
              <td><div class="table-actions">
                ${session.status !== -1 ? `<button class="btn btn-secondary btn-small" type="button" data-action="edit-session" data-session-id="${session.id}">${icon("edit")}编辑</button>` : ""}
                ${session.status !== 1 ? `<button class="btn btn-secondary btn-small" type="button" data-action="schedule-status" data-session-id="${session.id}" data-status="1">${icon("power")}发布</button>` : ""}
                ${session.status === 1 ? `<button class="btn btn-danger btn-small" type="button" data-action="schedule-status" data-session-id="${session.id}" data-status="0">${icon("power")}停售</button>` : ""}
              </div></td>
            </tr>`;
        }).join("")}</tbody>
      </table></div>`;
    };

    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro"><div><h2>场次编排</h2><p>只允许上架影片进入排片。系统会校验影院、影厅归属和同厅时间冲突，并自动生成座位位图所需的场次状态。</p></div></section>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>新建场次</h2><p>${escapeHtml(selectedCinema?.name || "请选择影院")} · 场地与影片资料会同步预览。</p></div></div>
          <div class="data-panel-body">
            <div class="schedule-layout">
              <form id="schedule-form" class="schedule-form">
                <div class="form-grid">
                  <label class="field"><span>影院</span><select name="cinemaId" id="schedule-cinema">${cinemas.map((cinema) => `<option value="${cinema.id}" ${Number(cinema.id) === state.adminCinemaId ? "selected" : ""}>${escapeHtml(cinema.name)}</option>`).join("")}</select></label>
                  <label class="field"><span>影厅</span><select name="hallId" id="schedule-hall" ${activeHalls.length ? "" : "disabled"}>${hallOptions}</select></label>
                  <label class="field full"><span>影片</span><select name="movieId" id="schedule-movie" ${movies.length ? "" : "disabled"}>${movieOptions}</select></label>
                  <label class="field"><span>上映日期</span><input name="startDate" id="schedule-start-date" type="date" required value="${state.adminScheduleDate}"></label>
                  <label class="field"><span>开场时间</span><input name="startTime" id="schedule-start-time" type="time" required value="18:30"></label>
                  <label class="field"><span>基础票价</span><input name="basePrice" type="number" min="0.01" step="0.01" required value="45.00"></label>
                  <div class="field schedule-submit"><button class="btn btn-primary btn-wide" type="submit" ${movies.length && activeHalls.length ? "" : "disabled"}>${icon("calendar")}创建场次</button></div>
                  <p class="schedule-estimate full" id="schedule-estimate">选择影片与开场时间后显示预计占用时段。</p>
                </div>
              </form>
              <aside class="schedule-preview">
                <div class="schedule-preview-block">
                  <span class="schedule-preview-label">影片资料</span>
                  <div class="schedule-movie-preview" id="schedule-movie-preview">${moviePreviewHtml(selectedMovie)}</div>
                </div>
                <div class="schedule-preview-block">
                  <span class="schedule-preview-label">放映影厅</span>
                  <div class="schedule-hall-preview" id="schedule-hall-preview">${hallPreviewHtml(selectedHall)}</div>
                </div>
              </aside>
            </div>
          </div>
        </section>
        <section class="data-panel">
          <div class="data-panel-head">
            <div><h2>场次列表</h2><p id="schedule-session-summary">${escapeHtml(state.adminScheduleDate)} · ${sessions.length} 个场次</p></div>
            <div class="toolbar">
              <select class="control" id="schedule-cinema-filter">${cinemas.map((cinema) => `<option value="${cinema.id}" ${Number(cinema.id) === state.adminCinemaId ? "selected" : ""}>${escapeHtml(cinema.name)}</option>`).join("")}</select>
              <input class="control" id="schedule-date-filter" type="date" value="${state.adminScheduleDate}">
            </div>
          </div>
          <div id="schedule-session-body">${sessionBodyHtml(sessions, hallById)}</div>
        </section>
      </div>`;

    const movieSelect = $("#schedule-movie");
    const hallSelect = $("#schedule-hall");
    const cinemaSelect = $("#schedule-cinema");
    const cinemaFilter = $("#schedule-cinema-filter");
    const dateFilter = $("#schedule-date-filter");
    const startDate = $("#schedule-start-date");
    const startTime = $("#schedule-start-time");

    const updateMoviePreview = () => {
      const movie = movies.find((item) => Number(item.id) === Number(movieSelect?.value));
      $("#schedule-movie-preview").innerHTML = moviePreviewHtml(movie);
    };

    const updateHallPreview = async () => {
      const hall = halls.find((item) => Number(item.id) === Number(hallSelect?.value));
      const preview = $("#schedule-hall-preview");
      if (!preview) return;
      preview.innerHTML = hallPreviewHtml(hall);
      if (!hall) return;
      const layout = $("#schedule-hall-layout");
      try {
        const seats = await loadHallSeats(hall.id);
        if (layout) layout.innerHTML = hallLayoutMiniHtml(hall, seats);
      } catch (error) {
        if (layout) layout.innerHTML = `<span class="schedule-hall-note error">座位布局读取失败</span>`;
      }
    };

    const updateEstimate = () => {
      const movie = movies.find((item) => Number(item.id) === Number(movieSelect?.value));
      const cinema = cinemas.find((item) => Number(item.id) === Number(cinemaSelect?.value));
      const estimate = $("#schedule-estimate");
      if (!estimate) return;
      if (!movie || !cinema || !startDate?.value || !startTime?.value) {
        estimate.textContent = "选择影片与开场时间后显示预计占用时段。";
        return;
      }
      const start = new Date(`${startDate.value}T${startTime.value}:00`);
      if (Number.isNaN(start.getTime())) {
        estimate.textContent = "开场时间格式不正确。";
        return;
      }
      const cleanup = Number(cinema.cleanupMinutes ?? 15);
      const end = new Date(start.getTime() + (Number(movie.durationMinutes) + cleanup) * 60000);
      const endTime = `${pad(end.getHours())}:${pad(end.getMinutes())}`;
      estimate.textContent = `预计 ${startTime.value} 开始，${endTime} 结束，包含 ${cleanup} 分钟清场时间。`;
    };

    const refreshSessionBody = async (cinemaId, date, hallMap) => {
      const list = cinemaId
        ? await api(`/session/list?cinemaId=${cinemaId}&date=${encodeURIComponent(date)}`)
        : [];
      const body = $("#schedule-session-body");
      const summary = $("#schedule-session-summary");
      if (body) body.innerHTML = sessionBodyHtml(list, hallMap);
      if (summary) summary.textContent = `${date} · ${list.length} 个场次`;
    };

    const fillHalls = async (hallList, preferredHallId = null) => {
      const enabled = hallList.filter((hall) => hall.status === 1);
      const selectedId = enabled.some((hall) => Number(hall.id) === Number(preferredHallId))
        ? Number(preferredHallId)
        : Number(enabled[0]?.id || 0);
      hallSelect.innerHTML = enabled.length
        ? enabled.map((hall) => `<option value="${hall.id}" ${Number(hall.id) === selectedId ? "selected" : ""}>${escapeHtml(hall.name)} · ${hallTypeName(hall.hallType)} · ${hall.actualSeatCount ?? hall.rowCount * hall.colCount} 座</option>`).join("")
        : `<option value="">该影院暂无启用影厅</option>`;
      hallSelect.disabled = !enabled.length;
      const submit = $("#schedule-form button[type='submit']");
      if (submit) submit.disabled = !enabled.length || !movies.length;
      await updateHallPreview();
      updateEstimate();
    };

    const changeScheduleCinema = async (cinemaId) => {
      state.adminCinemaId = Number(cinemaId);
      cinemaSelect.value = String(cinemaId);
      cinemaFilter.value = String(cinemaId);
      halls = await api(`/cinema/${state.adminCinemaId}/halls?includeInactive=true`);
      hallById = new Map(halls.map((hall) => [Number(hall.id), hall]));
      await fillHalls(halls);
      await refreshSessionBody(state.adminCinemaId, dateFilter.value || state.adminScheduleDate, hallById);
    };

    cinemaSelect?.addEventListener("change", async (event) => {
      try {
        await changeScheduleCinema(event.target.value);
      } catch (error) {
        showToast(error.message || "影厅读取失败", "error");
      }
    });
    movieSelect?.addEventListener("change", () => {
      updateMoviePreview();
      updateEstimate();
    });
    hallSelect?.addEventListener("change", async () => {
      try {
        await updateHallPreview();
      } catch (error) {
        showToast(error.message || "影厅布局读取失败", "error");
      }
    });
    startDate?.addEventListener("change", updateEstimate);
    startTime?.addEventListener("change", updateEstimate);
    cinemaFilter?.addEventListener("change", async (event) => {
      try {
        await changeScheduleCinema(event.target.value);
      } catch (error) {
        showToast(error.message || "场次读取失败", "error");
      }
    });
    dateFilter?.addEventListener("change", async (event) => {
      state.adminScheduleDate = event.target.value;
      try {
        await refreshSessionBody(state.adminCinemaId, state.adminScheduleDate, hallById);
      } catch (error) {
        showToast(error.message || "场次读取失败", "error");
      }
    });
    await updateHallPreview();
    updateEstimate();
  }

  async function openSessionEditor(sessionId) {
    const session = await api(`/session/${sessionId}`);
    if (session.status === -1) {
      throw new Error("已取消场次不能编辑");
    }
    const [cinema, allHalls, movieList] = await Promise.all([
      api(`/cinema/${session.cinemaId}`),
      api(`/cinema/${session.cinemaId}/halls?includeInactive=true`),
      api("/movie/list?onShelfOnly=false")
    ]);
    const halls = allHalls.filter((hall) => hall.status === 1);
    const movies = movieList.filter((movie) => movie.status === 1 && Number(movie.durationMinutes) > 0);
    if (!halls.some((hall) => Number(hall.id) === Number(session.hallId))) {
      throw new Error("该场次所在影厅已停用，无法编辑排片");
    }
    if (!movies.some((movie) => Number(movie.id) === Number(session.movieId))) {
      throw new Error("该场次影片已下架，无法编辑排片");
    }
    const start = parseDate(session.startTime);
    if (!start || Number.isNaN(start.getTime())) {
      throw new Error("场次开场时间格式不正确");
    }
    const startDate = dateKey(start);
    const startTime = `${pad(start.getHours())}:${pad(start.getMinutes())}`;
    openModal({
      title: `编辑场次 · ${movieList.find((movie) => Number(movie.id) === Number(session.movieId))?.name || "影片"}`,
      subtitle: "保存前会重新校验影片上下架、影厅状态、开场时间与同厅冲突。",
      body: `
        <form id="schedule-edit-form" class="form-grid">
          <input type="hidden" name="sessionId" value="${session.id}">
          <input type="hidden" name="cinemaId" value="${session.cinemaId}">
          <label class="field full"><span>影院</span><input value="${escapeHtml(cinema.name)}" readonly></label>
          <label class="field"><span>影厅</span><select name="hallId" required>
            ${halls.map((hall) => `<option value="${hall.id}" ${Number(hall.id) === Number(session.hallId) ? "selected" : ""}>${escapeHtml(hall.name)} · ${hallTypeName(hall.hallType)} · ${hall.actualSeatCount ?? hall.rowCount * hall.colCount} 座</option>`).join("")}
          </select></label>
          <label class="field"><span>影片</span><select name="movieId" required>
            ${movies.map((movie) => `<option value="${movie.id}" ${Number(movie.id) === Number(session.movieId) ? "selected" : ""}>${escapeHtml(movie.name)} · ${escapeHtml(movie.durationMinutes)} 分钟</option>`).join("")}
          </select></label>
          <label class="field"><span>上映日期</span><input name="startDate" type="date" required value="${startDate}"></label>
          <label class="field"><span>开场时间</span><input name="startTime" type="time" required value="${startTime}"></label>
          <label class="field full"><span>基础票价</span><input name="basePrice" type="number" min="0.01" step="0.01" required value="${Number(session.basePrice).toFixed(2)}"></label>
          <p class="schedule-estimate field full">已有订单或票根的场次会被拒绝修改，以保证已售座位和放映计划一致。</p>
        </form>`,
      actions: `
        <button class="btn btn-secondary" type="button" data-action="close-modal">取消</button>
        <button class="btn btn-primary" type="submit" form="schedule-edit-form">${icon("check")}保存场次</button>`
    });
  }

  async function renderAdminOrders() {
    const filter = state.adminOrderFilter;
    const params = new URLSearchParams({ page: state.adminOrderPage, size: 20 });
    if (filter.status !== "") params.set("status", filter.status);
    if (filter.memberId) params.set("memberId", filter.memberId);
    if (filter.keyword) params.set("keyword", filter.keyword);
    const page = await api(`/order/admin/orders?${params}`);
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro"><div><h2>全量订单</h2><p>按状态、会员或订单号筛选，点击详情查看票根与退款信息。</p></div></section>
        <form class="toolbar" id="admin-order-filter">
          <label class="field"><span>状态</span><select class="control" name="status">
            <option value="">全部</option>
            ${[[10, "待支付"], [20, "已支付"], [30, "已出票"], [50, "退票中"], [60, "已退票"], [70, "已改签"], [90, "已取消"]].map(([value, label]) => `<option value="${value}" ${String(filter.status) === String(value) ? "selected" : ""}>${label}</option>`).join("")}
          </select></label>
          <label class="field"><span>会员 ID</span><input class="control" name="memberId" inputmode="numeric" value="${escapeHtml(filter.memberId)}"></label>
          <label class="field"><span>订单号 / 座位</span><input class="control control-search" name="keyword" value="${escapeHtml(filter.keyword)}"></label>
          <button class="btn btn-primary" type="submit">${icon("refresh")}筛选</button>
        </form>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>订单记录</h2><p>共 ${page.total} 条</p></div></div>
          ${page.items.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>订单</th><th>影片/场次</th><th>会员</th><th>座位</th><th>金额</th><th>状态</th><th></th></tr></thead>
            <tbody>${page.items.map((order) => `
              <tr>
                <td><span class="table-primary">${escapeHtml(order.orderNo)}</span><span class="table-secondary">${formatDateTime(order.createdAt)}</span></td>
                <td><span class="table-primary">${escapeHtml(order.movieName || "-")}</span><span class="table-secondary">${formatDateTime(order.startTime)} · ${escapeHtml(order.hallName || "")}</span></td>
                <td>${order.memberId}</td>
                <td>${escapeHtml(order.seatLabels)}</td>
                <td>${money(order.payAmount)}</td>
                <td>${statusBadge(order.status, order.statusDesc)}</td>
                <td><div class="table-actions"><a class="btn btn-secondary btn-small" href="#/admin/orders/${order.id}">${icon("chevron")}详情</a></div></td>
              </tr>`).join("")}</tbody>
          </table></div>` : `<div class="data-panel-body">${emptyHtml("没有匹配订单", "调整筛选条件后再试。", "bag")}</div>`}
          <div class="pager">
            <span>第 ${page.page} 页 · 每页 ${page.size} 条</span>
            <button class="btn btn-secondary btn-small" type="button" data-action="admin-order-page" data-page="${page.page - 1}" ${page.page <= 1 ? "disabled" : ""}>上一页</button>
            <button class="btn btn-secondary btn-small" type="button" data-action="admin-order-page" data-page="${page.page + 1}" ${!page.hasNext ? "disabled" : ""}>下一页</button>
          </div>
        </section>
      </div>`;
  }

  async function renderAdminRefunds() {
    const filter = state.adminRefundFilter;
    const params = new URLSearchParams({ page: state.adminRefundPage, size: 20 });
    if (filter.status !== "") params.set("status", filter.status);
    if (filter.keyword) params.set("keyword", filter.keyword);
    const page = await api(`/order/admin/refunds?${params}`);
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro"><div><h2>退款与手续费</h2><p>退款业务记录与资金流水分离，手续费和实退金额可审计。</p></div></section>
        <form class="toolbar" id="admin-refund-filter">
          <label class="field"><span>状态</span><select class="control" name="status">
            <option value="">全部</option>
            ${[[0, "申请中"], [1, "退款成功"], [2, "退款失败"]].map(([value, label]) => `<option value="${value}" ${String(filter.status) === String(value) ? "selected" : ""}>${label}</option>`).join("")}
          </select></label>
          <label class="field"><span>订单号 / 原因</span><input class="control control-search" name="keyword" value="${escapeHtml(filter.keyword)}"></label>
          <button class="btn btn-primary" type="submit">${icon("refresh")}筛选</button>
        </form>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>退款记录</h2><p>共 ${page.total} 条</p></div></div>
          ${page.items.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>订单</th><th>申请金额</th><th>费率</th><th>手续费</th><th>实退</th><th>原因</th><th>状态</th><th>时间</th></tr></thead>
            <tbody>${page.items.map((item) => {
              const info = refundStatusInfo(item.status);
              return `<tr>
                <td class="table-primary">${escapeHtml(item.orderNo)}</td>
                <td>${money(item.applyAmount)}</td>
                <td>${(Number(item.feeRate || 0) * 100).toFixed(0)}%</td>
                <td>${money(item.fee)}</td>
                <td>${money(item.refundAmount)}</td>
                <td>${escapeHtml(item.reason || "-")}</td>
                <td><span class="status ${info[1]}">${info[0]}</span></td>
                <td>${formatDateTime(item.createdAt)}</td>
              </tr>`;
            }).join("")}</tbody>
          </table></div>` : `<div class="data-panel-body">${emptyHtml("没有退款记录", "订单退票后会在这里形成业务退款记录。", "refund")}</div>`}
          <div class="pager">
            <span>第 ${page.page} 页 · 每页 ${page.size} 条</span>
            <button class="btn btn-secondary btn-small" type="button" data-action="admin-refund-page" data-page="${page.page - 1}" ${page.page <= 1 ? "disabled" : ""}>上一页</button>
            <button class="btn btn-secondary btn-small" type="button" data-action="admin-refund-page" data-page="${page.page + 1}" ${!page.hasNext ? "disabled" : ""}>下一页</button>
          </div>
        </section>
      </div>`;
  }

  async function renderAdminReconcile() {
    const report = await api("/order/admin/reconcile/issues");
    view.innerHTML = `
      <div class="page-stack">
        <section class="page-intro">
          <div><h2>一致性检查</h2><p>检查重复售票、已支付未出票、超时未释放、改签座位泄漏和补偿任务。</p></div>
          <button class="btn btn-primary" type="button" data-action="repair-issue" data-repair-type="BITMAP_REBUILD">${icon("refresh")}重建 Bitmap</button>
        </section>
        <section class="health-band ${report.healthy ? "healthy" : "unhealthy"}">
          ${icon(report.healthy ? "shield" : "alert")}
          <div><strong>${report.healthy ? "当前业务数据一致" : `发现 ${report.issues.length} 个事件`}</strong><span>检查时间 ${formatDateTime(report.checkedAt)}</span></div>
        </section>
        <div class="metric-grid">
          ${Object.entries(report.counts || {}).map(([key, value]) => `
            <article class="metric"><div class="metric-label"><span>${escapeHtml(reconcileCountName(key))}</span>${icon("shield")}</div><strong>${value}</strong><small>${key}</small></article>`).join("")}
        </div>
        <section class="data-panel">
          <div class="data-panel-head"><div><h2>待处理事件</h2><p>按严重程度和执行动作逐项处理</p></div></div>
          ${report.issues.length ? `<div class="table-wrap"><table class="data-table">
            <thead><tr><th>级别</th><th>类型</th><th>订单</th><th>影响对象</th><th>原因</th><th></th></tr></thead>
            <tbody>${report.issues.map((issue) => `
              <tr>
                <td>${statusBadge(issue.severity === "CRITICAL" ? 90 : 10, issue.severity)}</td>
                <td class="table-primary">${escapeHtml(issue.type)}</td>
                <td>${escapeHtml(issue.orderNo || "-")}</td>
                <td>${escapeHtml(issue.affectedId || "-")}</td>
                <td>${escapeHtml(issue.reason)}</td>
                <td>${issue.repairType ? repairButton(issue) : "-"}</td>
              </tr>`).join("")}</tbody>
          </table></div>` : `<div class="data-panel-body">${emptyHtml("没有待处理事件", "可以执行 Bitmap 重建进行额外恢复演练。", "shield")}</div>`}
        </section>
      </div>`;
  }

  function reconcileCountName(key) {
    return {
      duplicateSales: "重复售票",
      paidWithoutTicket: "支付未出票",
      overdueUnreleased: "超时未释放",
      changeSeatLeaks: "改签座位泄漏",
      failedReleaseTasks: "释放任务异常"
    }[key] || key;
  }

  async function executeRepair(button, dataset) {
    setBusy(button, true, "修复中…");
    try {
      const result = await api("/order/admin/repair", {
        method: "POST",
        body: {
          type: dataset.repairType,
          orderNo: dataset.orderNo || undefined,
          taskId: dataset.taskId ? Number(dataset.taskId) : undefined
        }
      });
      showToast(result.message || "修复动作已完成", result.failed ? "error" : "success");
      await renderRoute();
    } catch (error) {
      setBusy(button, false);
      showToast(error.message, "error");
    }
  }

  async function handleAction(target) {
    const action = target.dataset.action;
    if (!action) return;
    if (action === "close-modal") {
      const refreshAfterChange = Boolean(state.change?.result);
      closeModal();
      if (refreshAfterChange) await renderRoute();
      return;
    }
    if (action === "refresh-route") {
      await renderRoute();
      return;
    }
    if (action === "select-date") {
      state.browseDate = target.dataset.date;
      await renderRoute();
      return;
    }
    if (action === "scroll-movies") {
      $("#browse-movies")?.scrollIntoView({ behavior: "smooth", block: "start" });
      return;
    }
    if (action === "clear-movie-filters") {
      if (location.hash === "#/browse") await renderRoute();
      else location.hash = "#/browse";
      return;
    }
    if (action === "wallet-tab") {
      const tab = ["all", "pending", "upcoming", "history"].includes(target.dataset.tab)
        ? target.dataset.tab
        : "all";
      await navigateWallet(tab, String(parseRoute().query.get("q") || "").trim());
      return;
    }
    if (action === "clear-wallet-search") {
      const tab = ["all", "pending", "upcoming", "history"].includes(target.dataset.tab)
        ? target.dataset.tab
        : "all";
      await navigateWallet(tab, "");
      return;
    }
    if (action === "toggle-seat") {
      toggleSeat(Number(target.dataset.seatId));
      return;
    }
    if (action === "recommend-seats") {
      state.selectedSeats.clear();
      String(target.dataset.seatIds || "").split(",").filter(Boolean).slice(0, 6)
        .forEach((id) => state.selectedSeats.set(Number(id), true));
      state.lockRequestId = null;
      updateSeatSummary();
      return;
    }
    if (action === "lock-order") {
      await lockOrder(target);
      return;
    }
    if (action === "mock-pay") {
      openMockPay(Number(target.dataset.orderId), target.dataset.orderNo);
      return;
    }
    if (action === "confirm-pay") {
      await confirmPay(target, target.dataset.orderNo);
      return;
    }
    if (action === "cancel-order") {
      openCancelOrder(Number(target.dataset.orderId));
      return;
    }
    if (action === "confirm-cancel") {
      await confirmCancel(target, Number(target.dataset.orderId));
      return;
    }
    if (action === "refund-order") {
      openRefund(Number(target.dataset.orderId));
      return;
    }
    if (action === "confirm-refund") {
      await confirmRefund(target, Number(target.dataset.orderId));
      return;
    }
    if (action === "change-order") {
      try {
        await openChange(Number(target.dataset.orderId));
      } catch (error) {
        showToast(error.message, "error");
      }
      return;
    }
    if (action === "change-session") {
      await selectChangeSession(target, Number(target.dataset.sessionId));
      return;
    }
    if (action === "toggle-change-seat") {
      toggleChangeSeat(Number(target.dataset.seatId));
      return;
    }
    if (action === "submit-change") {
      await submitChange(target);
      return;
    }
    if (action === "confirm-change-pay") {
      await confirmChangePay(target, Number(target.dataset.changeId));
      return;
    }
    if (action === "new-movie") {
      await openMovieEditor(null);
      return;
    }
    if (action === "edit-movie") {
      await openMovieEditor(Number(target.dataset.movieId));
      return;
    }
    if (action === "remove-movie-poster") {
      const movieName = $("#movie-form [name='name']")?.value.trim() || "";
      updateMoviePosterPreview("", movieName);
      const status = $("#movie-poster-status");
      if (status) status.textContent = "海报已移除，保存影片后生效。";
      return;
    }
    if (action === "toggle-movie") {
      const next = Number(target.dataset.status) === 1 ? 0 : 1;
      try {
        await api(`/movie/${target.dataset.movieId}/status?status=${next}`, { method: "PUT" });
        showToast(next === 1 ? "影片已上架" : "影片已下架", "success");
        await renderRoute();
      } catch (error) {
        showToast(error.message, "error");
      }
      return;
    }
    if (action === "edit-cinema") {
      await openCinemaEditor(Number(target.dataset.cinemaId));
      return;
    }
    if (action === "edit-hall") {
      await openHallEditor(Number(target.dataset.hallId));
      return;
    }
    if (action === "edit-session") {
      await openSessionEditor(Number(target.dataset.sessionId));
      return;
    }
    if (action === "view-hall-layout") {
      try {
        await openHallLayout(Number(target.dataset.hallId));
      } catch (error) {
        showToast(error.message || "布局读取失败", "error");
      }
      return;
    }
    if (action === "toggle-hall") {
      const next = Number(target.dataset.status) === 1 ? 0 : 1;
      setBusy(target, true, next === 1 ? "启用中…" : "停用中…");
      try {
        await api(`/cinema/hall/${target.dataset.hallId}/status?status=${next}`, { method: "PUT" });
        showToast(next === 1 ? "影厅已启用" : "影厅已停用", "success");
        await renderRoute();
      } catch (error) {
        setBusy(target, false);
        showToast(error.message, "error");
      }
      return;
    }
    if (action === "toggle-cinema") {
      const next = Number(target.dataset.status) === 1 ? 0 : 1;
      setBusy(target, true, next === 1 ? "恢复中…" : "停业中…");
      try {
        await api(`/cinema/${target.dataset.cinemaId}/status?status=${next}`, { method: "PUT" });
        showToast(next === 1 ? "影院已恢复营业" : "影院已停业", "success");
        await renderRoute();
      } catch (error) {
        setBusy(target, false);
        showToast(error.message, "error");
      }
      return;
    }
    if (action === "schedule-status") {
      const next = Number(target.dataset.status);
      try {
        await api(`/session/${target.dataset.sessionId}/status?status=${next}`, { method: "PUT" });
        showToast(next === 1 ? "场次已发布" : "场次已停售", "success");
        await renderRoute();
      } catch (error) {
        showToast(error.message, "error");
      }
      return;
    }
    if (action === "admin-order-page") {
      state.adminOrderPage = Math.max(1, Number(target.dataset.page));
      await renderRoute();
      return;
    }
    if (action === "admin-refund-page") {
      state.adminRefundPage = Math.max(1, Number(target.dataset.page));
      await renderRoute();
      return;
    }
    if (action === "repair-issue") {
      await executeRepair(target, target.dataset);
    }
  }

  async function handleSubmit(form) {
    if (form.id === "movie-search-form") {
      const params = new URLSearchParams();
      new FormData(form).forEach((value, key) => params.set(key, String(value)));
      const query = browseSearchParams(params).toString();
      const hash = `#/browse${query ? `?${query}` : ""}`;
      if (location.hash === hash) await renderRoute();
      else location.hash = hash;
      return;
    }
    if (form.id === "wallet-filter-form") {
      const data = new FormData(form);
      const keyword = String(data.get("q") || "").trim().slice(0, 64);
      const tab = parseRoute().query.get("tab");
      await navigateWallet(["all", "pending", "upcoming", "history"].includes(tab) ? tab : "all", keyword);
      return;
    }
    if (form.id === "movie-form") {
      await saveMovie(form);
      return;
    }
    if (form.id === "cinema-form") {
      const data = Object.fromEntries(new FormData(form));
      data.cleanupMinutes = Number(data.cleanupMinutes);
      await api("/cinema", { method: "POST", body: data });
      showToast("影院已创建", "success");
      await renderRoute();
      return;
    }
    if (form.id === "cinema-edit-form") {
      const data = Object.fromEntries(new FormData(form));
      const cinemaId = Number(data.cinemaId);
      delete data.cinemaId;
      data.cleanupMinutes = Number(data.cleanupMinutes);
      await api(`/cinema/${cinemaId}`, { method: "PUT", body: data });
      closeModal();
      showToast("影院资料已更新", "success");
      await renderRoute();
      return;
    }
    if (form.id === "hall-form") {
      const data = parseHallForm(form);
      await api("/cinema/hall", { method: "POST", body: data });
      state.adminCinemaId = data.cinemaId;
      showToast("影厅与座位已创建", "success");
      await renderRoute();
      return;
    }
    if (form.id === "hall-edit-form") {
      const data = parseHallForm(form);
      const hallId = Number(data.hallId);
      delete data.hallId;
      await api(`/cinema/hall/${hallId}`, { method: "PUT", body: data });
      closeModal();
      showToast("影厅资料与座位布局已更新", "success");
      await renderRoute();
      return;
    }
    if (form.id === "schedule-form") {
      const data = Object.fromEntries(new FormData(form));
      const cinemaId = Number(data.cinemaId);
      const hallId = Number(data.hallId);
      const movieId = Number(data.movieId);
      const basePrice = Number(data.basePrice);
      if (!Number.isInteger(cinemaId) || cinemaId <= 0) {
        throw new Error("请选择有效影院");
      }
      if (!Number.isInteger(hallId) || hallId <= 0) {
        throw new Error("请选择有效影厅");
      }
      if (!Number.isInteger(movieId) || movieId <= 0) {
        throw new Error("请选择可排片的影片");
      }
      if (!data.startDate || !data.startTime) {
        throw new Error("请选择上映日期和开场时间");
      }
      if (!Number.isFinite(basePrice) || basePrice <= 0) {
        throw new Error("基础票价必须大于 0");
      }
      const body = {
        cinemaId,
        hallId,
        movieId,
        startTime: `${data.startDate}T${data.startTime}:00`,
        basePrice
      };
      await api("/session", { method: "POST", body });
      state.adminCinemaId = body.cinemaId;
      state.adminScheduleDate = data.startDate;
      showToast("场次已创建并可售", "success");
      await renderRoute();
      return;
    }
    if (form.id === "schedule-edit-form") {
      const data = Object.fromEntries(new FormData(form));
      const sessionId = Number(data.sessionId);
      const cinemaId = Number(data.cinemaId);
      const hallId = Number(data.hallId);
      const movieId = Number(data.movieId);
      const basePrice = Number(data.basePrice);
      if (!Number.isInteger(sessionId) || sessionId <= 0) {
        throw new Error("场次编号不正确");
      }
      if (!data.startDate || !data.startTime) {
        throw new Error("请选择上映日期和开场时间");
      }
      if (!Number.isFinite(basePrice) || basePrice <= 0) {
        throw new Error("基础票价必须大于 0");
      }
      await api(`/session/${sessionId}`, {
        method: "PUT",
        body: {
          cinemaId,
          hallId,
          movieId,
          startTime: `${data.startDate}T${data.startTime}:00`,
          basePrice
        }
      });
      state.adminCinemaId = cinemaId;
      state.adminScheduleDate = data.startDate;
      closeModal();
      showToast("场次排片已更新", "success");
      await renderRoute();
      return;
    }
    if (form.id === "admin-order-filter") {
      const data = Object.fromEntries(new FormData(form));
      state.adminOrderFilter = { status: data.status, memberId: data.memberId.trim(), keyword: data.keyword.trim() };
      state.adminOrderPage = 1;
      await renderRoute();
      return;
    }
    if (form.id === "admin-refund-filter") {
      const data = Object.fromEntries(new FormData(form));
      state.adminRefundFilter = { status: data.status, keyword: data.keyword.trim() };
      state.adminRefundPage = 1;
      await renderRoute();
    }
  }

  document.addEventListener("click", async (event) => {
    const target = event.target.closest("[data-action]");
    if (!target) return;
    try {
      await handleAction(target);
    } catch (error) {
      showToast(error.message || "操作失败", "error");
    }
  });

  document.addEventListener("submit", async (event) => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || form.closest("#login-view")) return;
    event.preventDefault();
    const submit = form.querySelector('button[type="submit"]');
    setBusy(submit, true, "保存中…");
    try {
      await handleSubmit(form);
    } catch (error) {
      setBusy(submit, false);
      showToast(error.message || "提交失败", "error");
    }
  });

  $("#show-register").addEventListener("click", () => setAuthMode("register"));
  $("#show-login").addEventListener("click", () => setAuthMode("login"));
  loginForm.addEventListener("input", () => {
    $("#login-error").textContent = "";
  });
  registerForm.addEventListener("input", () => {
    $("#register-error").textContent = "";
  });

  loginForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    const submit = $("#login-submit");
    const errorNode = $("#login-error");
    errorNode.textContent = "";
    setBusy(submit, true, "正在登录…");
    try {
      const formData = new FormData(form);
      const user = await api("/api/auth/login", {
        method: "POST",
        body: {
          username: String(formData.get("username") || "").trim(),
          password: String(formData.get("password") || "")
        }
      });
      form.reset();
      await finishAuthentication(user, `欢迎，${user.nickname || user.username}`);
    } catch (error) {
      errorNode.textContent = error.message;
    } finally {
      setBusy(submit, false);
    }
  });

  registerForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const form = event.currentTarget;
    const submit = $("#register-submit");
    const errorNode = $("#register-error");
    const formData = new FormData(form);
    const password = String(formData.get("password") || "");
    const confirmPassword = String(formData.get("confirmPassword") || "");
    errorNode.textContent = "";
    if (password !== confirmPassword) {
      errorNode.textContent = "两次输入的密码不一致";
      return;
    }
    setBusy(submit, true, "正在注册…");
    try {
      const user = await api("/api/auth/register", {
        method: "POST",
        body: {
          username: String(formData.get("username") || "").trim(),
          nickname: String(formData.get("nickname") || "").trim(),
          phone: String(formData.get("phone") || "").trim(),
          password,
          confirmPassword
        }
      });
      form.reset();
      setAuthMode("login");
      await finishAuthentication(user, `注册成功，欢迎，${user.nickname || user.username}`);
    } catch (error) {
      errorNode.textContent = error.message;
    } finally {
      setBusy(submit, false);
    }
  });

  $("#logout-btn").addEventListener("click", async () => {
    try {
      await api("/api/auth/logout", { method: "POST" });
    } catch {
      // The local session may already be gone; returning to login is still correct.
    }
    location.hash = "";
    showLogin();
  });

  $("#menu-btn").addEventListener("click", () => setDrawer(true));
  $("#drawer-scrim").addEventListener("click", () => setDrawer(false));
  navList.addEventListener("click", () => setDrawer(false));
  window.addEventListener("hashchange", renderRoute);
  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && !modalRoot.hidden) closeModal();
  });

  async function boot() {
    try {
      const user = await api("/api/auth/me");
      showApp(user);
      if (!location.hash) location.hash = defaultRoute();
      else await renderRoute();
    } catch {
      showLogin();
    }
  }

  boot();
})();
