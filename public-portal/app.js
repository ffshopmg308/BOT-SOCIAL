(function () {
  "use strict";

  const cfg = window.PRTURBO_PUBLIC_CONFIG || {};
  const SUPABASE_URL = String(cfg.SUPABASE_URL || "").trim().replace(/\/+$/, "");
  const SUPABASE_ANON_KEY = String(cfg.SUPABASE_ANON_KEY || "").trim();

  let allAvailableCodes = [];
  let leaderboardRows = [];
  let latestUpdate = null;

  const $ = (id) => document.getElementById(id);

  function isConfigured() {
    return (
      SUPABASE_URL.startsWith("https://") &&
      !SUPABASE_URL.includes("TON-PROJET") &&
      SUPABASE_ANON_KEY.length > 20 &&
      !SUPABASE_ANON_KEY.includes("TA_CLE_ANON")
    );
  }

  function isSafeHttpsUrl(raw) {
    const s = String(raw || "").trim();
    if (!s) return false;
    try {
      const parsed = new URL(s);
      return parsed.protocol === "https:";
    } catch (_) {
      return false;
    }
  }

  function clearNode(node) {
    while (node.firstChild) {
      node.removeChild(node.firstChild);
    }
  }

  function showToast(msg) {
    const el = $("toast");
    el.textContent = String(msg || "");
    el.classList.remove("hidden");
    window.clearTimeout(showToast._t);
    showToast._t = window.setTimeout(() => el.classList.add("hidden"), 2600);
  }

  function formatUsd(val) {
    const n = Number(val || 0);
    return `$${isFinite(n) ? n.toFixed(2) : "0.00"}`;
  }

  function formatDate(iso) {
    if (!iso) return "";
    try {
      return new Date(iso).toLocaleDateString("fr-FR", {
        day: "2-digit",
        month: "2-digit",
      });
    } catch (_) {
      return "";
    }
  }

  async function copyCode(code) {
    try {
      await navigator.clipboard.writeText(code);
      showToast(`Code ${code} copié !`);
    } catch (_) {
      showToast("Copie manuelle : " + code);
    }
  }

  function renderUpdateBanner() {
    const banner = $("update-banner");
    const u = latestUpdate;
    if (!u || (!u.update_required && !isSafeHttpsUrl(u.update_download_url))) {
      banner.classList.add("hidden");
      return;
    }

    $("update-badge").textContent = u.update_required ? "MAJ OBLIGATOIRE" : "MISE À JOUR";
    $("update-version-title").textContent = `PR-Turbo v${u.latest_version_name || "1.0.5"} disponible`;
    const sizeBadge = $("update-size-badge");
    if (u.update_apk_size) {
      sizeBadge.textContent = String(u.update_apk_size);
      sizeBadge.classList.remove("hidden");
    } else {
      sizeBadge.classList.add("hidden");
    }

    $("update-changelog").textContent = String(
      u.update_changelog || "Télécharge la dernière version pour continuer à utiliser PR-Turbo."
    );

    const dl = $("update-download-link");
    if (isSafeHttpsUrl(u.update_download_url)) {
      dl.href = String(u.update_download_url).trim();
      dl.classList.remove("hidden");
    } else {
      dl.removeAttribute("href");
      dl.classList.add("hidden");
    }

    banner.classList.remove("hidden");
  }

  function renderCodes() {
    const wrap = $("codes-list");
    const empty = $("codes-empty");
    const query = String($("code-search-input").value || "").trim().toUpperCase();
    clearNode(wrap);

    const filtered = allAvailableCodes.filter((row) => {
      const code = String(row.code || "").toUpperCase();
      return !query || code.includes(query);
    });

    $("codes-count-badge").textContent = `${filtered.length} dispo`;
    if (filtered.length === 0) {
      empty.classList.remove("hidden");
      return;
    }
    empty.classList.add("hidden");

    filtered.forEach((row) => {
      const codeStr = String(row.code || "");
      const card = document.createElement("div");
      card.className = "code-card";
      card.setAttribute("role", "listitem");

      const info = document.createElement("div");
      info.className = "code-info";

      const value = document.createElement("strong");
      value.className = "code-value";
      value.textContent = codeStr;
      info.appendChild(value);

      const meta = document.createElement("span");
      meta.className = "code-meta";
      const kind = row.is_custom ? "Personnalisé" : "Standard";
      const dt = formatDate(row.created_at);
      meta.textContent = dt ? `${kind} • ${dt}` : kind;
      info.appendChild(meta);

      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "btn btn-copy";
      btn.textContent = "Copier";
      btn.setAttribute("aria-label", `Copier le code ${codeStr}`);
      btn.addEventListener("click", () => copyCode(codeStr));

      card.appendChild(info);
      card.appendChild(btn);
      wrap.appendChild(card);
    });
  }

  function renderLeaderboard() {
    const tbody = $("leaderboard-tbody");
    clearNode(tbody);
    $("leaderboard-badge").textContent = `Top ${leaderboardRows.length}`;

    if (leaderboardRows.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 5;
      td.className = "muted";
      td.textContent = "Aucun bot classé pour le moment.";
      tr.appendChild(td);
      tbody.appendChild(tr);
      return;
    }

    leaderboardRows.forEach((row, index) => {
      const rank = index + 1;
      const tr = document.createElement("tr");

      const rankTd = document.createElement("td");
      const pill = document.createElement("span");
      pill.className = `rank-pill${rank <= 3 ? " rank-top" : ""}`;
      pill.textContent = rank === 1 ? "🥇 1" : rank === 2 ? "🥈 2" : rank === 3 ? "🥉 3" : `#${rank}`;
      rankTd.appendChild(pill);
      tr.appendChild(rankTd);

      const userTd = document.createElement("td");
      userTd.textContent = `${row.avatar_emoji || "⚡"} ${String(row.pseudo || "Anonyme")}`;
      tr.appendChild(userTd);

      const totalTd = document.createElement("td");
      totalTd.className = "mono";
      totalTd.textContent = formatUsd(row.lifetime_earnings_usd || 0);
      tr.appendChild(totalTd);

      const tasksTd = document.createElement("td");
      const paid = Number(row.paid_tasks || 0);
      const verif = Number(row.verifying_tasks || 0);
      const tot = Number(row.total_tasks || 0);
      tasksTd.textContent = paid > 0 || verif > 0 ? `${paid} ✓ · ${verif} ⏳` : String(tot);
      tr.appendChild(tasksTd);

      const stateTd = document.createElement("td");
      const dot = document.createElement("span");
      const isAct = Boolean(row.is_active) && !Boolean(row.is_permanently_banned);
      dot.className = `state-dot${isAct ? " active" : ""}`;
      dot.textContent = row.is_permanently_banned ? "Ban" : isAct ? "Actif" : "Repos";
      stateTd.appendChild(dot);
      tr.appendChild(stateTd);

      tbody.appendChild(tr);
    });
  }

  async function loadPortalData() {
    if (!isConfigured()) {
      $("config-warning").classList.remove("hidden");
      $("sync-status").textContent = "Configuration requise";
      return;
    }

    $("config-warning").classList.add("hidden");
    $("sync-status").textContent = "Actualisation…";

    try {
      const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/public_get_available_codes_and_leaderboard`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          apikey: SUPABASE_ANON_KEY,
          Authorization: `Bearer ${SUPABASE_ANON_KEY}`,
        },
        body: "{}",
      });
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const data = await res.json();
      if (!data || !data.ok) {
        throw new Error("Réponse invalide");
      }

      allAvailableCodes = Array.isArray(data.codes) ? data.codes : [];
      leaderboardRows = Array.isArray(data.leaderboard) ? data.leaderboard : [];
      latestUpdate = data.update || null;

      $("kpi-available-codes").textContent = String(data.available_count ?? allAvailableCodes.length);
      $("kpi-ranked-bots").textContent = String(leaderboardRows.length);
      const topUsd = leaderboardRows.length > 0 ? Number(leaderboardRows[0].lifetime_earnings_usd || 0) : 0;
      $("kpi-top-earning").textContent = formatUsd(topUsd);
      $("sync-status").textContent = `MAJ ${new Date().toLocaleTimeString("fr-FR", { timeStyle: "medium" })}`;

      renderUpdateBanner();
      renderCodes();
      renderLeaderboard();
    } catch (err) {
      $("sync-status").textContent = "Hors ligne";
      showToast(`Impossible de charger (${err.message || "réseau"}).`);
    }
  }

  function initThemeToggle() {
    const html = document.documentElement;
    $("theme-toggle-btn").addEventListener("click", () => {
      const next = html.getAttribute("data-theme") === "dark" ? "light" : "dark";
      html.setAttribute("data-theme", next);
    });
  }

  function init() {
    initThemeToggle();
    $("refresh-btn").addEventListener("click", loadPortalData);
    $("code-search-input").addEventListener("input", renderCodes);
    loadPortalData();
    window.setInterval(loadPortalData, 30000);
  }

  init();
})();
