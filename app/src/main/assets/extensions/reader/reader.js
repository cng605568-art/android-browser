// SPDX-License-Identifier: GPL-3.0-or-later
// Reader view page: extracts the article with Mozilla's Readability, removes anything that
// isn't plain article content, and shows it with the user's text size, font and colours.
"use strict";

/* global Readability */

const params = new URLSearchParams(location.search);
const articleUrl = params.get("url") ?? "";
const pageId = params.get("id");

const PREFS_KEY = "readerPrefs";
const FONT_SIZES = [14, 15, 16, 17, 18, 20, 22, 24, 27, 30];
const DEFAULT_PREFS = { size: 4, font: "sans", theme: "auto" };

const HTML_NS = "http://www.w3.org/1999/xhtml";

// Elements removed together with everything inside them.
const DROPPED = new Set([
  "SCRIPT", "STYLE", "NOSCRIPT", "TEMPLATE", "IFRAME", "FRAME", "FRAMESET", "OBJECT", "EMBED",
  "APPLET", "FORM", "INPUT", "BUTTON", "TEXTAREA", "SELECT", "OPTION", "LINK", "META", "BASE",
  "CANVAS", "DIALOG", "PORTAL",
]);

// Elements kept as they are. Anything else is unwrapped: its text stays, the tag goes.
const ALLOWED = new Set([
  "P", "BR", "HR", "H1", "H2", "H3", "H4", "H5", "H6", "A", "IMG", "PICTURE", "SOURCE",
  "FIGURE", "FIGCAPTION", "UL", "OL", "LI", "DL", "DT", "DD", "BLOCKQUOTE", "Q", "PRE", "CODE",
  "KBD", "SAMP", "VAR", "EM", "STRONG", "B", "I", "U", "S", "SMALL", "SUB", "SUP", "MARK",
  "ABBR", "CITE", "DFN", "TIME", "DEL", "INS", "SPAN", "DIV", "SECTION", "ARTICLE", "HEADER",
  "FOOTER", "ASIDE", "TABLE", "THEAD", "TBODY", "TFOOT", "TR", "TD", "TH", "CAPTION", "COL",
  "COLGROUP", "VIDEO", "AUDIO", "TRACK", "DETAILS", "SUMMARY", "WBR", "RUBY", "RT", "RP", "BDI",
  "BDO",
]);

const ATTRIBUTES = {
  "*": ["dir", "lang", "title", "class"],
  A: ["href"],
  IMG: ["src", "srcset", "sizes", "alt", "width", "height"],
  SOURCE: ["src", "srcset", "sizes", "type", "media"],
  VIDEO: ["src", "poster", "width", "height"],
  AUDIO: ["src"],
  TRACK: ["src", "kind", "srclang", "label"],
  TD: ["colspan", "rowspan"],
  TH: ["colspan", "rowspan", "scope"],
  OL: ["start", "reversed", "type"],
  LI: ["value"],
  TIME: ["datetime"],
  BLOCKQUOTE: ["cite"],
  Q: ["cite"],
  DEL: ["cite", "datetime"],
  INS: ["cite", "datetime"],
  COL: ["span"],
  COLGROUP: ["span"],
  DETAILS: ["open"],
};

const URL_ATTRIBUTES = new Set(["href", "src", "poster", "cite"]);

let prefs = { ...DEFAULT_PREFS };

function isWebUrl(value) {
  try {
    const { protocol } = new URL(value);
    return protocol === "http:" || protocol === "https:";
  } catch (error) {
    return false;
  }
}

function safeUrl(value, allowMail) {
  try {
    const { protocol } = new URL(value, articleUrl);
    return protocol === "http:" || protocol === "https:" || (allowMail && protocol === "mailto:");
  } catch (error) {
    return false;
  }
}

function cleanAttributes(element, tag) {
  const allowed = new Set([...ATTRIBUTES["*"], ...(ATTRIBUTES[tag] ?? [])]);
  for (const attribute of Array.from(element.attributes)) {
    const name = attribute.name.toLowerCase();
    const unsafeUrl = URL_ATTRIBUTES.has(name) && !safeUrl(attribute.value, name === "href");
    if (!allowed.has(name) || unsafeUrl) {
      element.removeAttribute(attribute.name);
    }
  }
  if (tag === "A") {
    element.setAttribute("rel", "noopener noreferrer");
  }
  if (tag === "VIDEO" || tag === "AUDIO") {
    element.setAttribute("controls", "");
  }
}

function cleanChildren(parent) {
  for (const node of Array.from(parent.childNodes)) {
    if (node.nodeType === Node.TEXT_NODE) {
      continue;
    }
    if (node.nodeType !== Node.ELEMENT_NODE) {
      node.remove();
      continue;
    }
    const tag = node.tagName.toUpperCase();
    if (node.namespaceURI !== HTML_NS || DROPPED.has(tag)) {
      node.remove();
      continue;
    }
    cleanChildren(node);
    if (ALLOWED.has(tag)) {
      cleanAttributes(node, tag);
    } else {
      node.replaceWith(...node.childNodes);
    }
  }
}

/** Parses article HTML into an inert template and keeps only safe, plain content. */
function sanitize(html) {
  const template = document.createElement("template");
  template.innerHTML = html;
  cleanChildren(template.content);
  return template.content;
}

function element(tag, properties = {}, children = []) {
  const node = document.createElement(tag);
  Object.assign(node, properties);
  node.append(...children);
  return node;
}

function readingMinutes(text, language) {
  const cjk = /^(zh|ja|ko)/i.test(language ?? "");
  const count = cjk ? text.replace(/\s/g, "").length / 2 : text.trim().split(/\s+/).length;
  return Math.max(1, Math.round(count / 230));
}

