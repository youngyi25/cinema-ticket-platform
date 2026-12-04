const fs = require("fs");
const path = require("path");
const { chromium } = require(
  "C:/Users/杨毅/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright"
);

const baseUrl = process.env.CINEMA_BASE_URL || "http://localhost:8080";
const chromePath = "C:/Program Files/Google/Chrome/Application/chrome.exe";
const outputDir = path.resolve(process.env.CINEMA_UI_OUTPUT_DIR || "target/ui-user-features");

function requiredEnv(name) {
  const value = process.env[name];
  if (!value) {
    throw new Error(`缺少环境变量 ${name}`);
  }
  return value;
}

const user = {
  username: requiredEnv("CINEMA_USER_USERNAME"),
  password: requiredEnv("CINEMA_USER_PASSWORD")
};

const failures = [];
const browserErrors = [];

function check(condition, message) {
  if (!condition) failures.push(message);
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

async function login(page) {
  await page.goto(baseUrl, { waitUntil: "networkidle" });
  await page.fill("#login-form input[name='username']", user.username);
  await page.fill("#login-form input[name='password']", user.password);
  await Promise.all([
    page.waitForFunction(() => !document.querySelector("#app-shell").hidden, { timeout: 15000 }),
    page.click("#login-submit")
  ]);
  await waitForPage(page, "#view");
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

async function pageMetrics(page) {
  return page.evaluate(() => ({
    viewportWidth: window.innerWidth,
    visualViewportWidth: window.visualViewport?.width ?? window.innerWidth,
    documentClientWidth: document.documentElement.clientWidth,
    outerWidth: window.outerWidth,
    screenWidth: window.screen.width,
    devicePixelRatio: window.devicePixelRatio,
    viewportMeta: document.querySelector("meta[name='viewport']")?.content || "",
    documentWidth: document.documentElement.scrollWidth,
    bodyWidth: document.body.scrollWidth
  }));
}

function checkViewportWidth(metrics, expectedWidth, viewportName, pageName) {
  check(metrics.viewportWidth <= expectedWidth + 1,
    `${viewportName} ${pageName}布局视口异常变宽：${metrics.viewportWidth}px，预期 ${expectedWidth}px`);
  check(metrics.documentClientWidth <= expectedWidth + 1,
    `${viewportName} ${pageName}文档视口异常变宽：${metrics.documentClientWidth}px，预期 ${expectedWidth}px`);
  check(metrics.visualViewportWidth <= expectedWidth + 1,
    `${viewportName} ${pageName}视觉视口异常变宽：${metrics.visualViewportWidth}px，预期 ${expectedWidth}px`);
  check(metrics.viewportMeta.includes("width=device-width"),
    `${viewportName} ${pageName}缺少 width=device-width 视口声明`);
}

async function selectDetailDate(page, index = 1) {
  const dateLink = page.locator(".detail-date-strip a").nth(index);
  await dateLink.scrollIntoViewIfNeeded();
  await page.waitForTimeout(150);
  const expectedHref = await dateLink.getAttribute("href");
  const clickTarget = await dateLink.evaluate((link) => {
    const rect = link.getBoundingClientRect();
    const x = rect.left + rect.width / 2;
    const y = rect.top + rect.height / 2;
    const hit = document.elementFromPoint(x, y);
    return {
      clickable: hit === link || link.contains(hit)
    };
  });
  check(clickTarget.clickable, "影片详情页日期按钮被其他元素遮挡");
  if (!clickTarget.clickable) return;
  await dateLink.evaluate((link) => link.click());
  await page.waitForFunction((href) => {
    const links = [...document.querySelectorAll(".detail-date-strip a")];
    return links.some((link) => link.getAttribute("href") === href && link.classList.contains("active"))
      && location.hash === href;
  }, expectedHref, { timeout: 15000 });
  await waitForPage(page, ".detail-schedule-panel");
}

async function visibleFormMetrics(page, formSelector) {
  return page.evaluate((selector) => {
    const form = document.querySelector(selector);
    if (!form) return null;
    const viewportWidth = window.innerWidth;
    const controls = [...form.children]
      .filter((node) => node.getBoundingClientRect().width > 0)
      .map((node) => {
        const rect = node.getBoundingClientRect();
        return {
          tag: node.tagName,
          className: node.className,
          left: rect.left,
          right: rect.right,
          top: rect.top,
          bottom: rect.bottom,
          scrollWidth: node.scrollWidth,
          clientWidth: node.clientWidth
        };
      });
    const outside = controls.filter((item) => item.left < -1 || item.right > viewportWidth + 1);
    const clipped = controls.filter((item) => item.scrollWidth > item.clientWidth + 1);
    return { controls, outside, clipped };
  }, formSelector);
}

async function movieTitles(page) {
  return page.locator(".browse-page .movie-card .movie-title-link h3").allTextContents();
}

async function submitMovieSearch(page, values) {
  const form = page.locator("#movie-search-form");
  for (const [name, value] of Object.entries(values)) {
    const field = form.locator(`[name="${name}"]`);
    if (await field.evaluate((node) => node.tagName === "SELECT")) {
      await field.selectOption(String(value));
    } else {
      await field.fill(String(value));
    }
  }
  await form.locator("button[type='submit']").click();
  await page.waitForFunction((expected) => {
    const query = new URLSearchParams(location.hash.split("?")[1] || "");
    return query.get("q") === expected.q
      && (query.get("genre") || "") === expected.genre
      && (query.get("language") || "") === expected.language
      && (query.get("rating") || "") === expected.rating
      && (query.get("sort") || "latest") === expected.sort;
  }, {
    q: values.q,
    genre: values.genre,
    language: values.language,
    rating: values.rating,
    sort: values.sort
  });
  await waitForPage(page, ".movie-search-panel");
}

async function inspectSearch(page, viewportName, expectedWidth) {
  await page.goto(`${baseUrl}/#/browse`, { waitUntil: "networkidle" });
  await waitForPage(page, ".browse-page .movie-card");

  const baselineTitles = await movieTitles(page);
  check(baselineTitles.length >= 3, `${viewportName} 初始片库少于 3 部，实际 ${baselineTitles.length} 部`);

  await submitMovieSearch(page, { q: "流浪地球", genre: "", language: "", rating: "", sort: "latest" });
  const keywordTitles = await movieTitles(page);
  check(keywordTitles.includes("流浪地球2"), `${viewportName} 关键词搜索未命中《流浪地球2》`);
  check(keywordTitles.length === 1, `${viewportName} 关键词搜索应只返回 1 部影片，实际 ${keywordTitles.length} 部`);

  const desktopForm = await visibleFormMetrics(page, "#movie-search-form");
  check(desktopForm && desktopForm.outside.length === 0, `${viewportName} 搜索控件超出视口`);
  check(desktopForm && desktopForm.clipped.length === 0, `${viewportName} 搜索控件存在文字裁切`);

  await submitMovieSearch(page, {
    q: "流浪地球",
    genre: "科幻",
    language: "汉语普通话",
    rating: "7",
    sort: "rating"
  });
  const filteredTitles = await movieTitles(page);
  const filterState = await page.evaluate(() => {
    const form = document.querySelector("#movie-search-form");
    return {
      q: form.elements.q.value,
      genre: form.elements.genre.value,
      language: form.elements.language.value,
      rating: form.elements.rating.value,
      sort: form.elements.sort.value,
      hash: location.hash,
      resultCopy: document.querySelector(".search-result-copy")?.textContent.replace(/\s+/g, " ").trim() || ""
    };
  });
  check(filteredTitles.length === 1 && filteredTitles[0] === "流浪地球2", `${viewportName} 类型/语言/评分组合筛选结果不正确`);
  check(filterState.genre === "科幻" && filterState.language === "汉语普通话" && filterState.rating === "7" && filterState.sort === "rating",
    `${viewportName} 搜索表单未回填当前筛选条件`);
  check(filterState.hash.includes("genre=") && filterState.hash.includes("language=") && filterState.hash.includes("rating=7") && filterState.hash.includes("sort=rating"),
    `${viewportName} 搜索条件未保留在 URL 中`);
  check(filterState.resultCopy.includes("4 项筛选"), `${viewportName} 搜索结果未显示筛选数量`);

  await submitMovieSearch(page, {
    q: "绝对不存在的影片 404",
    genre: "",
    language: "",
    rating: "",
    sort: "latest"
  });
  const emptyState = await page.locator("#browse-movies .empty-state").textContent();
  check((emptyState || "").includes("没有找到匹配影片"), `${viewportName} 无结果状态未正确展示`);
  check(await page.locator("#browse-movies .movie-card").count() === 0, `${viewportName} 无结果时仍渲染影片卡片`);

  await page.click("[data-action='clear-movie-filters']");
  await page.waitForFunction(() => location.hash === "#/browse");
  await waitForPage(page, ".browse-page .movie-card");
  const clearedTitles = await movieTitles(page);
  check(clearedTitles.length >= 3, `${viewportName} 清除筛选后未恢复完整片库`);

  await page.goto(
    `${baseUrl}/#/browse?q=%E9%95%BF%E5%AE%89&genre=%E5%8A%A8%E7%94%BB&rating=8&sort=release`,
    { waitUntil: "networkidle" }
  );
  await waitForPage(page, ".browse-page .movie-card");
  const restored = await page.evaluate(() => ({
    q: document.querySelector("#movie-search-form [name='q']")?.value,
    genre: document.querySelector("#movie-search-form [name='genre']")?.value,
    rating: document.querySelector("#movie-search-form [name='rating']")?.value,
    sort: document.querySelector("#movie-search-form [name='sort']")?.value,
    titles: [...document.querySelectorAll(".browse-page .movie-title-link h3")].map((node) => node.textContent.trim())
  }));
  check(restored.q === "长安" && restored.genre === "动画" && restored.rating === "8" && restored.sort === "release",
    `${viewportName} URL 直达后筛选条件未正确回填`);
  check(restored.titles.length === 1 && restored.titles[0] === "长安三万里",
    `${viewportName} URL 直达后搜索结果不正确`);

  const metrics = await pageMetrics(page);
  check(metrics.documentWidth <= metrics.viewportWidth + 1 && metrics.bodyWidth <= metrics.viewportWidth + 1,
    `${viewportName} 搜索页存在页面级横向溢出`);
  checkViewportWidth(metrics, expectedWidth, viewportName, "搜索页");
  await capture(page, `user-search-${viewportName}.png`);
  return { baselineTitles, keywordTitles, filteredTitles, restored, metrics };
}

async function inspectMovieDetail(page, viewportName, expectedWidth) {
  await page.locator(".movie-card .movie-title-link").click();
  await waitForPage(page, ".movie-detail-page");
  const movieTitle = (await page.locator(".movie-detail-copy h2").textContent()).trim();
  check(movieTitle === "长安三万里", `${viewportName} 影片详情页打开了错误影片：${movieTitle}`);

  const dateLinks = page.locator(".detail-date-strip a");
  check(await dateLinks.count() === 7, `${viewportName} 影片详情页未展示 7 天日期`);
  await selectDetailDate(page, 1);

  const detail = await page.evaluate(() => {
    const showtimes = [...document.querySelectorAll(".detail-showtime")];
    const availability = [...document.querySelectorAll(".seat-availability")].map((node) => node.textContent.trim());
    return {
      showtimeCount: showtimes.length,
      availability,
      validLinks: showtimes.every((node) => /^#\/seats\?session=\d+$/.test(node.getAttribute("href") || "")),
      hash: location.hash,
      activeDate: document.querySelectorAll(".detail-date-strip a")[1]?.classList.contains("active"),
      documentWidth: document.documentElement.scrollWidth,
      bodyWidth: document.body.scrollWidth,
      viewportWidth: window.innerWidth,
      visualViewportWidth: window.visualViewport?.width ?? window.innerWidth,
      documentClientWidth: document.documentElement.clientWidth,
      outerWidth: window.outerWidth,
      screenWidth: window.screen.width,
      devicePixelRatio: window.devicePixelRatio,
      viewportMeta: document.querySelector("meta[name='viewport']")?.content || ""
    };
  });
  check(detail.hash.includes("date=") && detail.activeDate, `${viewportName} 详情页日期切换未生效`);
  check(detail.showtimeCount > 0, `${viewportName} 明天没有可售场次`);
  check(detail.validLinks, `${viewportName} 详情页存在无效选座链接`);
  check(detail.availability.some((text) => /^余 \d+ 座$/.test(text)), `${viewportName} 场次未展示实时余座`);
  check(detail.availability.every((text) => /^(余 \d+ 座|已满座|选座查看余票)$/.test(text)), `${viewportName} 场次余座文案异常`);
  check(detail.documentWidth <= detail.viewportWidth + 1 && detail.bodyWidth <= detail.viewportWidth + 1,
    `${viewportName} 影片详情页存在页面级横向溢出`);
  checkViewportWidth(detail, expectedWidth, viewportName, "影片详情页");
  await capture(page, `user-detail-${viewportName}.png`);
  return { movieTitle, ...detail };
}

async function openWallet(page) {
  await page.evaluate(() => {
    location.hash = "#/orders";
  });
  await waitForPage(page, ".wallet-page");
}

async function createPendingOrderFromDetail(page) {
  if (!page.url().includes("#/movies/")) {
    await page.goto(
      `${baseUrl}/#/browse?q=%E9%95%BF%E5%AE%89&genre=%E5%8A%A8%E7%94%BB&rating=8&sort=release`,
      { waitUntil: "networkidle" }
    );
    await waitForPage(page, ".browse-page .movie-card");
    await page.locator(".movie-card .movie-title-link").click();
    await waitForPage(page, ".movie-detail-page");
    await selectDetailDate(page, 1);
  }

  const showtime = page.locator(".detail-showtime:not(.sold-out)").first();
  check(await showtime.count() > 0, "没有可用于创建订单的可售场次");
  if (!await showtime.count()) return null;
  await showtime.click();
  await waitForPage(page, "#seat-map .seat");
  const availableSeat = page.locator("#seat-map .seat:not([disabled])").first();
  check(await availableSeat.count() > 0, "座位图没有可选座位");
  if (!await availableSeat.count()) return null;
  await availableSeat.click();
  await page.click("#lock-order-btn");
  await page.waitForFunction(() => /^#\/orders\/\d+$/.test(location.hash), { timeout: 15000 });
  await waitForPage(page, ".detail-panel");
  return Number(new URL(page.url()).hash.split("/").pop());
}

async function inspectWallet(page, viewportName, createOrder, expectedWidth) {
  await openWallet(page);
  const beforeOrder = await page.evaluate(() => {
    const cards = document.querySelectorAll(".wallet-card").length;
    return {
      cards,
      emptyText: document.querySelector(".wallet-empty")?.textContent.replace(/\s+/g, " ").trim() || "",
      tabCount: document.querySelectorAll(".wallet-tab").length
    };
  });
  check(beforeOrder.tabCount === 4, `${viewportName} 票夹未展示 4 个订单状态标签`);
  if (beforeOrder.cards === 0) {
    check(beforeOrder.emptyText.includes("电影票夹还是空的"), `${viewportName} 空票夹状态不正确`);
  }

  let orderId = null;
  if (createOrder) {
    await page.evaluate(() => {
      location.hash = "#/browse?q=%E9%95%BF%E5%AE%89&genre=%E5%8A%A8%E7%94%BB&rating=8&sort=release";
    });
    await waitForPage(page, ".browse-page .movie-card");
    await page.locator(".movie-card .movie-title-link").click();
    await waitForPage(page, ".movie-detail-page");
    await selectDetailDate(page, 1);
    orderId = await createPendingOrderFromDetail(page);
    check(Boolean(orderId), `${viewportName} 未能创建待支付订单`);
  }

  await openWallet(page);
  const allOrders = await page.locator(".wallet-card").count();
  check(allOrders > 0, `${viewportName} 创建订单后票夹仍为空`);
  if (allOrders === 0) return { beforeOrder, orderId, allOrders };

  const walletSearch = page.locator("#wallet-filter-form input[name='q']");
  await walletSearch.fill("长安三万里");
  await Promise.all([
    page.waitForFunction(() => new URLSearchParams(location.hash.split("?")[1] || "").get("q") === "长安三万里"),
    page.locator("#wallet-filter-form button[type='submit']").click()
  ]);
  await waitForPage(page, ".wallet-panel");
  check(await page.locator(".wallet-card").count() > 0, `${viewportName} 票夹按影片名搜索未命中订单`);
  check((await page.locator("#wallet-filter-form input[name='q']").inputValue()) === "长安三万里",
    `${viewportName} 票夹搜索关键词未回填`);

  await page.locator("#wallet-filter-form input[name='q']").fill("不存在的订单 404");
  await page.locator("#wallet-filter-form button[type='submit']").click();
  await page.waitForFunction(
    () => document.querySelector("#wallet-filter-form input[name='q']")?.value === "不存在的订单 404"
  );
  await waitForPage(page, ".wallet-panel");
  const walletEmpty = await page.locator(".wallet-empty").textContent();
  check((walletEmpty || "").includes("没有匹配的订单"), `${viewportName} 票夹搜索无结果状态不正确`);
  await page.click("[data-action='clear-wallet-search']");
  await page.waitForFunction(() => !location.hash.includes("q="));
  await waitForPage(page, ".wallet-panel");

  const pendingTabCount = Number(
    (await page.locator(".wallet-tab[data-tab='pending'] strong").textContent()).trim()
  );
  if (pendingTabCount > 0) {
    await page.click(".wallet-tab[data-tab='pending']");
    await page.waitForFunction(() => location.hash.includes("tab=pending"));
    await waitForPage(page, ".wallet-panel");
    check(await page.locator(".wallet-tab[data-tab='pending']").getAttribute("aria-selected") === "true",
      `${viewportName} 待支付状态标签未激活`);
    check(await page.locator(".wallet-card .status", { hasText: "待支付" }).count() > 0,
      `${viewportName} 待支付订单状态标签缺失`);
    check(await page.locator(".wallet-card [data-action='mock-pay']").count() > 0,
      `${viewportName} 待支付订单缺少 Mock 支付入口`);

    const payButton = orderId
      ? page.locator(`.wallet-card [data-action='mock-pay'][data-order-id='${orderId}']`)
      : page.locator(".wallet-card [data-action='mock-pay']").first();
    await payButton.click();
    await page.waitForSelector("[data-action='confirm-pay']", { state: "visible" });
    await page.click("[data-action='confirm-pay']");
    await page.waitForSelector("#modal-root .modal", { state: "detached", timeout: 15000 });
    await waitForPage(page, ".wallet-panel");

    await page.click(".wallet-tab[data-tab='all']");
    await page.waitForFunction(() => location.hash === "#/orders");
    await waitForPage(page, ".wallet-panel");
    const changeSelector = orderId
      ? `.wallet-card [data-action='change-order'][data-order-id='${orderId}']`
      : ".wallet-card [data-action='change-order']";
    const refundSelector = orderId
      ? `.wallet-card [data-action='refund-order'][data-order-id='${orderId}']`
      : ".wallet-card [data-action='refund-order']";
    check(await page.locator(changeSelector).count() > 0,
      `${viewportName} 支付后票夹缺少改签入口`);
    check(await page.locator(refundSelector).count() > 0,
      `${viewportName} 支付后票夹缺少退票入口`);
  }

  const formMetrics = await visibleFormMetrics(page, "#wallet-filter-form");
  check(formMetrics && formMetrics.outside.length === 0, `${viewportName} 票夹搜索控件超出视口`);
  check(formMetrics && formMetrics.clipped.length === 0, `${viewportName} 票夹搜索控件存在文字裁切`);
  const metrics = await pageMetrics(page);
  check(metrics.documentWidth <= metrics.viewportWidth + 1 && metrics.bodyWidth <= metrics.viewportWidth + 1,
    `${viewportName} 票夹页存在页面级横向溢出`);
  checkViewportWidth(metrics, expectedWidth, viewportName, "票夹页");
  await capture(page, `user-wallet-${viewportName}.png`);
  return { beforeOrder, orderId, allOrders, formMetrics, metrics };
}

async function attachErrorCapture(page, prefix) {
  page.on("console", (message) => {
    if (message.type() === "error") browserErrors.push(`${prefix} console: ${message.text()}`);
  });
  page.on("pageerror", (error) => browserErrors.push(`${prefix} pageerror: ${error.message}`));
  page.on("requestfailed", (request) => {
    browserErrors.push(`${prefix} requestfailed: ${request.method()} ${request.url()} ${request.failure()?.errorText || ""}`);
  });
}

async function runViewport(browser, viewport, name, createOrder) {
  const context = await browser.newContext({
    viewport,
    deviceScaleFactor: 1,
    isMobile: viewport.width <= 430
  });
  const page = await context.newPage();
  await attachErrorCapture(page, name);
  await login(page);
  await waitForPage(page, ".browse-page .movie-card");
  const search = await inspectSearch(page, name, viewport.width);
  const detail = await inspectMovieDetail(page, name, viewport.width);
  const wallet = await inspectWallet(page, name, createOrder, viewport.width);
  await context.close();
  return { search, detail, wallet };
}

async function run() {
  fs.mkdirSync(outputDir, { recursive: true });
  const browser = await chromium.launch({
    headless: true,
    executablePath: chromePath
  });

  const desktop = await runViewport(browser, { width: 1440, height: 1000 }, "desktop", true);
  const mobile = await runViewport(browser, { width: 390, height: 844 }, "mobile", false);

  await browser.close();

  const report = {
    baseUrl,
    screenshots: outputDir,
    desktop,
    mobile,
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
