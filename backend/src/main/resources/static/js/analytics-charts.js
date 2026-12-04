(function () {
  "use strict";

  function readJson(id) {
    var el = document.getElementById(id);
    if (!el) return null;
    try {
      return JSON.parse(el.textContent || "{}");
    } catch (e) {
      return null;
    }
  }

  function makeChart(canvasId, config) {
    var canvas = document.getElementById(canvasId);
    if (!canvas || typeof window.Chart === "undefined") return;
    new window.Chart(canvas.getContext("2d"), config);
  }

  function init() {
    var switcher = document.querySelector("[data-ef-exam-select]");
    if (switcher) {
      switcher.addEventListener("change", function () {
        if (switcher.value) {
          window.location.href = "/teacher/exams/" + switcher.value + "/analytics";
        }
      });
    }

    var examData = readJson("exam-analytics-data");
    if (examData && examData.histogramLabels) {
      makeChart("score-histogram-chart", {
        type: "bar",
        data: {
          labels: examData.histogramLabels,
          datasets: [{
            label: "Attempts",
            data: examData.histogramCounts || [],
            backgroundColor: "rgba(79, 70, 229, 0.78)",
            borderColor: "#4f46e5",
            borderWidth: 1,
            borderRadius: 6
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { display: false } },
          scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
        }
      });

      var p = examData.participation || {};
      makeChart("participation-donut-chart", {
        type: "doughnut",
        data: {
          labels: ["Submitted", "Auto-Submitted", "In Progress", "Not Attempted"],
          datasets: [{
            data: [p.submitted || 0, p.autoSubmitted || 0, p.inProgress || 0, p.notAttempted || 0],
            backgroundColor: ["#10b981", "#f59e0b", "#4f46e5", "#94a3b8"],
            borderWidth: 0
          }]
        },
        options: { responsive: true, maintainAspectRatio: false, cutout: "65%" }
      });
    }

    var studentData = readJson("student-analytics-data");
    if (studentData && Array.isArray(studentData.labels) && studentData.labels.length > 0) {
      makeChart("student-trend-chart", {
        type: "line",
        data: {
          labels: studentData.labels,
          datasets: [{
            label: "Score %",
            data: studentData.percentages || [],
            borderColor: "#4f46e5",
            backgroundColor: "rgba(79, 70, 229, 0.14)",
            fill: true,
            tension: 0.3
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          scales: { y: { min: 0, max: 100 } }
        }
      });
    }

    var adminData = readJson("admin-analytics-data");
    if (adminData && adminData.dailyLabels) {
      makeChart("admin-daily-chart", {
        type: "bar",
        data: {
          labels: adminData.dailyLabels,
          datasets: [{
            label: "Attempts Started",
            data: adminData.dailyCounts || [],
            backgroundColor: "rgba(16, 185, 129, 0.78)",
            borderRadius: 4
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { display: false } },
          scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
        }
      });
      makeChart("admin-roles-chart", {
        type: "doughnut",
        data: {
          labels: ["Admins", "Teachers", "Students"],
          datasets: [{
            data: adminData.roles || [0, 0, 0],
            backgroundColor: ["#ef4444", "#4f46e5", "#10b981"],
            borderWidth: 0
          }]
        },
        options: { responsive: true, maintainAspectRatio: false, cutout: "65%" }
      });
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();

