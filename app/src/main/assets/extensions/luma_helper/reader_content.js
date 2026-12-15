// Reader mode toggle in isolated content script world, triggered only by explicit user action.
(function () {
  const READER_ID = "luma-reader-overlay";
  try {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg || msg.action !== "toggle_reader") return;
      const existing = document.getElementById(READER_ID);
      if (existing) {
        existing.remove();
        document.documentElement.style.overflow = "";
        return;
      }
      const root =
        document.querySelector("article") ||
        document.querySelector("main") ||
        document.body;
      if (!root) return;

      const blocks = Array.from(
        root.querySelectorAll("h1, h2, h3, p, li, blockquote")
      )
        .map((el) => ({
          tag: el.tagName.toLowerCase(),
          text: (el.innerText || "").trim(),
        }))
        .filter((item) => item.text.length > 20 || item.tag.startsWith("h"));

      if (blocks.length === 0) return;

      const overlay = document.createElement("div");
      overlay.id = READER_ID;
      overlay.style.cssText =
        "position:fixed;inset:0;z-index:2147483647;background:#0B1022;color:#E8EDF8;overflow-y:auto;padding:28px 20px 80px;font-family:sans-serif;line-height:1.65;";

      const container = document.createElement("div");
      container.style.cssText = "max-width:680px;margin:0 auto;";

      const title = document.createElement("h1");
      title.textContent = document.title || "Reader View";
      title.style.cssText = "font-size:24px;line-height:1.3;margin-bottom:20px;color:#A8C7FA;";
      container.appendChild(title);

      blocks.forEach((b) => {
        const node = document.createElement(b.tag === "li" ? "p" : b.tag);
        node.textContent = b.tag === "li" ? "• " + b.text : b.text;
        if (b.tag.startsWith("h")) {
          node.style.cssText = "margin:20px 0 10px;color:#D4E1FF;";
        } else {
          node.style.cssText = "margin:0 0 14px;font-size:17px;";
        }
        container.appendChild(node);
      });

      overlay.appendChild(container);
      document.documentElement.style.overflow = "hidden";
      document.body.appendChild(overlay);
    });
  } catch (_) {}
})();
