// SPDX-License-Identifier: GPL-3.0-or-later
// Holds page copies between the content script and reader.html. They live in session storage,
// which is never written to disk, and are deleted as soon as reader.html picks them up.
"use strict";

const PREFIX = "page:";
const MAX_AGE_MS = 10 * 60 * 1000;

async function removeStale() {
  const items = await browser.storage.session.get(null);
  const now = Date.now();
  const stale = Object.keys(items).filter(
    key => key.startsWith(PREFIX) && now - (items[key]?.time ?? 0) > MAX_AGE_MS
  );
  if (stale.length > 0) {
    await browser.storage.session.remove(stale);
  }
}

async function store(id, html) {
  await removeStale();
  await browser.storage.session.set({ [PREFIX + id]: { html, time: Date.now() } });
  return true;
}

async function take(id) {
  const key = PREFIX + id;
  const items = await browser.storage.session.get(key);
  await browser.storage.session.remove(key);
  return items[key]?.html ?? null;
}

browser.runtime.onMessage.addListener(message => {
  switch (message?.action) {
    case "store":
      return store(String(message.id), String(message.html));
    case "take":
      return take(String(message.id));
    default:
      console.error("Kestrel reader view: unknown message", message?.action);
      return false;
  }
});
