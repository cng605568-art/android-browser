// SPDX-License-Identifier: GPL-3.0-or-later
// Runs in every web page. Tells the browser whether the page looks like an article, and on
// request stores a copy of the page for reader.html to show.
"use strict";

/* global isProbablyReaderable */

const NATIVE_APP = "kestrelReader";
let port = null;

function isReaderable() {
  if (location.protocol !== "http:" && location.protocol !== "https:") {
    return false;
  }
  // Home pages are lists of articles, not articles.
  if (location.pathname === "/" && !location.search) {
    return false;
  }
  try {
    return isProbablyReaderable(document, node => node.clientHeight > 0 && node.clientWidth > 0);
  } catch (error) {
    console.error("Kestrel reader view: the readability check failed", error);
    return false;
  }
}

function newId() {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, byte => byte.toString(16).padStart(2, "0")).join("");
}

function pageHtml() {
  const copy = document.documentElement.cloneNode(true);
  // Collapsed sections (mobile Wikipedia and others) are article text, only folded for space.
  for (const folded of copy.querySelectorAll('[hidden="until-found"]')) {
    folded.removeAttribute("hidden");
  }
  return "<!DOCTYPE html>\n" + copy.outerHTML;
}

async function storeCopy() {
  const id = newId();
  const html = pageHtml();
  try {
    await browser.runtime.sendMessage({ action: "store", id, html });
  } catch (error) {
    // reader.html downloads the page again when no stored copy is found.
    console.error("Kestrel reader view: couldn't store the page", error);
  }
  return id;
}

async function onMessage(message) {
  if (message.action !== "serialize") {
    return;
  }
  try {
    const id = await storeCopy();
    port?.postMessage({ type: "serialized", id, url: location.href });
  } catch (error) {
    console.error("Kestrel reader view: couldn't prepare the page", error);
    port?.postMessage({ type: "failed" });
  }
}

function connect() {
  port = browser.runtime.connectNative(NATIVE_APP);
  port.onMessage.addListener(onMessage);
  port.onDisconnect.addListener(() => {
    port = null;
  });
  port.postMessage({ type: "readerable", readerable: isReaderable(), url: location.href });
}

connect();

// Pages restored from the back/forward cache don't run this script again.
window.addEventListener("pageshow", event => {
  if (event.persisted && port === null) {
    connect();
  }
});

window.addEventListener("pagehide", () => {
  port?.disconnect();
  port = null;
});
