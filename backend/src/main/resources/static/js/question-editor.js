(() => {
  const form = document.getElementById("ef-question-form");
  if (!form) return;

  let isDirty = false;
  const optionsList = document.getElementById("ef-options-list");
  const optionsSec = document.getElementById("ef-options-section");
  const numericSec = document.getElementById("ef-numeric-section");
  const shortSec = document.getElementById("ef-short-section");
  const warningEl = document.getElementById("ef-option-warning");
  const stemInput = document.getElementById("stem");
  const marksInput = document.getElementById("defaultMarks");
  const tagsInput = document.getElementById("tagsText");

  function selectedType() {
    const checked = form.querySelector("[data-ef-type-radio]:checked");
    return checked ? checked.value : "MCQ";
  }

  function highlightTypeButtons() {
    form.querySelectorAll("[data-ef-type-radio]").forEach((radio) => {
      const lbl = radio.closest("label");
      if (!lbl) return;
      lbl.classList.toggle("border-primary", radio.checked);
      lbl.classList.toggle("bg-primary/10", radio.checked);
      lbl.classList.toggle("text-primary", radio.checked);
    });
  }

  function syncTypeSections() {
    const type = selectedType();
    highlightTypeButtons();
    optionsSec.classList.toggle("hidden", type !== "MCQ" && type !== "MULTI_SELECT");
    numericSec.classList.toggle("hidden", type !== "NUMERIC");
    shortSec.classList.toggle("hidden", type !== "SHORT_ANSWER");
    syncOptionIndexes();
    updatePreview();
  }

  function syncOptionIndexes() {
    const type = selectedType();
    const rows = Array.from(optionsList.querySelectorAll("[data-ef-option-row]"));
    rows.forEach((row, idx) => {
      const check = row.querySelector("[data-ef-opt-correct]");
      const input = row.querySelector("[data-ef-opt-content]");
      if (check) {
        check.name = `options[${idx}].correct`;
        check.dataset.mode = type;
      }
      if (input) {
        input.name = `options[${idx}].content`;
      }
    });
    validateOptionsWarning();
  }

  function validateOptionsWarning() {
    if (!warningEl) return;
    const type = selectedType();
    if (type !== "MCQ" && type !== "MULTI_SELECT") {
      warningEl.classList.add("hidden");
      return;
    }
    const checkedCount = Array.from(optionsList.querySelectorAll("[data-ef-opt-correct]"))
      .filter((c) => c.checked).length;
    if (type === "MCQ" && checkedCount !== 1) {
      warningEl.textContent = "MCQ questions require exactly 1 correct option.";
      warningEl.classList.remove("hidden");
    } else if (type === "MULTI_SELECT" && checkedCount < 1) {
      warningEl.textContent = "Multi-select questions require at least 1 correct option.";
      warningEl.classList.remove("hidden");
    } else {
      warningEl.classList.add("hidden");
    }
  }

  function addOptionRow(content = "", correct = false) {
    const row = document.createElement("div");
    row.className = "flex items-center gap-2";
    row.setAttribute("data-ef-option-row", "");
    row.innerHTML = `
      <input type="checkbox" class="h-4 w-4 accent-primary" data-ef-opt-correct ${correct ? "checked" : ""} />
      <input type="text" class="ef-input flex-1" placeholder="Option text..." data-ef-opt-content />
      <button type="button" class="ef-btn-ghost px-2 py-1 text-xs" data-ef-opt-up title="Move up">&uarr;</button>
      <button type="button" class="ef-btn-ghost px-2 py-1 text-xs" data-ef-opt-down title="Move down">&darr;</button>
      <button type="button" class="ef-btn-ghost px-2 py-1 text-xs text-destructive" data-ef-opt-remove>&times;</button>
    `;
    row.querySelector("[data-ef-opt-content]").value = content;
    optionsList.appendChild(row);
    syncOptionIndexes();
    updatePreview();
  }

  function updatePreview() {
    const type = selectedType();
    const previewType = document.getElementById("ef-preview-type");
    const previewMarks = document.getElementById("ef-preview-marks");
    const previewStem = document.getElementById("ef-preview-stem");
    const previewAnswer = document.getElementById("ef-preview-answer");

    if (previewType) previewType.textContent = type.replace("_", " ");
    if (previewMarks) previewMarks.textContent = `${marksInput?.value || "1.00"} marks`;
    if (previewStem) {
      const txt = stemInput?.value?.trim();
      previewStem.textContent = txt || "Your question prompt will appear here...";
    }
    if (!previewAnswer) return;
    previewAnswer.innerHTML = "";

    if (type === "MCQ" || type === "MULTI_SELECT") {
      const kind = type === "MCQ" ? "radio" : "checkbox";
      optionsList.querySelectorAll("[data-ef-option-row]").forEach((row, idx) => {
        const val = row.querySelector("[data-ef-opt-content]")?.value?.trim() || `Option ${idx + 1}`;
        const item = document.createElement("div");
        item.className = "flex items-center gap-2.5 rounded-lg border border-border px-3 py-2 text-sm";
        const icon = document.createElement("input");
        icon.type = kind;
        icon.disabled = true;
        const label = document.createElement("span");
        label.textContent = val;
        item.append(icon, label);
        previewAnswer.appendChild(item);
      });
    } else if (type === "NUMERIC") {
      previewAnswer.innerHTML = '<input type="text" disabled class="ef-input font-mono" placeholder="Student enters a number..." />';
    } else {
      previewAnswer.innerHTML = '<textarea disabled rows="3" class="ef-input" placeholder="Student types short answer..."></textarea>';
    }
  }

  optionsList?.addEventListener("click", (e) => {
    const row = e.target.closest("[data-ef-option-row]");
    if (!row) return;
    if (e.target.matches("[data-ef-opt-remove]")) {
      if (optionsList.querySelectorAll("[data-ef-option-row]").length > 1) {
        row.remove();
        syncOptionIndexes();
        updatePreview();
      }
    } else if (e.target.matches("[data-ef-opt-up]") && row.previousElementSibling) {
      optionsList.insertBefore(row, row.previousElementSibling);
      syncOptionIndexes();
      updatePreview();
    } else if (e.target.matches("[data-ef-opt-down]") && row.nextElementSibling) {
      optionsList.insertBefore(row.nextElementSibling, row);
      syncOptionIndexes();
      updatePreview();
    }
  });

  optionsList?.addEventListener("change", (e) => {
    if (e.target.matches("[data-ef-opt-correct]") && selectedType() === "MCQ" && e.target.checked) {
      optionsList.querySelectorAll("[data-ef-opt-correct]").forEach((box) => {
        if (box !== e.target) box.checked = false;
      });
    }
    validateOptionsWarning();
  });

  document.getElementById("ef-add-option")?.addEventListener("click", () => {
    isDirty = true;
    addOptionRow("", false);
  });

  form.querySelectorAll("[data-ef-type-radio]").forEach((r) =>
    r.addEventListener("change", () => {
      isDirty = true;
      syncTypeSections();
    })
  );

  form.addEventListener("input", () => {
    isDirty = true;
    updatePreview();
  });

  tagsInput?.addEventListener("input", () => {
    const lastToken = tagsInput.value.split(",").pop()?.trim() || "";
    if (lastToken.length < 1) return;
    fetch(`/api/v1/tags?q=${encodeURIComponent(lastToken)}`, { credentials: "same-origin" })
      .then((res) => (res.ok ? res.json() : []))
      .then((tags) => {
        const dl = document.getElementById("ef-tag-suggestions");
        if (!dl || !Array.isArray(tags)) return;
        dl.innerHTML = "";
        tags.forEach((t) => {
          const opt = document.createElement("option");
          opt.value = t.name;
          dl.appendChild(opt);
        });
      })
      .catch(() => {});
  });

  form.addEventListener("submit", () => {
    isDirty = false;
  });

  window.addEventListener("beforeunload", (e) => {
    if (isDirty) {
      e.preventDefault();
      e.returnValue = "";
    }
  });

  syncTypeSections();
})();

