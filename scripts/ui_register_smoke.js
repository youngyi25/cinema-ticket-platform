const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { chromium } = require(
  "C:/Users/杨毅/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright"
);

const baseUrl = process.env.CINEMA_BASE_URL || "http://localhost:8080";
const chromePath = process.env.CINEMA_CHROME_PATH
  || "C:/Program Files/Google/Chrome/Application/chrome.exe";
const outputDir = path.resolve(process.env.CINEMA_UI_OUTPUT_DIR || "target/ui-register-smoke");

function account(suffix) {
  const phoneSuffix = String(Math.floor(Math.random() * 100000000)).padStart(8, "0");
  const password = `Ui!${crypto.randomBytes(18).toString("base64url")}9`;
  return {
    username: `ui${Date.now().toString().slice(-8)}${suffix}`,
    nickname: `注册影迷${suffix}`,
    phone: `139${phoneSuffix}`,
    password
  };
}

async function assertLayout(page, label) {
  const metrics = await page.evaluate(() => ({
    viewportWidth: document.documentElement.clientWidth,
    scrollWidth: document.documentElement.scrollWidth,
    form: (() => {
      const rect = document.querySelector("#register-form").getBoundingClientRect();
      return { left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom };
    })(),
    fields: Array.from(document.querySelectorAll("#register-form input")).map((input) => {
      const rect = input.getBoundingClientRect();
      return { name: input.name, left: rect.left, right: rect.right };
    })
  }));
  if (metrics.scrollWidth > metrics.viewportWidth + 1) {
    throw new Error(`${label} 注册页出现横向溢出: ${metrics.scrollWidth} > ${metrics.viewportWidth}`);
  }
  if (metrics.form.left < -1 || metrics.form.right > metrics.viewportWidth + 1) {
    throw new Error(`${label} 注册表单超出视口`);
  }
  for (const field of metrics.fields) {
    if (field.left < -1 || field.right > metrics.viewportWidth + 1) {
      throw new Error(`${label} 输入框 ${field.name} 超出视口`);
    }
  }
}

async function runScenario(browser, options) {
  const context = await browser.newContext({
    viewport: options.viewport,
    deviceScaleFactor: 1
  });
  const page = await context.newPage();
  const errors = [];
  page.on("console", (message) => {
    if (message.type() === "error") errors.push(`console: ${message.text()}`);
  });
  page.on("pageerror", (error) => errors.push(`pageerror: ${error.message}`));

  const credentials = account(options.suffix);
  await page.goto(baseUrl, { waitUntil: "networkidle" });
  await page.waitForSelector("#login-form", { state: "visible" });
  await page.click("#show-register");
  await page.waitForSelector("#register-form", { state: "visible" });
  await assertLayout(page, options.label);

  await page.fill("#register-form input[name='username']", credentials.username);
  await page.fill("#register-form input[name='nickname']", credentials.nickname);
  await page.fill("#register-form input[name='phone']", credentials.phone);
  await page.fill("#register-form input[name='password']", credentials.password);
  await page.fill(
    "#register-form input[name='confirmPassword']",
    `${credentials.password}-mismatch`
  );
  await page.click("#register-submit");
  await page.waitForFunction(() => (
    document.querySelector("#register-error").textContent.trim() === "两次输入的密码不一致"
  ));

  await page.fill("#register-form input[name='confirmPassword']", credentials.password);
  await page.screenshot({
    path: path.join(outputDir, `${options.name}-register-filled.png`),
    fullPage: true
  });
  await Promise.all([
    page.waitForFunction(() => !document.querySelector("#app-shell").hidden, { timeout: 15000 }),
    page.click("#register-submit")
  ]);
  await page.waitForFunction(() => {
    const view = document.querySelector("#view");
    return view && !view.querySelector(".loading-state") && !view.querySelector(".error-panel");
  }, { timeout: 15000 });

  await page.reload({ waitUntil: "networkidle" });
  await page.waitForFunction(() => !document.querySelector("#app-shell").hidden, { timeout: 15000 });
  const sessionUser = await page.evaluate(async () => {
    const response = await fetch("/api/auth/me", { credentials: "same-origin" });
    const payload = await response.json();
    return payload.code === 0 ? payload.data : null;
  });
  if (!sessionUser || sessionUser.username !== credentials.username || sessionUser.role !== "USER") {
    throw new Error(`${options.label} 注册后会话未保持`);
  }

  await page.screenshot({
    path: path.join(outputDir, `${options.name}-logged-in.png`),
    fullPage: true
  });
  if (errors.length > 0) {
    throw new Error(`${options.label} 浏览器错误:\n${errors.join("\n")}`);
  }
  await context.close();
  return {
    label: options.label,
    username: credentials.username,
    sessionRole: sessionUser.role
  };
}

async function main() {
  fs.mkdirSync(outputDir, { recursive: true });
  const browser = await chromium.launch({ executablePath: chromePath, headless: true });
  try {
    const results = [];
    results.push(await runScenario(browser, {
      name: "desktop",
      label: "桌面端",
      suffix: "1",
      viewport: { width: 1440, height: 960 }
    }));
    results.push(await runScenario(browser, {
      name: "mobile",
      label: "手机端",
      suffix: "2",
      viewport: { width: 390, height: 844 }
    }));
    console.log(JSON.stringify({ ok: true, results, outputDir }, null, 2));
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error.stack || error.message);
  process.exitCode = 1;
});
