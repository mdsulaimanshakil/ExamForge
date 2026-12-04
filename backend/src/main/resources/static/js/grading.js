(() => {
  const STEP = 0.25;

  function roundTwoDecimals(value) {
    return Math.round((value + Number.EPSILON) * 100) / 100;
  }

  function validateGroup(group) {
    const input = group.querySelector("[data-ef-marks-input]");
    const errorEl = group.querySelector("[data-ef-marks-error]");
    if (!input) return true;

    const raw = input.value.trim();
    const maxMarks = parseFloat(input.dataset.maxMarks || input.max || "0");
    if (raw === "") {
      if (errorEl) {
        errorEl.textContent = "";
        errorEl.classList.add("hidden");
      }
      input.setCustomValidity("");
      return true;
    }

    const num = Number(raw);
    let errorMsg = "";
    if (Number.isNaN(num) || num < 0 || num > maxMarks) {
      errorMsg = `Marks must be between 0 and ${maxMarks.toFixed(2)}.`;
    }

    if (errorEl) {
      errorEl.textContent = errorMsg;
      errorEl.classList.toggle("hidden", errorMsg === "");
    }
    input.setCustomValidity(errorMsg);
    return errorMsg === "";
  }

  function validateAll(groups, saveBtn) {
    let allValid = true;
    groups.forEach((group) => {
      if (!validateGroup(group)) {
        allValid = false;
      }
    });
    if (saveBtn) {
      saveBtn.disabled = !allValid;
    }
    return allValid;
  }

  function initGradingPage() {
    const groups = Array.from(document.querySelectorAll("[data-ef-marks-group]"));
    const saveBtn = document.getElementById("ef-save-grades-btn");
    const finalizeBtn = document.querySelector("[data-ef-finalize-btn]");
    const finalizeForm = document.getElementById("ef-finalize-form");
    const cards = Array.from(document.querySelectorAll("[data-ef-short-card]"));

    groups.forEach((group) => {
      const input = group.querySelector("[data-ef-marks-input]");
      const stepBtns = group.querySelectorAll("[data-ef-step]");
      if (!input) return;

      input.addEventListener("input", () => validateAll(groups, saveBtn));
      input.addEventListener("change", () => validateAll(groups, saveBtn));

      stepBtns.forEach((btn) => {
        btn.addEventListener("click", () => {
          const delta = parseFloat(btn.getAttribute("data-ef-step") || String(STEP));
          const maxMarks = parseFloat(input.dataset.maxMarks || input.max || "0");
          const current = input.value.trim() === "" ? 0 : parseFloat(input.value);
          const safeCurrent = Number.isNaN(current) ? 0 : current;
          const next = Math.min(maxMarks, Math.max(0, roundTwoDecimals(safeCurrent + delta)));
          input.value = next.toFixed(2);
          validateAll(groups, saveBtn);
        });
      });
    });

    validateAll(groups, saveBtn);

    if (finalizeBtn && finalizeForm) {
      finalizeBtn.addEventListener("click", () => {
        const confirmAction = () => finalizeForm.submit();
        if (typeof window.efConfirm === "function") {
          window.efConfirm({
            title: "Finalize attempt?",
            message: "Once finalized, total score and pass status are locked for result publication.",
            confirmLabel: "Finalize",
            destructive: false,
            onConfirm: confirmAction,
          });
        } else {
          confirmAction();
        }
      });
    }

    if (cards.length > 0) {
      let activeIndex = -1;
      const focusCard = (index) => {
        cards.forEach((c) => c.classList.remove("ring-2", "ring-primary"));
        activeIndex = index;
        const card = cards[activeIndex];
        card.classList.add("ring-2", "ring-primary");
        card.scrollIntoView({ behavior: "smooth", block: "center" });
      };

      document.addEventListener("keydown", (event) => {
        if (event.ctrlKey || event.metaKey || event.altKey) return;
        const target = event.target;
        const tag = target && target.tagName ? target.tagName.toUpperCase() : "";
        if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || (target && target.isContentEditable)) {
          return;
        }
        const key = event.key.toLowerCase();
        if (key === "j") {
          event.preventDefault();
          const next = activeIndex + 1 < cards.length ? activeIndex + 1 : 0;
          focusCard(next);
        } else if (key === "k") {
          event.preventDefault();
          const prev = activeIndex - 1 >= 0 ? activeIndex - 1 : cards.length - 1;
          focusCard(prev);
        }
      });
    }
  }

  document.addEventListener("DOMContentLoaded", initGradingPage);
})();

