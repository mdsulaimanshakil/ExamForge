(() => {
  const THEME_KEY = "ef-theme";
  const SIDEBAR_KEY = "ef-sidebar-collapsed";

  function resolveDark(theme) {
    if (theme === "dark") return true;
    if (theme === "light") return false;
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function applyTheme(theme) {
    const isDark = resolveDark(theme);
    document.documentElement.classList.toggle("dark", isDark);
    document.querySelectorAll("[data-ef-theme-icon]").forEach((el) => {
      const mode = el.getAttribute("data-ef-theme-icon");
      el.classList.toggle("hidden", mode === "sun" ? !isDark : isDark);
    });
  }

  function initTheme() {
    const saved = localStorage.getItem(THEME_KEY) || "system";
    applyTheme(saved);

    if (window.matchMedia) {
      window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => {
        if ((localStorage.getItem(THEME_KEY) || "system") === "system") {
          applyTheme("system");
        }
      });
    }

    document.querySelectorAll("[data-ef-theme-toggle]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const isCurrentlyDark = document.documentElement.classList.contains("dark");
        const next = isCurrentlyDark ? "light" : "dark";
        localStorage.setItem(THEME_KEY, next);
        applyTheme(next);
      });
    });
  }

  function initSidebar() {
    const shell = document.getElementById("ef-shell");
    const sidebar = document.getElementById("ef-sidebar");
    const backdrop = document.getElementById("ef-sidebar-backdrop");
    if (!shell || !sidebar) return;

    if (localStorage.getItem(SIDEBAR_KEY) === "true") {
      shell.classList.add("ef-sidebar-collapsed");
    }

    document.querySelectorAll("[data-ef-sidebar-collapse]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const collapsed = shell.classList.toggle("ef-sidebar-collapsed");
        localStorage.setItem(SIDEBAR_KEY, String(collapsed));
      });
    });

    const openDrawer = () => {
      sidebar.classList.remove("-translate-x-full");
      if (backdrop) backdrop.classList.remove("hidden");
    };

    const closeDrawer = () => {
      sidebar.classList.add("-translate-x-full");
      if (backdrop) backdrop.classList.add("hidden");
    };

    document.querySelectorAll("[data-ef-sidebar-open]").forEach((btn) => {
      btn.addEventListener("click", openDrawer);
    });

    document.querySelectorAll("[data-ef-sidebar-close]").forEach((btn) => {
      btn.addEventListener("click", closeDrawer);
    });

    if (backdrop) {
      backdrop.addEventListener("click", closeDrawer);
    }

    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape") closeDrawer();
    });
  }

  function escapeHtml(text) {
    const div = document.createElement("div");
    div.textContent = text == null ? "" : String(text);
    return div.innerHTML;
  }

  window.efToast = function efToast(type, title, message, traceId) {
    let container = document.getElementById("ef-toast-container");
    if (!container) {
      container = document.createElement("div");
      container.id = "ef-toast-container";
      container.className = "ef-toast-container";
      container.setAttribute("aria-live", "polite");
      document.body.appendChild(container);
    }

    const kind = ["success", "error", "warning", "info"].includes(type) ? type : "info";
    const toast = document.createElement("div");
    toast.className = `ef-toast ef-toast-${kind}`;
    toast.setAttribute("role", kind === "error" ? "alert" : "status");

    const traceHtml = traceId
      ? `<button type="button" class="mt-1 text-xs font-mono underline text-[hsl(var(--muted-foreground))] hover:text-[hsl(var(--foreground))]" data-ef-copy-trace="${escapeHtml(traceId)}">Copy trace ID: ${escapeHtml(traceId)}</button>`
      : "";

    toast.innerHTML = `
      <div class="flex-1 min-w-0">
        <p class="text-sm font-semibold">${escapeHtml(title)}</p>
        ${message ? `<p class="mt-0.5 text-xs text-[hsl(var(--muted-foreground))]">${escapeHtml(message)}</p>` : ""}
        ${traceHtml}
      </div>
      <button type="button" aria-label="Dismiss notification" class="text-xs text-[hsl(var(--muted-foreground))] hover:text-[hsl(var(--foreground))]" data-ef-toast-close>&times;</button>
    `;

    const dismiss = () => toast.remove();
    toast.querySelector("[data-ef-toast-close]")?.addEventListener("click", dismiss);
    toast.querySelector("[data-ef-copy-trace]")?.addEventListener("click", (e) => {
      const id = e.currentTarget.getAttribute("data-ef-copy-trace");
      if (id && navigator.clipboard) {
        navigator.clipboard.writeText(id).catch(() => {});
        e.currentTarget.textContent = `Copied: ${id}`;
      }
    });

    container.appendChild(toast);
    const timeout = kind === "error" ? 6000 : 3000;
    window.setTimeout(dismiss, timeout);
  };

  window.efConfirm = function efConfirm({
    title = "Are you sure?",
    message = "",
    confirmLabel = "Confirm",
    destructive = false,
    onConfirm = () => {},
  } = {}) {
    const modal = document.getElementById("ef-confirm-modal");
    if (!modal) {
      if (window.confirm(`${title}\n\n${message}`)) onConfirm();
      return;
    }

    const titleEl = modal.querySelector("[data-ef-confirm-title]");
    const msgEl = modal.querySelector("[data-ef-confirm-message]");
    const confirmBtn = modal.querySelector("[data-ef-confirm-accept]");
    const cancelBtns = modal.querySelectorAll("[data-ef-confirm-cancel]");

    if (titleEl) titleEl.textContent = title;
    if (msgEl) msgEl.textContent = message;
    if (confirmBtn) {
      confirmBtn.textContent = confirmLabel;
      confirmBtn.className = destructive ? "ef-btn-destructive" : "ef-btn-primary";
    }

    const close = () => {
      modal.classList.add("hidden");
      modal.setAttribute("aria-hidden", "true");
    };

    const handleAccept = () => {
      close();
      onConfirm();
    };

    if (confirmBtn) {
      const cloned = confirmBtn.cloneNode(true);
      confirmBtn.replaceWith(cloned);
      cloned.addEventListener("click", handleAccept);
    }

    cancelBtns.forEach((btn) => {
      const cloned = btn.cloneNode(true);
      btn.replaceWith(cloned);
      cloned.addEventListener("click", close);
    });

    modal.classList.remove("hidden");
    modal.setAttribute("aria-hidden", "false");
  };

  function initHtmxErrorHandler() {
    document.body.addEventListener("htmx:responseError", (event) => {
      const xhr = event.detail && event.detail.xhr;
      if (!xhr) return;

      let title = `Request failed (${xhr.status})`;
      let message = "An unexpected error occurred. Please try again.";
      let traceId = null;

      try {
        const body = JSON.parse(xhr.responseText);
        if (body && typeof body === "object") {
          title = body.title || title;
          message = body.detail || message;
          traceId = body.traceId || null;
        }
      } catch {
        // Non-JSON response; keep generic safe message
      }

      window.efToast("error", title, message, traceId);
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    initTheme();
    initSidebar();
    initHtmxErrorHandler();
  });
})();