function hostOf(url) {
  try {
    return new URL(url).hostname.replace(/^www\./, "");
  } catch (error) {
    return "";
  }
}

function originalLink(text) {
  return element("a", { href: articleUrl, textContent: text, rel: "noopener noreferrer" });
}

function showMessage(text) {
  const container = document.getElementById("container");
  container.replaceChildren(
    element("p", { className: "status", textContent: text }),
    element("p", {}, [originalLink("Open the original page")])
  );
}

function render(article) {
  const host = hostOf(articleUrl);
  document.title = article.title || host;
  if (article.lang) {
    document.documentElement.lang = article.lang;
  }
  if (article.dir) {
    document.documentElement.dir = article.dir;
  }

  const meta = [];
  if (article.byline) {
    meta.push(article.byline.trim());
  }
  const minutes = readingMinutes(article.textContent ?? "", article.lang);
  meta.push(minutes === 1 ? "1 min read" : `${minutes} min read`);

  const site = element("a", { className: "site", href: articleUrl, textContent: article.siteName || host });
  site.rel = "noopener noreferrer";
  const content = element("div", { id: "content" });
  content.append(sanitize(article.content ?? ""));

  document.getElementById("container").replaceChildren(
    site,
    element("h1", { className: "title", textContent: article.title || host }),
    element("div", { className: "meta", textContent: meta.join(" · ") }),
    content,
    element("p", { className: "original" }, [originalLink("Original page")])
  );
}

async function storedPage() {
  if (!pageId) {
    return null;
  }
  try {
    return await browser.runtime.sendMessage({ action: "take", id: pageId });
  } catch (error) {
    console.error("Kestrel reader view: couldn't read the stored page", error);
    return null;
  }
}

async function downloadedPage() {
  const response = await fetch(articleUrl, { credentials: "include" });
  if (!response.ok) {
    throw new Error(`the site answered ${response.status}`);
  }
  return response.text();
}

function parse(html) {
  const doc = new DOMParser().parseFromString(html, "text/html");
  // Relative links and images must resolve against the article, not this page.
  const existing = doc.querySelector("base[href]");
  if (existing) {
    existing.href = new URL(existing.getAttribute("href"), articleUrl).href;
  } else {
    const base = doc.createElement("base");
    base.href = articleUrl;
    doc.head.prepend(base);
  }
  return new Readability(doc, { classesToPreserve: ["caption", "wp-caption-text"] }).parse();
}

async function loadArticle() {
  if (!isWebUrl(articleUrl)) {
    showMessage("This page can't be shown in reader view.");
    return;
  }
  let html = await storedPage();
  if (!html) {
    // After a restart or a reload the stored copy is gone, so download the page again.
    try {
      html = await downloadedPage();
    } catch (error) {
      console.error("Kestrel reader view: couldn't download the page", error);
      showMessage(`The page couldn't be loaded (${error.message}).`);
      return;
    }
  }
  const article = parse(html);
  if (!article || !article.content) {
    showMessage("This page doesn't look like an article.");
    return;
  }
  render(article);
}

// Settings

function applyPrefs() {
  const size = FONT_SIZES[Math.min(Math.max(prefs.size, 0), FONT_SIZES.length - 1)];
  document.documentElement.style.setProperty("--reader-font-size", `${size}px`);
  document.body.dataset.font = prefs.font;
  document.body.dataset.theme = prefs.theme;
  for (const button of document.querySelectorAll("#settings [data-font]")) {
    button.setAttribute("aria-pressed", String(button.dataset.font === prefs.font));
  }
  for (const button of document.querySelectorAll("#settings [data-theme]")) {
    button.setAttribute("aria-pressed", String(button.dataset.theme === prefs.theme));
  }
  document.getElementById("smaller").disabled = prefs.size <= 0;
  document.getElementById("larger").disabled = prefs.size >= FONT_SIZES.length - 1;
}

function updatePrefs(change) {
  prefs = { ...prefs, ...change };
  applyPrefs();
  browser.storage.local.set({ [PREFS_KEY]: prefs }).catch(error => {
    console.error("Kestrel reader view: couldn't save the text settings", error);
  });
}

async function loadPrefs() {
  try {
    const items = await browser.storage.local.get(PREFS_KEY);
    prefs = { ...DEFAULT_PREFS, ...(items[PREFS_KEY] ?? {}) };
  } catch (error) {
    console.error("Kestrel reader view: couldn't read the text settings", error);
  }
  applyPrefs();
}

function setPanelOpen(open) {
  document.getElementById("settings").hidden = !open;
  document.getElementById("settings-button").setAttribute("aria-expanded", String(open));
}

function setUpSettings() {
  const panel = document.getElementById("settings");
  const toggle = document.getElementById("settings-button");
  toggle.addEventListener("click", event => {
    event.stopPropagation();
    setPanelOpen(panel.hidden);
  });
  panel.addEventListener("click", event => event.stopPropagation());
  document.addEventListener("click", () => setPanelOpen(false));
  document.getElementById("smaller").addEventListener("click", () => updatePrefs({ size: prefs.size - 1 }));
  document.getElementById("larger").addEventListener("click", () => updatePrefs({ size: prefs.size + 1 }));
  for (const button of panel.querySelectorAll("[data-font]")) {
    button.addEventListener("click", () => updatePrefs({ font: button.dataset.font }));
  }
  for (const button of panel.querySelectorAll("[data-theme]")) {
    button.addEventListener("click", () => updatePrefs({ theme: button.dataset.theme }));
  }
}

setUpSettings();
loadPrefs().then(loadArticle).catch(error => {
  console.error("Kestrel reader view failed", error);
  showMessage("Reader view couldn't show this page.");
});
