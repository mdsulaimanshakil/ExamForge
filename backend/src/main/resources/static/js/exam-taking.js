(() => {
  const DEBOUNCE_MS = 1500;
  const PERIODIC_FLUSH_MS = 15000;
  const TIMER_TICK_MS = 500;
  const ACTIVITY_THROTTLE_MS = 5000;
  const MAX_ACTIVITY_SIGNALS = 200;
  const BACKOFF_MS = [2000, 4000, 8000, 16000, 30000];

  function readCookie(name) {
    const prefix = `${name}=`;
    const parts = document.cookie ? document.cookie.split(";") : [];
    for (const part of parts) {
      const trimmed = part.trim();
      if (trimmed.startsWith(prefix)) {
        return decodeURIComponent(trimmed.slice(prefix.length));
      }
    }
    return "";
  }

  function formatDuration(ms) {
    const totalSec = Math.max(0, Math.ceil(ms / 1000));
    const hrs = Math.floor(totalSec / 3600);
    const mins = Math.floor((totalSec % 3600) / 60);
    const secs = totalSec % 60;
    const pad = (n) => String(n).padStart(2, "0");
    return `${pad(hrs)}:${pad(mins)}:${pad(secs)}`;
  }

  function formatClockTime(date) {
    return date.toTimeString().slice(0, 8);
  }

  function isTypingTarget(target) {
    if (!target) return false;
    const tag = target.tagName ? target.tagName.toUpperCase() : "";
    return tag === "TEXTAREA" || tag === "SELECT" || (tag === "INPUT" && target.type !== "radio" && target.type !== "checkbox") || target.isContentEditable;
  }

  function isValidNumericString(raw) {
    if (raw === "") return false;
    return /^[+-]?(\d+(\.\d+)?|\.\d+)$/.test(raw);
  }

  function hasNonEmptyAnswer(answer) {
    if (!answer) return false;
    switch (answer.type) {
      case "MCQ":
        return answer.selectedOptionId != null;
      case "MULTI_SELECT":
        return Array.isArray(answer.selectedOptionIds) && answer.selectedOptionIds.length > 0;
      case "NUMERIC":
        return typeof answer.value === "string" && answer.value.trim() !== "";
      case "SHORT_ANSWER":
        return typeof answer.text === "string" && answer.text.trim() !== "";
      default:
        return false;
    }
  }

  function initExamRunner() {
    const bootstrapEl = document.getElementById("attempt-bootstrap");
    if (!bootstrapEl) return;

    let bootstrap;
    try {
      bootstrap = JSON.parse(bootstrapEl.textContent || "{}");
    } catch {
      return;
    }
    if (!bootstrap || !bootstrap.attemptId) return;

    const storageKey = `ef_attempt_${bootstrap.attemptId}`;
    const cards = Array.from(document.querySelectorAll("[data-question-index]"));
    const navButtons = Array.from(document.querySelectorAll("[data-ef-nav-btn]"));
    const saveIndicator = document.getElementById("ef-save-indicator");
    const offlineBanner = document.getElementById("ef-offline-banner");
    const timerPill = document.getElementById("ef-timer-pill");
    const timerText = document.getElementById("ef-timer-text");
    const timerAnnounce = document.getElementById("ef-timer-announce");
    const navProgress = document.getElementById("ef-nav-progress");
    const prevBtn = document.getElementById("ef-prev-btn");
    const nextBtn = document.getElementById("ef-next-btn");
    const clearBtn = document.getElementById("ef-clear-btn");
    const mobileNavBtn = document.getElementById("ef-mobile-nav-btn");
    const closeNavBtn = document.getElementById("ef-close-nav-btn");
    const navDrawer = document.getElementById("ef-navigator-drawer");
    const openReviewBtn = document.getElementById("ef-open-review-btn");
    const reviewModal = document.getElementById("ef-review-modal");
    const cancelReviewBtn = document.getElementById("ef-cancel-review-btn");
    const confirmSubmitBtn = document.getElementById("ef-confirm-submit-btn");

    const stateByEqId = new Map();
    const dirtyEqIds = new Set();

    let currentIndex = 0;
    let clockOffsetMs = Number.isFinite(Date.parse(bootstrap.serverNow))
      ? Date.parse(bootstrap.serverNow) - Date.now()
      : 0;
    let deadlineAtMs = Date.parse(bootstrap.deadlineAt || bootstrap.expiresAt);
    let warnedFiveMin = false;
    let warnedOneMin = false;
    let isSubmitting = false;
    let isLocked = false;
    let inFlightFlush = null;
    let debounceTimer = null;
    let retryTimer = null;
    let retryAttempt = 0;
    let lastActivitySentAtMs = 0;
    let activitySignalsSent = 0;

    // Seed initial state from server bootstrap
    for (const q of bootstrap.questions || []) {
      stateByEqId.set(q.examQuestionId, {
        examQuestionId: q.examQuestionId,
        position: q.position,
        type: q.type,
        answer: null,
        bookmarked: false,
        clientSeq: 0,
      });
    }
    for (const ans of bootstrap.initialAnswers || []) {
      const existing = stateByEqId.get(ans.examQuestionId);
      if (existing) {
        existing.answer = ans.answer || null;
        existing.bookmarked = Boolean(ans.bookmarked);
        existing.clientSeq = Number(ans.clientSeq || 0);
      }
    }

    // Merge any unsaved dirty answers preserved across reload in sessionStorage
    let restoredFromStorage = false;
    try {
      const raw = window.sessionStorage.getItem(storageKey);
      if (raw) {
        const stored = JSON.parse(raw);
        if (stored && typeof stored === "object") {
          for (const item of Object.values(stored)) {
            const target = stateByEqId.get(item.examQuestionId);
            if (target && Number(item.clientSeq || 0) > target.clientSeq) {
              target.answer = item.answer || null;
              target.bookmarked = Boolean(item.bookmarked);
              target.clientSeq = Number(item.clientSeq);
              dirtyEqIds.add(target.examQuestionId);
              restoredFromStorage = true;
            }
          }
        }
      }
    } catch {
      // Ignore storage access restrictions
    }

    function persistDirtyToSessionStorage() {
      try {
        if (dirtyEqIds.size === 0) {
          window.sessionStorage.removeItem(storageKey);
          return;
        }
        const payload = {};
        for (const eqId of dirtyEqIds) {
          const entry = stateByEqId.get(eqId);
          if (entry) {
            payload[String(eqId)] = {
              examQuestionId: eqId,
              answer: entry.answer,
              bookmarked: entry.bookmarked,
              clientSeq: entry.clientSeq,
            };
          }
        }
        window.sessionStorage.setItem(storageKey, JSON.stringify(payload));
      } catch {
        // Ignore quota errors
      }
    }

    function clearSessionStorage() {
      try {
        window.sessionStorage.removeItem(storageKey);
      } catch {
        // Ignore
      }
    }

    function buildHeaders() {
      const headers = { "Content-Type": "application/json" };
      const token = readCookie("XSRF-TOKEN") || bootstrap.csrfToken;
      if (token) {
        headers[bootstrap.csrfHeader || "X-XSRF-TOKEN"] = token;
      }
      return headers;
    }

    function setOfflineUi(offline) {
      if (offlineBanner) {
        offlineBanner.classList.toggle("hidden", !offline);
      }
    }

    function setSaveStatus(text, tone = "neutral") {
      if (!saveIndicator) return;
      saveIndicator.textContent = text;
      saveIndicator.classList.remove("border-warning/50", "text-warning", "border-destructive/50", "text-destructive");
      if (tone === "warning") {
        saveIndicator.classList.add("border-warning/50", "text-warning");
      } else if (tone === "error") {
        saveIndicator.classList.add("border-destructive/50", "text-destructive");
      }
    }

    function sendActivitySignal(eventType) {
      if (isLocked || isSubmitting || activitySignalsSent >= MAX_ACTIVITY_SIGNALS) return;
      if (navigator.onLine === false) return;
      const now = Date.now();
      if (now - lastActivitySentAtMs < ACTIVITY_THROTTLE_MS) return;

      lastActivitySentAtMs = now;
      activitySignalsSent += 1;

      try {
        fetch(`${bootstrap.apiBase}/events`, {
          method: "POST",
          credentials: "same-origin",
          headers: buildHeaders(),
          keepalive: true,
          body: JSON.stringify({
            eventType,
            clientTimestamp: new Date(now).toISOString(),
            metadata: { questionIndex: currentIndex + 1 },
          }),
        }).catch(() => {});
      } catch {
        // Non-invasive telemetry must never disrupt answering or autosave
      }
    }

    function syncCardDomFromState(eqId) {
      const card = document.getElementById(`ef-q-card-${eqId}`);
      const state = stateByEqId.get(eqId);
      if (!card || !state) return;

      if (state.type === "MCQ") {
        const selected = state.answer && state.answer.selectedOptionId != null ? String(state.answer.selectedOptionId) : null;
        card.querySelectorAll("[data-ef-mcq-input]").forEach((radio) => {
          radio.checked = selected !== null && radio.value === selected;
        });
      } else if (state.type === "MULTI_SELECT") {
        const selectedSet = new Set(
          state.answer && Array.isArray(state.answer.selectedOptionIds)
            ? state.answer.selectedOptionIds.map(String)
            : [],
        );
        card.querySelectorAll("[data-ef-multi-input]").forEach((cb) => {
          cb.checked = selectedSet.has(cb.value);
        });
      } else if (state.type === "NUMERIC") {
        const input = card.querySelector("[data-ef-numeric-input]");
        if (input) {
          input.value = state.answer && state.answer.value != null ? state.answer.value : "";
        }
      } else if (state.type === "SHORT_ANSWER") {
        const ta = card.querySelector("[data-ef-short-input]");
        const counter = card.querySelector("[data-ef-char-counter]");
        const val = state.answer && state.answer.text != null ? state.answer.text : "";
        if (ta) {
          ta.value = val;
        }
        if (counter) {
          counter.textContent = `${val.length} / ${bootstrap.maxShortAnswerLength || 5000}`;
        }
      }

      const flagBtn = card.querySelector("[data-ef-flag-btn]");
      const flagLabel = card.querySelector("[data-ef-flag-label]");
      if (flagBtn) {
        flagBtn.setAttribute("aria-pressed", String(state.bookmarked));
        flagBtn.classList.toggle("border-warning", state.bookmarked);
        flagBtn.classList.toggle("text-warning", state.bookmarked);
      }
      if (flagLabel) {
        flagLabel.textContent = state.bookmarked ? "★ Flagged" : "☆ Flag for Review";
      }
    }

    function updateNavigatorUi() {
      let answeredCount = 0;
      for (const state of stateByEqId.values()) {
        if (hasNonEmptyAnswer(state.answer)) {
          answeredCount++;
        }
      }
      const total = cards.length;
      if (navProgress) {
        navProgress.textContent = `${answeredCount} / ${total} answered`;
      }
      if (mobileNavBtn) {
        mobileNavBtn.textContent = `Questions (${answeredCount}/${total})`;
      }

      navButtons.forEach((btn) => {
        const idx = Number(btn.getAttribute("data-question-index"));
        const eqId = Number(btn.getAttribute("data-exam-question-id"));
        const state = stateByEqId.get(eqId);
        const isCurrent = idx === currentIndex;
        const isAnswered = state ? hasNonEmptyAnswer(state.answer) : false;
        const isFlagged = state ? state.bookmarked : false;

        btn.className =
          "flex h-10 items-center justify-center gap-0.5 rounded-lg font-mono text-xs font-semibold tabular-nums transition-colors ";
        if (isCurrent) {
          btn.className += "border-2 border-primary bg-primary/15 text-primary";
        } else if (isFlagged) {
          btn.className += "border border-warning bg-warning/20 text-foreground";
        } else if (isAnswered) {
          btn.className += "border border-success bg-success/20 text-foreground";
        } else {
          btn.className += "border border-border bg-background text-foreground hover:bg-muted";
        }

        const sr = btn.querySelector("[data-ef-nav-sr]");
        if (sr) {
          const parts = [];
          if (isCurrent) parts.push("current");
          parts.push(isAnswered ? "answered" : "unanswered");
          if (isFlagged) parts.push("flagged");
          sr.textContent = parts.join(", ");
        }
      });

      if (prevBtn) prevBtn.disabled = currentIndex <= 0;
      if (nextBtn) nextBtn.disabled = currentIndex >= cards.length - 1;
    }

    function showQuestion(index, focusHeading = true) {
      if (cards.length === 0) return;
      const clamped = Math.max(0, Math.min(index, cards.length - 1));
      currentIndex = clamped;
      cards.forEach((card, i) => {
        card.classList.toggle("hidden", i !== clamped);
      });
      if (focusHeading) {
        const heading = cards[clamped].querySelector("[data-ef-question-heading]");
        if (heading) heading.focus();
      }
      updateNavigatorUi();
    }

    function markDirty(eqId) {
      const state = stateByEqId.get(eqId);
      if (!state || isLocked) return;
      state.clientSeq += 1;
      dirtyEqIds.add(eqId);
      persistDirtyToSessionStorage();
      updateNavigatorUi();
      scheduleDebouncedFlush();
    }

    function scheduleDebouncedFlush() {
      if (debounceTimer) window.clearTimeout(debounceTimer);
      debounceTimer = window.setTimeout(() => {
        flushDirtyAnswers();
      }, DEBOUNCE_MS);
    }

    function scheduleRetry() {
      if (retryTimer || isLocked) return;
      const delay = BACKOFF_MS[Math.min(retryAttempt, BACKOFF_MS.length - 1)];
      retryAttempt++;
      setSaveStatus(`Offline — retrying in ${Math.round(delay / 1000)}s`, "warning");
      retryTimer = window.setTimeout(() => {
        retryTimer = null;
        flushDirtyAnswers();
      }, delay);
    }

    function handleClosedRedirect() {
      isLocked = true;
      isSubmitting = true;
      clearSessionStorage();
      if (typeof window.efToast === "function") {
        window.efToast("warning", "Exam time ended", "Redirecting to submission receipt.");
      }
      window.location.assign(bootstrap.submittedUrl);
    }

    function collectDirtyPayload() {
      const batch = [];
      for (const eqId of dirtyEqIds) {
        const entry = stateByEqId.get(eqId);
        if (entry) {
          batch.push({
            examQuestionId: entry.examQuestionId,
            answer: entry.answer,
            bookmarked: entry.bookmarked,
            clientSeq: entry.clientSeq,
          });
        }
      }
      return batch;
    }

    async function flushDirtyAnswers() {
      if (isLocked || dirtyEqIds.size === 0) return true;
      if (inFlightFlush) return inFlightFlush;
      if (navigator.onLine === false) {
        setOfflineUi(true);
        setSaveStatus("Offline — queued locally", "warning");
        return false;
      }

      const items = collectDirtyPayload();
      const sentSeqs = new Map(items.map((it) => [it.examQuestionId, it.clientSeq]));
      setSaveStatus("Saving…");

      inFlightFlush = (async () => {
        try {
          const res = await fetch(`${bootstrap.apiBase}/answers`, {
            method: "PUT",
            credentials: "same-origin",
            headers: buildHeaders(),
            body: JSON.stringify({ answers: items }),
          });

          if (res.status === 409) {
            handleClosedRedirect();
            return false;
          }
          if (!res.ok) {
            scheduleRetry();
            return false;
          }

          const ack = await res.json();
          if (ack && ack.serverTime) {
            const parsed = Date.parse(ack.serverTime);
            if (Number.isFinite(parsed)) {
              clockOffsetMs = parsed - Date.now();
            }
          }
          if (ack && ack.deadlineAt) {
            const nextDeadline = Date.parse(ack.deadlineAt);
            if (Number.isFinite(nextDeadline)) {
              deadlineAtMs = nextDeadline;
            }
          }

          for (const [eqId, sentSeq] of sentSeqs.entries()) {
            const current = stateByEqId.get(eqId);
            if (current && current.clientSeq <= sentSeq) {
              dirtyEqIds.delete(eqId);
            }
          }
          persistDirtyToSessionStorage();
          retryAttempt = 0;
          setOfflineUi(false);
          setSaveStatus(`Saved at ${formatClockTime(new Date())}`);
          return true;
        } catch {
          setOfflineUi(true);
          scheduleRetry();
          return false;
        } finally {
          inFlightFlush = null;
        }
      })();

      return inFlightFlush;
    }

    async function submitExam(isAutoExpire) {
      if (isSubmitting) return;
      isSubmitting = true;
      isLocked = true;
      if (debounceTimer) window.clearTimeout(debounceTimer);
      if (retryTimer) window.clearTimeout(retryTimer);

      if (confirmSubmitBtn) confirmSubmitBtn.disabled = true;
      if (openReviewBtn) openReviewBtn.disabled = true;
      if (isAutoExpire && timerText) {
        timerText.textContent = "Time is up — submitting…";
      }

      const finalAnswers = collectDirtyPayload();
      try {
        const res = await fetch(`${bootstrap.apiBase}/submit`, {
          method: "POST",
          credentials: "same-origin",
          headers: buildHeaders(),
          body: JSON.stringify({ answers: finalAnswers }),
        });

        if (res.ok || res.status === 409) {
          dirtyEqIds.clear();
          clearSessionStorage();
          window.location.assign(bootstrap.submittedUrl);
          return;
        }
        throw new Error(`HTTP ${res.status}`);
      } catch {
        isSubmitting = false;
        isLocked = false;
        if (confirmSubmitBtn) confirmSubmitBtn.disabled = false;
        if (openReviewBtn) openReviewBtn.disabled = false;
        setOfflineUi(true);
        if (typeof window.efToast === "function") {
          window.efToast("error", "Submission delayed", "Could not reach the server. Please check connection and click Submit Exam again.");
        }
      }
    }

    function openReviewModal() {
      if (!reviewModal) return;
      let answered = 0;
      let unanswered = 0;
      let flagged = 0;
      const flaggedOrEmpty = [];

      for (const state of stateByEqId.values()) {
        const isAns = hasNonEmptyAnswer(state.answer);
        if (isAns) answered++;
        else unanswered++;
        if (state.bookmarked) flagged++;
        if (!isAns || state.bookmarked) {
          flaggedOrEmpty.push({ position: state.position, isAns, isFlagged: state.bookmarked });
        }
      }

      const ansEl = document.getElementById("ef-review-answered");
      const unansEl = document.getElementById("ef-review-unanswered");
      const flagEl = document.getElementById("ef-review-flagged");
      const jumpWrap = document.getElementById("ef-review-jump-section");
      const jumpList = document.getElementById("ef-review-jump-list");

      if (ansEl) ansEl.textContent = String(answered);
      if (unansEl) unansEl.textContent = String(unanswered);
      if (flagEl) flagEl.textContent = String(flagged);

      if (jumpWrap && jumpList) {
        jumpList.innerHTML = "";
        jumpWrap.classList.toggle("hidden", flaggedOrEmpty.length === 0);
        for (const item of flaggedOrEmpty) {
          const btn = document.createElement("button");
          btn.type = "button";
          btn.className = "ef-btn-outline px-2.5 py-1 font-mono text-xs";
          btn.textContent = `Q${item.position}${item.isFlagged ? " ★" : ""}`;
          btn.addEventListener("click", () => {
            closeReviewModal();
            showQuestion(item.position - 1);
          });
          jumpList.appendChild(btn);
        }
      }

      reviewModal.classList.remove("hidden");
      reviewModal.setAttribute("aria-hidden", "false");
    }

    function closeReviewModal() {
      if (!reviewModal) return;
      reviewModal.classList.add("hidden");
      reviewModal.setAttribute("aria-hidden", "true");
    }

    function updateTimer() {
      if (!Number.isFinite(deadlineAtMs)) return;
      const serverNow = Date.now() + clockOffsetMs;
      const remaining = deadlineAtMs - serverNow;

      if (remaining <= 0) {
        if (timerPill) {
          timerPill.classList.remove("border-warning", "text-warning");
          timerPill.classList.add("border-destructive", "text-destructive");
        }
        submitExam(true);
        return;
      }

      if (timerText) {
        timerText.textContent = formatDuration(remaining);
      }

      if (remaining <= 60_000) {
        if (timerPill) {
          timerPill.classList.remove("border-warning", "text-warning", "border-border");
          timerPill.classList.add("border-destructive", "bg-destructive/15", "text-destructive", "animate-pulse");
        }
        if (!warnedOneMin) {
          warnedOneMin = true;
          if (timerAnnounce) timerAnnounce.textContent = "Warning: less than 1 minute remaining.";
          if (typeof window.efToast === "function") {
            window.efToast("warning", "1 minute remaining", "Answers will auto-submit when the countdown hits zero.");
          }
        }
      } else if (remaining <= 300_000) {
        if (timerPill) {
          timerPill.classList.remove("border-border");
          timerPill.classList.add("border-warning", "bg-warning/15", "text-warning");
        }
        if (!warnedFiveMin) {
          warnedFiveMin = true;
          if (timerAnnounce) timerAnnounce.textContent = "5 minutes remaining in this exam.";
          if (typeof window.efToast === "function") {
            window.efToast("warning", "5 minutes remaining", "Review any flagged questions soon.");
          }
        }
      }
    }

    // Wire inputs & controls
    cards.forEach((card) => {
      const eqId = Number(card.getAttribute("data-exam-question-id"));
      syncCardDomFromState(eqId);

      card.querySelectorAll("[data-ef-mcq-input]").forEach((radio) => {
        radio.addEventListener("change", () => {
          const state = stateByEqId.get(eqId);
          if (!state || isLocked) return;
          state.answer = { type: "MCQ", selectedOptionId: Number(radio.value) };
          markDirty(eqId);
        });
      });

      card.querySelectorAll("[data-ef-multi-input]").forEach((cb) => {
        cb.addEventListener("change", () => {
          const state = stateByEqId.get(eqId);
          if (!state || isLocked) return;
          const selected = Array.from(card.querySelectorAll("[data-ef-multi-input]:checked")).map((el) =>
            Number(el.value),
          );
          state.answer = selected.length > 0 ? { type: "MULTI_SELECT", selectedOptionIds: selected } : null;
          markDirty(eqId);
        });
      });

      const numInput = card.querySelector("[data-ef-numeric-input]");
      const numError = card.querySelector("[data-ef-numeric-error]");
      if (numInput) {
        numInput.addEventListener("input", () => {
          const state = stateByEqId.get(eqId);
          if (!state || isLocked) return;
          const trimmed = numInput.value.trim();
          if (trimmed === "") {
            if (numError) numError.classList.add("hidden");
            state.answer = null;
            markDirty(eqId);
            return;
          }
          if (!isValidNumericString(trimmed)) {
            if (numError) numError.classList.remove("hidden");
            return;
          }
          if (numError) numError.classList.add("hidden");
          state.answer = { type: "NUMERIC", value: trimmed };
          markDirty(eqId);
        });
      }

      const shortInput = card.querySelector("[data-ef-short-input]");
      const charCounter = card.querySelector("[data-ef-char-counter]");
      if (shortInput) {
        shortInput.addEventListener("input", () => {
          const state = stateByEqId.get(eqId);
          if (!state || isLocked) return;
          const text = shortInput.value;
          if (charCounter) {
            charCounter.textContent = `${text.length} / ${bootstrap.maxShortAnswerLength || 5000}`;
          }
          state.answer = text.trim() === "" ? null : { type: "SHORT_ANSWER", text };
          markDirty(eqId);
        });
      }

      const flagBtn = card.querySelector("[data-ef-flag-btn]");
      if (flagBtn) {
        flagBtn.addEventListener("click", () => {
          const state = stateByEqId.get(eqId);
          if (!state || isLocked) return;
          state.bookmarked = !state.bookmarked;
          syncCardDomFromState(eqId);
          markDirty(eqId);
        });
      }
    });

    navButtons.forEach((btn) => {
      btn.addEventListener("click", () => {
        showQuestion(Number(btn.getAttribute("data-question-index")));
        if (navDrawer && window.innerWidth < 1024) {
          navDrawer.classList.add("hidden");
        }
      });
    });

    prevBtn?.addEventListener("click", () => showQuestion(currentIndex - 1));
    nextBtn?.addEventListener("click", () => showQuestion(currentIndex + 1));

    clearBtn?.addEventListener("click", () => {
      const card = cards[currentIndex];
      if (!card || isLocked) return;
      const eqId = Number(card.getAttribute("data-exam-question-id"));
      const state = stateByEqId.get(eqId);
      if (!state) return;
      state.answer = null;
      syncCardDomFromState(eqId);
      markDirty(eqId);
    });

    mobileNavBtn?.addEventListener("click", () => {
      navDrawer?.classList.toggle("hidden");
    });
    closeNavBtn?.addEventListener("click", () => {
      navDrawer?.classList.add("hidden");
    });

    openReviewBtn?.addEventListener("click", openReviewModal);
    cancelReviewBtn?.addEventListener("click", closeReviewModal);
    confirmSubmitBtn?.addEventListener("click", () => submitExam(false));

    window.addEventListener("online", () => {
      setOfflineUi(false);
      retryAttempt = 0;
      flushDirtyAnswers();
    });
    window.addEventListener("offline", () => {
      setOfflineUi(true);
      setSaveStatus("Offline — queued locally", "warning");
    });

    window.addEventListener("beforeunload", (event) => {
      if (dirtyEqIds.size > 0 && !isSubmitting) {
        event.preventDefault();
        event.returnValue = "";
      }
    });

    document.addEventListener("keydown", (event) => {
      if (event.ctrlKey || event.metaKey || event.altKey) return;
      if (reviewModal && !reviewModal.classList.contains("hidden")) {
        if (event.key === "Escape") closeReviewModal();
        return;
      }
      if (isTypingTarget(event.target)) return;

      if (event.key === "ArrowLeft") {
        event.preventDefault();
        showQuestion(currentIndex - 1);
      } else if (event.key === "ArrowRight") {
        event.preventDefault();
        showQuestion(currentIndex + 1);
      } else if (event.key.toLowerCase() === "b") {
        const card = cards[currentIndex];
        card?.querySelector("[data-ef-flag-btn]")?.click();
      } else if (/^[1-9]$/.test(event.key)) {
        const card = cards[currentIndex];
        const optionInput = card?.querySelector(`[data-option-index="${event.key}"]`);
        if (optionInput) {
          event.preventDefault();
          optionInput.click();
        }
      }
    });

    document.addEventListener("visibilitychange", () => {
      if (document.hidden === true) {
        sendActivitySignal("TAB_HIDDEN");
      }
    });
    window.addEventListener("blur", () => {
      window.setTimeout(() => {
        if (!document.hidden) {
          sendActivitySignal("WINDOW_BLUR");
        }
      }, 50);
    });
    document.addEventListener("copy", () => sendActivitySignal("COPY_ATTEMPT"));
    document.addEventListener("paste", () => sendActivitySignal("PASTE_ATTEMPT"));

    showQuestion(0, false);
    setOfflineUi(navigator.onLine === false);
    if (restoredFromStorage) {
      flushDirtyAnswers();
    }

    updateTimer();
    window.setInterval(updateTimer, TIMER_TICK_MS);
    window.setInterval(() => {
      if (dirtyEqIds.size > 0) flushDirtyAnswers();
    }, PERIODIC_FLUSH_MS);
  }

  document.addEventListener("DOMContentLoaded", initExamRunner);
})();
