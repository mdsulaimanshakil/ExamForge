document.addEventListener('DOMContentLoaded', () => {
  const markInputs = document.querySelectorAll('[data-ef-marks-input]');
  const totalOut = document.getElementById('wizard-total-marks');
  const recalc = () => {
    if (!totalOut) return;
    let sum = 0;
    markInputs.forEach((el) => { sum += parseFloat(el.value) || 0; });
    totalOut.textContent = sum.toFixed(2);
  };
  markInputs.forEach((el) => el.addEventListener('input', recalc));

  const genBtn = document.querySelector('[data-ef-gen-code]');
  const codeInput = document.getElementById('wizard-access-code');
  if (genBtn && codeInput) {
    genBtn.addEventListener('click', () => {
      const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
      let out = '';
      for (let i = 0; i < 6; i++) out += chars[Math.floor(Math.random() * chars.length)];
      codeInput.value = out;
    });
  }

  const startEl = document.getElementById('wizard-window-start');
  const endEl = document.getElementById('wizard-window-end');
  const warnEl = document.getElementById('wizard-window-warn');
  const checkWindow = () => {
    if (!startEl || !endEl || !warnEl) return;
    const bad = startEl.value && endEl.value && endEl.value <= startEl.value;
    warnEl.classList.toggle('hidden', !bad);
  };
  if (startEl && endEl) {
    startEl.addEventListener('change', checkWindow);
    endEl.addEventListener('change', checkWindow);
  }
});

