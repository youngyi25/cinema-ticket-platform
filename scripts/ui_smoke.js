const fs = require("fs");
const path = require("path");
const { chromium } = require(
  "C:/Users/杨毅/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright"
);

const baseUrl = process.env.CINEMA_BASE_URL || "http://localhost:8080";
const chromePath = "C:/Program Files/Google/Chrome/Application/chrome.exe";
const outputDir = path.resolve(process.env.CINEMA_UI_OUTPUT_DIR || "target/ui-smoke");

function requiredEnv(name) {
  const value = process.env[name];
  if (!value) {
    throw new Error(`缺少环境变量 ${name}`);
  }
  return value;
}

const admin = {
  username: requiredEnv("CINEMA_ADMIN_USERNAME"),
  password: requiredEnv("CINEMA_ADMIN_PASSWORD")
};
const user = {
  username: requiredEnv("CINEMA_USER_USERNAME"),
  password: requiredEnv("CINEMA_USER_PASSWORD")
};

const expectedHalls = [
  {
    name: "1号厅",
    rows: 10,
    cols: 20,
    rowStarts: [7, 6, 4, 3, 3, 2, 2, 2, 2, 2],
    rowEnds: [14, 15, 17, 18, 18, 19, 19, 19, 19, 19],
    aisleColumns: [5, 16],
    preferredSessionId: Number(process.env.CINEMA_STANDARD_SESSION_ID || 2)
  },
  {
    name: "IMAX厅",
    rows: 15,
    cols: 24,
    rowStarts: [8, 7, 6, 5, 4, 4, 3, 3, 3, 2, 2, 2, 2, 2, 2],
    rowEnds: [17, 18, 19, 20, 21, 21, 22, 22, 22, 23, 23, 23, 23, 23, 23],
    aisleColumns: [7, 18],
    preferredSessionId: Number(process.env.CINEMA_IMAX_SESSION_ID || 4)
  },
  {
    name: "情侣厅",
    rows: 8,
    cols: 12,
    rowStarts: [4, 4, 3, 3, 2, 2, 2, 2],
    rowEnds: [9, 9, 10, 10, 11, 11, 11, 11],
    aisleColumns: [6, 7],
    preferredSessionId: Number(process.env.CINEMA_COUPLE_SESSION_ID || 5)
  }
];

const failures = [];
const browserErrors = [];

function check(condition, message) {
  if (!condition) failures.push(message);
}

function arraysEqual(left, right) {
  return left.length === right.length && left.every((value, index) => value === right[index]);
}

async function waitForPage(page, selector) {
  await page.waitForSelector(selector, { state: "visible", timeout: 15000 });
  await page.waitForFunction(() => {
    const view = document.querySelector("#view");
    return view
      && !view.querySelector(".loading-state")
      && !view.querySelector(".error-panel");
  }, { timeout: 15000 });
}

async function login(page, account) {
  await page.goto(baseUrl, { waitUntil: "networkidle" });
  await page.fill("#login-form input[name='username']", account.username);
  await page.fill("#login-form input[name='password']", account.password);
  await Promise.all([
    page.waitForFunction(() => !document.querySelector("#app-shell").hidden, { timeout: 15000 }),
    page.click("#login-submit")
  ]);
  await waitForPage(page, "#view");
}

async function apiData(page, apiPath) {
  return page.evaluate(async (url) => {
    const response = await fetch(url, { credentials: "same-origin" });
    const payload = await response.json();
    if (!response.ok || payload.code !== 0) {
      throw new Error(`${url} 返回 ${response.status}: ${payload.msg || "请求失败"}`);
    }
    return payload.data;
  }, apiPath);
}

function localDateKey(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

async function loadAvailableSessions(page, cinemaId) {
  const sessions = [];
  for (let offset = 0; offset < 7; offset++) {
    const date = new Date();
    date.setDate(date.getDate() + offset);
    const rows = await apiData(
      page,
      `/session/list?cinemaId=${cinemaId}&date=${localDateKey(date)}&availableOnly=true`
    );
    sessions.push(...rows);
  }
  return sessions;
}

async function resolveDemoHalls(page) {
  const cinemas = await apiData(page, "/cinema/list");
  const sessionsByCinema = new Map();
  const hallRows = [];

  for (const cinema of cinemas) {
    const halls = await apiData(page, `/cinema/${cinema.id}/halls`);
    for (const hall of halls) {
      hallRows.push({ ...hall, cinemaName: cinema.name });
    }
  }

  for (const expected of expectedHalls) {
    const hall = hallRows.find((candidate) => candidate.name === expected.name);
    if (!hall) {
      throw new Error(`没有找到演示影厅 ${expected.name}`);
    }
    if (!sessionsByCinema.has(hall.cinemaId)) {
      sessionsByCinema.set(hall.cinemaId, await loadAvailableSessions(page, hall.cinemaId));
    }
    const sessions = sessionsByCinema.get(hall.cinemaId);
    const hallSessions = sessions.filter((session) => Number(session.hallId) === Number(hall.id));
    const session = hallSessions.find((candidate) => Number(candidate.id) === expected.preferredSessionId)
      || hallSessions[0];
    if (!session) {
      throw new Error(`${expected.name} 没有可售场次，无法打开真实座位图`);
    }
    expected.id = Number(hall.id);
    expected.cinemaId = Number(hall.cinemaId);
    expected.sessionId = Number(session.id);
    const seats = await apiData(page, `/cinema/hall/${hall.id}/seats`);
    const seatsByRow = new Map();
    for (const seat of seats) {
      const row = Number(seat.rowNo);
      if (!seatsByRow.has(row)) seatsByRow.set(row, new Set());
      seatsByRow.get(row).add(Number(seat.colNo));
    }
    for (let row = 1; row <= expected.rows; row++) {
      const actualColumns = seatsByRow.get(row) || new Set();
      for (let col = expected.rowStarts[row - 1]; col <= expected.rowEnds[row - 1]; col++) {
        if (expected.aisleColumns.includes(col)) continue;
        if (!actualColumns.has(col)) {
          throw new Error(`${expected.name} 缺少目标布局座位 ${row}排${col}座`);
        }
      }
    }
    expected.targetRowWidths = expected.rowStarts
      .map((start, index) => expected.rowEnds[index] - start + 1
        - expected.aisleColumns.filter((col) => col >= start && col <= expected.rowEnds[index]).length);
    expected.targetSeatCount = expected.targetRowWidths.reduce((sum, value) => sum + value, 0);
    expected.seatCount = expected.targetSeatCount;
    expected.rowWidths = expected.targetRowWidths;
    if (seats.length !== expected.targetSeatCount) {
      throw new Error(
        `${expected.name} 当前座位应为 ${expected.targetSeatCount} 个，实际返回 ${seats.length} 个`
      );
    }
    const inactiveSeats = seats.filter((seat) => Number(seat.active) !== 1);
    if (inactiveSeats.length) {
      throw new Error(`${expected.name} 当前座位图中包含 ${inactiveSeats.length} 个停用座位`);
    }
  }

  return expectedHalls;
}

async function pageMetrics(page) {
  return page.evaluate(() => ({
    viewportWidth: window.innerWidth,
    documentWidth: document.documentElement.scrollWidth,
    bodyWidth: document.body.scrollWidth
  }));
}

async function capture(page, name) {
  if (await page.locator("#toast-root .toast").count()) {
    await page.waitForFunction(
      () => !document.querySelector("#toast-root .toast"),
      { timeout: 6000 }
    );
  }
  await page.screenshot({
    path: path.join(outputDir, name),
    fullPage: true,
    animations: "disabled"
  });
}

async function inspectBrowsePage(page, namePrefix) {
  const catalogTitles = ["流浪地球2", "消失的她", "长安三万里"];
  await page.evaluate(() => {
    document.querySelectorAll([
      ".cinema-hero-backdrop",
      ".hero-poster img",
      ".browse-page .movie-card .poster-wrap img"
    ].join(",")).forEach((image) => {
      image.loading = "eager";
    });
  });
  await page.waitForFunction(() => {
    const images = document.querySelectorAll([
      ".cinema-hero-backdrop",
      ".hero-poster img",
      ".browse-page .movie-card .poster-wrap img"
    ].join(","));
    return images.length > 0 && [...images].every((image) => image.complete);
  }, { timeout: 15000 });
  const metrics = await page.evaluate(() => {
    const cards = [...document.querySelectorAll(".browse-page .movie-card")];
    const cardDetails = cards.map((card) => {
      const image = card.querySelector(".poster-wrap img");
      return {
        title: card.querySelector(".movie-title-row h3")?.textContent.trim() || "",
        posterUrl: image?.getAttribute("src") || "",
        posterWidth: image?.naturalWidth || 0
      };
    });
    const images = [
      ...document.querySelectorAll([
        ".cinema-hero-backdrop",
        ".hero-poster img",
        ".browse-page .movie-card .poster-wrap img"
      ].join(","))
    ];
    const reelGroups = [...document.querySelectorAll(".movie-reel-group")];
    const reelCards = [...document.querySelectorAll(".movie-reel-group .movie-reel-card")];
    const reelImages = [...document.querySelectorAll(".movie-reel-group .movie-reel-poster img")];
    const reelTrack = document.querySelector(".movie-reel-track");
    const hero = document.querySelector(".cinema-hero");
    const showtimeLinks = [...document.querySelectorAll(".browse-page .showtime")];
    return {
      viewportWidth: window.innerWidth,
      documentWidth: document.documentElement.scrollWidth,
      bodyWidth: document.body.scrollWidth,
      heroVisible: Boolean(document.querySelector(".cinema-hero")?.getBoundingClientRect().height),
      movieCount: cards.length,
      cardDetails,
      posterCount: images.length,
      brokenPosters: images
        .filter((image) => image.complete && image.naturalWidth === 0)
        .map((image) => image.getAttribute("src")),
      pendingPosters: images.filter((image) => !image.complete).length,
      reelGroupCount: reelGroups.length,
      reelGroupSizes: reelGroups.map((group) => group.querySelectorAll(".movie-reel-card").length),
      reelDistinctTitles: new Set(reelCards.map((card) => (
        card.querySelector(".movie-reel-copy strong")?.textContent.trim() || ""
      )).filter(Boolean)).size,
      reelPosterCount: reelImages.length,
      reelBrokenPosters: reelImages
        .filter((image) => image.complete && image.naturalWidth === 0)
        .map((image) => image.getAttribute("src")),
      reelAnimationName: reelTrack ? getComputedStyle(reelTrack).animationName : "",
      reelAnimationDuration: reelTrack ? getComputedStyle(reelTrack).animationDuration : "",
      heroAnimationName: hero ? getComputedStyle(hero).animationName : "",
      showtimeCount: showtimeLinks.length,
      invalidShowtimeLinks: showtimeLinks
        .filter((link) => !/^#\/seats\?session=\d+$/.test(link.getAttribute("href") || ""))
        .map((link) => link.getAttribute("href"))
    };
  });

  check(metrics.heroVisible, `${namePrefix} browse page hero is not visible`);
  check(metrics.movieCount >= 3, `${namePrefix} browse page rendered only ${metrics.movieCount} movie cards`);
  check(metrics.posterCount >= 5, `${namePrefix} browse page rendered only ${metrics.posterCount} poster images`);
  check(metrics.brokenPosters.length === 0, `${namePrefix} browse page has broken posters: ${metrics.brokenPosters.join(", ")}`);
  check(metrics.pendingPosters === 0, `${namePrefix} browse page still has ${metrics.pendingPosters} pending poster images`);
  check(metrics.reelGroupCount === 2, `${namePrefix} movie reel rendered ${metrics.reelGroupCount} groups instead of 2`);
  check(
    metrics.reelGroupSizes.length === 2 && metrics.reelGroupSizes[0] === 10 && metrics.reelGroupSizes[1] === 10,
    `${namePrefix} movie reel group sizes are ${metrics.reelGroupSizes.join(",")} instead of 10,10`
  );
  check(metrics.reelDistinctTitles === 10, `${namePrefix} movie reel has ${metrics.reelDistinctTitles} distinct movies instead of 10`);
  check(metrics.reelPosterCount === 20, `${namePrefix} movie reel rendered ${metrics.reelPosterCount} posters instead of 20`);
  check(metrics.reelBrokenPosters.length === 0,
    `${namePrefix} movie reel has broken posters: ${metrics.reelBrokenPosters.join(", ")}`);
  check(metrics.reelAnimationName === "movie-reel-scroll",
    `${namePrefix} movie reel animation is ${metrics.reelAnimationName || "missing"}`);
  check(metrics.reelAnimationDuration && metrics.reelAnimationDuration !== "0s",
    `${namePrefix} movie reel animation duration is ${metrics.reelAnimationDuration || "missing"}`);
  check(metrics.heroAnimationName === "user-rise-in",
    `${namePrefix} hero entrance animation is ${metrics.heroAnimationName || "missing"}`);
  check(metrics.showtimeCount > 0, `${namePrefix} browse page has no bookable showtimes`);
  check(metrics.invalidShowtimeLinks.length === 0, `${namePrefix} browse page has invalid showtime links: ${metrics.invalidShowtimeLinks.join(", ")}`);
  const missingCatalogMovies = catalogTitles.filter((title) => !metrics.cardDetails.some((movie) => movie.title === title));
  check(missingCatalogMovies.length === 0, `${namePrefix} browse page is missing demo movies: ${missingCatalogMovies.join(", ")}`);
  const catalogPosterErrors = metrics.cardDetails
    .filter((movie) => catalogTitles.includes(movie.title))
    .filter((movie) => movie.posterWidth === 0 || !movie.posterUrl.startsWith("/assets/posters/"))
    .map((movie) => `${movie.title} (${movie.posterUrl || "missing"})`);
  check(catalogPosterErrors.length === 0, `${namePrefix} browse page catalog poster issues: ${catalogPosterErrors.join(", ")}`);
  check(
    metrics.documentWidth <= metrics.viewportWidth + 1 && metrics.bodyWidth <= metrics.viewportWidth + 1,
    `${namePrefix} browse page has page-level horizontal overflow`
  );
  return metrics;
}

async function inspectAdminDashboard(adminPage) {
  await waitForPage(adminPage, "#view .metric-grid");
  const metrics = await adminPage.evaluate(() => ({
    metrics: document.querySelectorAll("#view .metric-grid .metric").length,
    trendDays: document.querySelectorAll("[data-dashboard-trend] .dashboard-trend-day").length,
    hasStatusDistribution: Boolean(document.querySelector("[data-dashboard-status]")),
    hasHealthBand: Boolean(document.querySelector("#view .health-band")),
    viewportWidth: window.innerWidth,
    documentWidth: document.documentElement.scrollWidth
  }));
  check(metrics.metrics === 8, `Admin dashboard rendered ${metrics.metrics} metrics instead of 8`);
  check(metrics.trendDays === 7, `Admin dashboard rendered ${metrics.trendDays} trend days instead of 7`);
  check(metrics.hasStatusDistribution, "Admin dashboard is missing order status distribution");
  check(metrics.hasHealthBand, "Admin dashboard is missing reconciliation health status");
  check(
    metrics.documentWidth <= metrics.viewportWidth + 1,
    "Admin dashboard has page-level horizontal overflow"
  );
  return metrics;
}

async function inspectHallModal(adminPage, hall) {
  const row = adminPage.locator("#view .data-table tbody tr")
    .filter({ has: adminPage.locator("td.table-primary", { hasText: hall.name }) })
    .first();
  check(await row.count() > 0, `Admin venues is missing ${hall.name}`);
  if (!await row.count()) return null;

  await row.locator("[data-action='view-hall-layout']").click();
  await adminPage.waitForSelector(".hall-layout-preview .layout-grid-readonly .layout-cell", {
    state: "visible",
    timeout: 15000
  });
  const metrics = await adminPage.evaluate(({ rows, cols }) => {
    const grid = document.querySelector(".hall-layout-preview .layout-grid-readonly");
    const cells = [...grid.querySelectorAll(".layout-cell")];
    const rowSeatWidths = [];
    for (let index = 0; index < rows; index++) {
      const rowCells = cells.slice(index * cols, (index + 1) * cols);
      rowSeatWidths.push(rowCells.filter((cell) => (
        cell.classList.contains("seat-type-1")
        || cell.classList.contains("seat-type-2")
        || cell.classList.contains("seat-type-3")
        || cell.classList.contains("seat-type-4")
      )).length);
    }
    const rect = grid.getBoundingClientRect();
    return {
      rowSeatWidths,
      seats: cells.filter((cell) => !cell.classList.contains("is-aisle") && !cell.classList.contains("is-void")).length,
      aisles: cells.filter((cell) => cell.classList.contains("is-aisle")).length,
      voids: cells.filter((cell) => cell.classList.contains("is-void")).length,
      columns: getComputedStyle(grid).gridTemplateColumns.split(" ").length,
      width: rect.width,
      height: rect.height
    };
  }, hall);

  check(metrics.columns === hall.cols, `${hall.name} admin modal rendered ${metrics.columns} columns instead of ${hall.cols}`);
  check(arraysEqual(metrics.rowSeatWidths, hall.rowWidths), `${hall.name} admin modal row widths: ${metrics.rowSeatWidths.join(",")}`);
  check(metrics.seats === hall.seatCount, `${hall.name} admin modal rendered ${metrics.seats} seats instead of ${hall.seatCount}`);
  check(metrics.aisles > 0, `${hall.name} admin modal did not render internal aisles`);
  check(metrics.voids > 0, `${hall.name} admin modal did not render outer room voids`);
  check(metrics.width > metrics.height, `${hall.name} admin modal layout is not rectangular`);
  await capture(adminPage, `admin-hall-${hall.id}-desktop.png`);
  await adminPage.click(".modal-head [data-action='close-modal']");
  await adminPage.waitForSelector(".hall-layout-preview", { state: "detached", timeout: 10000 });
  return metrics;
}

async function selectScheduleHall(adminPage, hall) {
  await adminPage.evaluate((name) => {
    const select = document.querySelector("#schedule-hall");
    const option = [...select.options].find((candidate) => candidate.textContent.startsWith(name));
    if (!option) throw new Error(`排片页没有影厅 ${name}`);
    select.value = option.value;
    select.dispatchEvent(new Event("change", { bubbles: true }));
  }, hall.name);
  await adminPage.waitForFunction(
    ({ rows, cols, seatCount }) => {
      const map = document.querySelector("#schedule-hall-layout .schedule-hall-map");
      return map
        && map.querySelectorAll(".schedule-hall-seat").length === rows * cols
        && map.querySelectorAll(".schedule-hall-seat:not(.is-aisle):not(.is-void)").length === seatCount;
    },
    hall,
    { timeout: 15000 }
  );
}

async function inspectSchedulePreview(adminPage, hall) {
  await selectScheduleHall(adminPage, hall);
  const metrics = await adminPage.evaluate(({ rows, cols }) => {
    const map = document.querySelector("#schedule-hall-layout .schedule-hall-map");
    const cells = [...map.querySelectorAll(".schedule-hall-seat")];
    const rowSeatWidths = [];
    for (let index = 0; index < rows; index++) {
      const rowCells = cells.slice(index * cols, (index + 1) * cols);
      rowSeatWidths.push(rowCells.filter((cell) => !cell.classList.contains("is-aisle") && !cell.classList.contains("is-void")).length);
    }
    const rect = map.getBoundingClientRect();
    return {
      rowSeatWidths,
      seats: cells.filter((cell) => !cell.classList.contains("is-aisle") && !cell.classList.contains("is-void")).length,
      aisles: cells.filter((cell) => cell.classList.contains("is-aisle")).length,
      voids: cells.filter((cell) => cell.classList.contains("is-void")).length,
      columns: getComputedStyle(map).gridTemplateColumns.split(" ").length,
      width: rect.width,
      height: rect.height
    };
  }, hall);

  check(metrics.columns === hall.cols, `${hall.name} schedule preview rendered ${metrics.columns} columns instead of ${hall.cols}`);
  check(arraysEqual(metrics.rowSeatWidths, hall.rowWidths), `${hall.name} schedule preview row widths: ${metrics.rowSeatWidths.join(",")}`);
  check(metrics.seats === hall.seatCount, `${hall.name} schedule preview rendered ${metrics.seats} seats instead of ${hall.seatCount}`);
  check(metrics.aisles > 0, `${hall.name} schedule preview did not render internal aisles`);
  check(metrics.voids > 0, `${hall.name} schedule preview did not render outer room voids`);
  check(metrics.width > metrics.height, `${hall.name} schedule preview is not rectangular`);
  await capture(adminPage, `admin-schedule-hall-${hall.id}-desktop.png`);
  return metrics;
}

async function inspectSeatMap(page, hall, namePrefix) {
  await page.evaluate((sessionId) => {
    location.hash = `#/seats?session=${sessionId}`;
  }, hall.sessionId);
  await waitForPage(page, "#seat-map .seat");
  const metrics = await page.evaluate(() => {
    const map = document.querySelector("#seat-map");
    const rows = [...map.querySelectorAll(".seat-row")];
    const grid = map.querySelector(".seat-grid");
    const rect = map.getBoundingClientRect();
    return {
      rowSeatWidths: rows.map((row) => row.querySelectorAll(".seat").length),
      seats: map.querySelectorAll(".seat").length,
      aisles: map.querySelectorAll(".seat-aisle").length,
      voids: map.querySelectorAll(".seat-void").length,
      columns: getComputedStyle(grid).gridTemplateColumns.split(" ").length,
      width: rect.width,
      height: rect.height,
      documentWidth: document.documentElement.scrollWidth,
      viewportWidth: window.innerWidth
    };
  });

  check(metrics.rowSeatWidths.length === hall.rows, `${namePrefix} ${hall.name} rendered ${metrics.rowSeatWidths.length} rows instead of ${hall.rows}`);
  check(metrics.columns === hall.cols, `${namePrefix} ${hall.name} rendered ${metrics.columns} columns instead of ${hall.cols}`);
  check(arraysEqual(metrics.rowSeatWidths, hall.rowWidths), `${namePrefix} ${hall.name} row widths: ${metrics.rowSeatWidths.join(",")}`);
  check(metrics.seats === hall.seatCount, `${namePrefix} ${hall.name} rendered ${metrics.seats} seats instead of ${hall.seatCount}`);
  check(metrics.aisles > 0, `${namePrefix} ${hall.name} did not render internal aisles`);
  check(metrics.voids > 0, `${namePrefix} ${hall.name} did not render outer room voids`);
  check(metrics.width > metrics.height, `${namePrefix} ${hall.name} seat map is not rectangular`);
  check(
    metrics.documentWidth <= metrics.viewportWidth + 1,
    `${namePrefix} ${hall.name} caused page-level horizontal overflow`
  );
  return metrics;
}

async function inspectMobileSeatMap(page, hall) {
  const metrics = await page.evaluate(() => {
    const scroll = document.querySelector(".seat-scroll");
    return {
      viewportWidth: window.innerWidth,
      documentWidth: document.documentElement.scrollWidth,
      seatScrollClientWidth: scroll.clientWidth,
      seatScrollWidth: scroll.scrollWidth,
      initialScrollLeft: scroll.scrollLeft
    };
  });
  check(metrics.documentWidth <= metrics.viewportWidth + 1, `Mobile ${hall.name} caused page-level horizontal overflow`);
  check(metrics.seatScrollWidth > metrics.seatScrollClientWidth, `Mobile ${hall.name} does not use its horizontal seat scroller`);
  check(metrics.initialScrollLeft > 0, `Mobile ${hall.name} seat map did not center on initial render`);
  await page.evaluate(() => {
    const scroll = document.querySelector(".seat-scroll");
    scroll.scrollLeft = scroll.scrollWidth;
  });
  const scrolled = await page.evaluate(() => document.querySelector(".seat-scroll").scrollLeft);
  check(scrolled > 0, `Mobile ${hall.name} seat scroller cannot move horizontally`);
  const resetToStart = await page.evaluate(() => {
    const scroll = document.querySelector(".seat-scroll");
    scroll.scrollLeft = 0;
    return scroll.scrollLeft;
  });
  check(resetToStart === 0, `Mobile ${hall.name} seat scroller cannot return to the left edge`);
  return metrics;
}

async function run() {
  fs.mkdirSync(outputDir, { recursive: true });
  const browser = await chromium.launch({
    headless: true,
    executablePath: chromePath
  });

  const desktop = await browser.newContext({
    viewport: { width: 1440, height: 1000 },
    deviceScaleFactor: 1
  });
  const adminPage = await desktop.newPage();
  adminPage.on("console", (message) => {
    if (message.type() === "error") browserErrors.push(`console: ${message.text()}`);
  });
  adminPage.on("pageerror", (error) => browserErrors.push(`pageerror: ${error.message}`));
  adminPage.on("requestfailed", (request) => {
    browserErrors.push(`requestfailed: ${request.method()} ${request.url()} ${request.failure()?.errorText || ""}`);
  });

  await login(adminPage, admin);
  const demoHalls = await resolveDemoHalls(adminPage);
  const dashboardMetrics = await inspectAdminDashboard(adminPage);
  await capture(adminPage, "admin-dashboard-desktop.png");

  await adminPage.click("a[data-nav='#/admin/movies']");
  await waitForPage(adminPage, "#view .data-table");
  await capture(adminPage, "admin-movies-desktop.png");
  const movieMetrics = await pageMetrics(adminPage);
  check(movieMetrics.documentWidth <= movieMetrics.viewportWidth + 1, "Admin movies has page-level horizontal overflow");

  await adminPage.click("[data-action='new-movie']");
  await adminPage.waitForSelector("#movie-form", { state: "visible" });
  await capture(adminPage, "admin-movie-editor-desktop.png");
  const modalMetrics = await adminPage.evaluate(() => {
    const modal = document.querySelector(".modal");
    const form = document.querySelector("#movie-form");
    const poster = document.querySelector("#movie-poster-preview");
    const rect = modal.getBoundingClientRect();
    return {
      viewportWidth: window.innerWidth,
      viewportHeight: window.innerHeight,
      modal: { left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom },
      formWidth: form.getBoundingClientRect().width,
      posterWidth: poster.getBoundingClientRect().width
    };
  });
  check(modalMetrics.modal.left >= 0 && modalMetrics.modal.right <= modalMetrics.viewportWidth, "Movie modal exceeds desktop viewport width");
  check(modalMetrics.modal.top >= 0 && modalMetrics.modal.bottom <= modalMetrics.viewportHeight, "Movie modal exceeds desktop viewport height");
  check(modalMetrics.formWidth > 0 && modalMetrics.posterWidth > 0, "Movie editor fields or poster preview have zero width");
  await adminPage.click(".modal-head [data-action='close-modal']");

  await adminPage.click("a[data-nav='#/admin/venues']");
  await waitForPage(adminPage, "#hall-layout-grid .layout-cell");
  const designerMetrics = await adminPage.evaluate(() => {
    const grid = document.querySelector("#hall-layout-grid");
    const cells = [...grid.querySelectorAll(".layout-cell")];
    const columns = getComputedStyle(grid).gridTemplateColumns.split(" ").length;
    const rowWidths = [];
    for (let index = 0; index < cells.length; index += columns) {
      rowWidths.push(cells.slice(index, index + columns)
        .filter((cell) => !cell.classList.contains("is-aisle")).length);
    }
    return {
      columns,
      cells: cells.length,
      aisleCount: grid.querySelectorAll(".layout-cell.is-aisle").length,
      rowWidths,
      hasScreenHeader: [...document.querySelectorAll("#view .data-table th")]
        .some((header) => header.textContent.trim() === "银幕尺寸"),
      screenSizes: [...document.querySelectorAll("#view .data-table td .table-primary")]
        .map((cell) => cell.textContent.trim())
        .filter((text) => /^\d+(?:\.\d+)?\s*×\s*\d+(?:\.\d+)?\s*m$/.test(text)),
      screenWidth: document.querySelector("#hall-form [name='screenWidthMeters']")?.value || "",
      screenHeight: document.querySelector("#hall-form [name='screenHeightMeters']")?.value || ""
    };
  });
  check(designerMetrics.columns === 20, `Hall editor rendered ${designerMetrics.columns} columns instead of 20`);
  check(designerMetrics.cells === 200, `Hall editor rendered ${designerMetrics.cells} cells instead of 200`);
  check(designerMetrics.aisleCount > 0, "Hall editor did not render aisle cells");
  check(designerMetrics.rowWidths[0] < Math.max(...designerMetrics.rowWidths), "Hall editor template still has a full-width front row");
  check(designerMetrics.hasScreenHeader, "Hall list is missing the screen size column");
  check(designerMetrics.screenSizes.length >= 3, "Hall list did not show all demo screen sizes");
  check(designerMetrics.screenWidth === "16" && designerMetrics.screenHeight === "7",
    `Hall creation defaults are ${designerMetrics.screenWidth}x${designerMetrics.screenHeight} instead of 16x7`);

  const adminLayouts = {};
  for (const hall of demoHalls) {
    adminLayouts[hall.name] = await inspectHallModal(adminPage, hall);
  }
  await adminPage.waitForSelector("#hall-form", { state: "visible" });
  await adminPage.locator("[data-action='edit-hall']").first().click();
  await adminPage.waitForSelector("#hall-edit-form", { state: "visible" });
  const hallEditorMetrics = await adminPage.evaluate(() => {
    const form = document.querySelector("#hall-edit-form");
    const grid = form?.querySelector("#hall-edit-layout-grid");
    return {
      screenWidth: form?.elements.screenWidthMeters?.value || "",
      screenHeight: form?.elements.screenHeightMeters?.value || "",
      layoutCells: grid?.querySelectorAll(".layout-cell").length || 0,
      normalSeats: grid?.querySelectorAll(".seat-type-1").length || 0,
      aisles: grid?.querySelectorAll(".is-aisle").length || 0,
      hasLockedNotice: Boolean(form?.querySelector(".inline-notice.warning"))
    };
  });
  check(hallEditorMetrics.screenWidth === "16" && hallEditorMetrics.screenHeight === "7",
    `Hall editor screen size is ${hallEditorMetrics.screenWidth}x${hallEditorMetrics.screenHeight} instead of 16x7`);
  check(hallEditorMetrics.layoutCells === 200,
    `Hall editor loaded ${hallEditorMetrics.layoutCells} layout cells instead of 200`);
  check(hallEditorMetrics.normalSeats > 0 && hallEditorMetrics.aisles > 0,
    "Hall editor did not load the existing seat and aisle layout");
  check(hallEditorMetrics.hasLockedNotice,
    "Hall editor did not explain that a referenced layout is locked");
  await capture(adminPage, "admin-hall-editor-desktop.png");
  await adminPage.click(".modal-head [data-action='close-modal']");
  await adminPage.waitForSelector("#hall-edit-form", { state: "detached", timeout: 10000 });

  await adminPage.click("a[data-nav='#/admin/schedules']");
  await waitForPage(adminPage, "#schedule-hall-layout .schedule-hall-map");
  const schedulePreviews = {};
  for (const hall of demoHalls) {
    schedulePreviews[hall.name] = await inspectSchedulePreview(adminPage, hall);
  }
  await desktop.close();

  const userDesktop = await browser.newContext({
    viewport: { width: 1440, height: 1000 },
    deviceScaleFactor: 1
  });
  const userPage = await userDesktop.newPage();
  userPage.on("console", (message) => {
    if (message.type() === "error") browserErrors.push(`console: ${message.text()}`);
  });
  userPage.on("pageerror", (error) => browserErrors.push(`pageerror: ${error.message}`));
  userPage.on("requestfailed", (request) => {
    browserErrors.push(`requestfailed: ${request.method()} ${request.url()} ${request.failure()?.errorText || ""}`);
  });
  await login(userPage, user);
  await waitForPage(userPage, ".browse-page .movie-card");
  const browseDesktopMetrics = await inspectBrowsePage(userPage, "Desktop");
  await capture(userPage, "user-browse-desktop.png");

  const desktopSeatMaps = {};
  for (const hall of demoHalls) {
    desktopSeatMaps[hall.name] = await inspectSeatMap(userPage, hall, "Desktop");
    await capture(userPage, `user-seat-map-${hall.id}-desktop.png`);
  }
  await userDesktop.close();

  const mobile = await browser.newContext({
    viewport: { width: 390, height: 844 },
    deviceScaleFactor: 1,
    isMobile: true
  });
  const mobilePage = await mobile.newPage();
  mobilePage.on("console", (message) => {
    if (message.type() === "error") browserErrors.push(`mobile console: ${message.text()}`);
  });
  mobilePage.on("pageerror", (error) => browserErrors.push(`mobile pageerror: ${error.message}`));
  mobilePage.on("requestfailed", (request) => {
    browserErrors.push(`mobile requestfailed: ${request.method()} ${request.url()} ${request.failure()?.errorText || ""}`);
  });
  await login(mobilePage, user);
  await waitForPage(mobilePage, ".browse-page .movie-card");
  const browseMobileMetrics = await inspectBrowsePage(mobilePage, "Mobile");
  await capture(mobilePage, "user-browse-mobile.png");

  const mobileSeatMaps = {};
  for (const hall of demoHalls) {
    await inspectSeatMap(mobilePage, hall, "Mobile");
    mobileSeatMaps[hall.name] = await inspectMobileSeatMap(mobilePage, hall);
    await capture(mobilePage, `user-seat-map-${hall.id}-mobile.png`);
  }
  await mobile.close();

  const mobileAdmin = await browser.newContext({
    viewport: { width: 390, height: 844 },
    deviceScaleFactor: 1,
    isMobile: true
  });
  const mobileAdminPage = await mobileAdmin.newPage();
  await login(mobileAdminPage, admin);
  await waitForPage(mobileAdminPage, "#view .metric-grid");
  await capture(mobileAdminPage, "admin-dashboard-mobile.png");
  const mobileDashboardMetrics = await pageMetrics(mobileAdminPage);
  check(
    mobileDashboardMetrics.documentWidth <= mobileDashboardMetrics.viewportWidth + 1,
    "Mobile admin dashboard has page-level horizontal overflow"
  );
  await mobileAdminPage.evaluate(() => {
    location.hash = "#/admin/movies";
  });
  await waitForPage(mobileAdminPage, "#view .data-table");
  await capture(mobileAdminPage, "admin-movies-mobile.png");
  const mobileMovieTableMetrics = await mobileAdminPage.evaluate(() => {
    const tableWrap = document.querySelector("#view .table-wrap");
    return {
      viewportWidth: window.innerWidth,
      documentWidth: document.documentElement.scrollWidth,
      clientWidth: tableWrap.clientWidth,
      scrollWidth: tableWrap.scrollWidth
    };
  });
  check(
    mobileMovieTableMetrics.documentWidth <= mobileMovieTableMetrics.viewportWidth + 1,
    "Mobile movie list has page-level horizontal overflow"
  );
  check(
    mobileMovieTableMetrics.scrollWidth > mobileMovieTableMetrics.clientWidth,
    "Mobile movie list does not use its horizontal table scroller"
  );
  await mobileAdminPage.click("[data-action='new-movie']");
  await mobileAdminPage.waitForSelector("#movie-form", { state: "visible" });
  await capture(mobileAdminPage, "admin-movie-editor-mobile.png");
  const mobileAdminMetrics = await mobileAdminPage.evaluate(() => {
    const modal = document.querySelector(".modal");
    const rect = modal.getBoundingClientRect();
    return {
      viewportWidth: window.innerWidth,
      viewportHeight: window.innerHeight,
      documentWidth: document.documentElement.scrollWidth,
      modalLeft: rect.left,
      modalRight: rect.right
    };
  });
  check(
    mobileAdminMetrics.documentWidth <= mobileAdminMetrics.viewportWidth + 1,
    "Mobile movie editor has page-level horizontal overflow"
  );
  check(
    mobileAdminMetrics.modalLeft >= 0 && mobileAdminMetrics.modalRight <= mobileAdminMetrics.viewportWidth,
    "Mobile movie editor exceeds viewport width"
  );
  await mobileAdmin.close();

  await browser.close();

  const report = {
    baseUrl,
    screenshots: outputDir,
    halls: demoHalls.map((hall) => ({
      id: hall.id,
      name: hall.name,
      sessionId: hall.sessionId,
      rows: hall.rows,
      cols: hall.cols,
      rowWidths: hall.rowWidths,
      seats: hall.seatCount
    })),
    hallDesigner: designerMetrics,
    hallEditor: hallEditorMetrics,
    dashboard: dashboardMetrics,
    adminLayouts,
    schedulePreviews,
    browseDesktop: browseDesktopMetrics,
    browseMobile: browseMobileMetrics,
    desktopSeatMaps,
    mobileSeatMaps,
    browserErrors: [...new Set(browserErrors)],
    failures
  };
  console.log(JSON.stringify(report, null, 2));

  if (failures.length || browserErrors.length) {
    process.exitCode = 1;
  }
}

run().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
