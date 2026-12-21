(function () {
  "use strict";

  const cfg = window.PRTURBO_CONFIG || {};
  const SUPABASE_URL = String(cfg.SUPABASE_URL || "").trim().replace(/\/+$/, "");
  const SUPABASE_ANON_KEY = String(cfg.SUPABASE_ANON_KEY || "").trim();
  const BATCH_SIZE = 2000;

  // Session token lives strictly in memory (never stored in localStorage/sessionStorage).
  let sessionToken = "";
  let cachedBots = [];
  let lastGeneratedCodes = [];
  let refreshTimer = null;

  const $ = (id) => document.getElementById(id);

  function isConfigured() {
    return (
      SUPABASE_URL.startsWith("https://") &&
      !SUPABASE_URL.includes("TON-PROJET") &&
      SUPABASE_ANON_KEY.length > 20 &&
      !SUPABASE_ANON_KEY.includes("TA_CLE_ANON")
    );
  }

  function showToast(message) {
    const el = $("toast");
    el.textContent = String(message || "");
    el.classList.remove("hidden");
    window.clearTimeout(showToast._t);
    showToast._t = window.setTimeout(() => el.classList.add("hidden"), 3200);
  }

  async function callRpc(name, payload) {
    const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(name)}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${SUPABASE_ANON_KEY}`,
      },
      body: JSON.stringify(payload || {}),
    });
    const text = await res.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch (_) {
      data = null;
    }
    if (!res.ok) {
      const msg = (data && (data.message || data.hint)) || `Erreur HTTP ${res.status}`;
      throw new Error(msg);
    }
    return data;
  }

  function setLoggedOut(message) {
    sessionToken = "";
    cachedBots = [];
    if (refreshTimer) {
      window.clearInterval(refreshTimer);
      refreshTimer = null;
    }
    $("dashboard-view").classList.add("hidden");
    $("login-view").classList.remove("hidden");
    if (message) {
      $("login-error").textContent = message;
      $("login-error").classList.remove("hidden");
    }
  }

  function formatDate(iso) {
    if (!iso) return "—";
    try {
      return new Date(iso).toLocaleString("fr-FR", {
        dateStyle: "short",
        timeStyle: "short",
      });
    } catch (_) {
      return String(iso);
    }
  }

  function formatUsd(val) {
    const n = Number(val || 0);
    return `$${isFinite(n) ? n.toFixed(4) : "0.0000"}`;
  }

  function maskCode(code) {
    const c = String(code || "");
    if (c.length !== 12) return c;
    return `${c.slice(0, 4)}-****-${c.slice(8)}`;
  }

  function clearNode(node) {
    while (node.firstChild) {
      node.removeChild(node.firstChild);
    }
  }

  function makeCell(text, className) {
    const td = document.createElement("td");
    td.textContent = String(text ?? "—");
    if (className) td.className = className;
    return td;
  }

  function renderBots() {
    const tbody = $("bots-tbody");
    clearNode(tbody);
    const q = String($("bot-search").value || "").trim().toLowerCase();
    const list = cachedBots.filter((b) => {
      if (!q) return true;
      return String(b.pseudo || "").toLowerCase().includes(q) || String(b.activation_code || "").toLowerCase().includes(q);
    });

    if (list.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 10;
      td.className = "muted";
      td.textContent = "Aucun bot trouvé.";
      tr.appendChild(td);
      tbody.appendChild(tr);
      return;
    }

    list.forEach((bot) => {
      const tr = document.createElement("tr");

      const statusTd = document.createElement("td");
      const pill = document.createElement("span");
      if (!bot.is_active) {
        pill.className = "status-pill pill-disabled";
        pill.textContent = "Désactivé";
      } else if (bot.is_online) {
        pill.className = "status-pill pill-online";
        pill.textContent = "En ligne";
      } else {
        pill.className = "status-pill pill-active";
        pill.textContent = "Actif";
      }
      statusTd.appendChild(pill);
      tr.appendChild(statusTd);

      tr.appendChild(makeCell(bot.pseudo));
      tr.appendChild(makeCell(maskCode(bot.activation_code), "mono"));
      tr.appendChild(makeCell(bot.follows_done || 0));
      tr.appendChild(makeCell(bot.likes_done || 0));
      tr.appendChild(makeCell(bot.total_tasks || 0));
      tr.appendChild(makeCell(formatUsd(bot.earnings_usd), "text-emerald"));
      tr.appendChild(makeCell(bot.app_version || "—"));
      tr.appendChild(makeCell(formatDate(bot.last_seen_at), "muted"));

      const actionTd = document.createElement("td");
      const toggleBtn = document.createElement("button");
      toggleBtn.type = "button";
      toggleBtn.className = bot.is_active ? "btn btn-sm btn-danger" : "btn btn-sm btn-success";
      toggleBtn.textContent = bot.is_active ? "Désactiver" : "Réactiver";
      toggleBtn.addEventListener("click", () => handleToggleBot(bot.id, !bot.is_active, bot.pseudo));
      actionTd.appendChild(toggleBtn);
      tr.appendChild(actionTd);

      tbody.appendChild(tr);
    });
  }

  function renderCodes(codes) {
    const tbody = $("codes-tbody");
    clearNode(tbody);
    const list = Array.isArray(codes) ? codes : [];
    if (list.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 6;
      td.className = "muted";
      td.textContent = "Aucun code correspondant.";
      tr.appendChild(td);
      tbody.appendChild(tr);
      return;
    }

    list.forEach((row) => {
      const tr = document.createElement("tr");
      tr.appendChild(makeCell(row.code, "mono"));

      const stateTd = document.createElement("td");
      const pill = document.createElement("span");
      pill.className = row.used ? "status-pill pill-used" : "status-pill pill-available";
      pill.textContent = row.used ? "Utilisé" : "Disponible";
      stateTd.appendChild(pill);
      tr.appendChild(stateTd);

      tr.appendChild(makeCell(row.is_custom ? "Personnalisé" : "Auto"));
      tr.appendChild(makeCell(row.used_by_pseudo || "—"));
      tr.appendChild(makeCell(formatDate(row.created_at), "muted"));

      const actTd = document.createElement("td");
      const group = document.createElement("div");
      group.className = "btn-group";

      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "btn btn-sm btn-secondary";
      copyBtn.textContent = "Copier";
      copyBtn.addEventListener("click", () => copyText(row.code, "Code copié !"));
      group.appendChild(copyBtn);

      if (!row.used) {
        const delBtn = document.createElement("button");
        delBtn.type = "button";
        delBtn.className = "btn btn-sm btn-danger";
        delBtn.textContent = "Suppr.";
        delBtn.addEventListener("click", () => handleDeleteCode(row.code));
        group.appendChild(delBtn);
      }

      actTd.appendChild(group);
      tr.appendChild(actTd);
      tbody.appendChild(tr);
    });
  }

  async function loadDashboard() {
    if (!sessionToken) return;
    try {
      const data = await callRpc("admin_get_dashboard", {
        p_session_token: sessionToken,
        p_code_filter: $("code-filter").value || "all",
        p_code_search: $("code-search").value || "",
        p_code_limit: 500,
      });
      if (!data || !data.ok) {
        if (data && data.code === "SESSION_EXPIRED") {
          setLoggedOut(data.message || "Session expirée.");
          return;
        }
        showToast((data && data.message) || "Impossible de charger les données.");
        return;
      }

      const s = data.stats || {};
      $("stat-total-bots").textContent = String(s.total_bots || 0);
      $("stat-online-bots").textContent = `${s.online_bots || 0} en ligne`;
      $("stat-active-bots").textContent = String(s.active_bots || 0);
      $("stat-disabled-bots").textContent = `${s.disabled_bots || 0} désactivés`;
      $("stat-total-tasks").textContent = String(s.total_tasks || 0);
      $("stat-total-earnings").textContent = formatUsd(s.total_earnings_usd || 0);
      $("stat-available-codes").textContent = String(s.available_codes || 0);
      $("stat-used-codes").textContent = `${s.used_codes || 0} utilisés / ${s.total_codes || 0} total`;

      cachedBots = Array.isArray(data.bots) ? data.bots : [];
      renderBots();
      renderCodes(data.codes);
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleToggleBot(botId, nextActive, pseudo) {
    try {
      const data = await callRpc("admin_toggle_bot", {
        p_session_token: sessionToken,
        p_bot_id: botId,
        p_is_active: nextActive,
      });
      if (!data || !data.ok) {
        if (data && data.code === "SESSION_EXPIRED") setLoggedOut(data.message);
        else showToast((data && data.message) || "Erreur modification bot.");
        return;
      }
      showToast(nextActive ? `${pseudo} réactivé` : `${pseudo} désactivé à distance`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleDeleteCode(code) {
    if (!window.confirm(`Supprimer le code inutilisé ${code} ?`)) return;
    try {
      const data = await callRpc("admin_delete_unused_code", {
        p_session_token: sessionToken,
        p_code: code,
      });
      if (!data || !data.ok) {
        if (data && data.code === "SESSION_EXPIRED") setLoggedOut(data.message);
        else showToast((data && data.message) || "Suppression impossible.");
        return;
      }
      showToast(`Code ${code} supprimé.`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function copyText(text, successMsg) {
    try {
      await navigator.clipboard.writeText(text);
      showToast(successMsg || "Copié !");
    } catch (_) {
      showToast("Copie manuelle requise.");
    }
  }

  function downloadFile(filename, content, mime) {
    const blob = new Blob([content], { type: mime });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
  }

  function normalizeCodeInput(raw) {
    return String(raw || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 12);
  }

  async function handleLogin(ev) {
    ev.preventDefault();
    if (!isConfigured()) {
      $("config-warning").classList.remove("hidden");
      return;
    }
    $("login-error").classList.add("hidden");
    const btn = $("login-submit");
    btn.disabled = true;
    try {
      const data = await callRpc("admin_login", {
        p_username: $("username-input").value.trim(),
        p_password: $("password-input").value,
      });
      if (!data || !data.ok) {
        $("login-error").textContent = (data && data.message) || "Connexion refusée.";
        $("login-error").classList.remove("hidden");
        return;
      }
      sessionToken = String(data.session_token || "");
      $("admin-name").textContent = `Connecté : ${data.username || "Admin"}`;
      $("password-input").value = "";
      $("login-view").classList.add("hidden");
      $("dashboard-view").classList.remove("hidden");
      await loadDashboard();
      if (refreshTimer) window.clearInterval(refreshTimer);
      refreshTimer = window.setInterval(loadDashboard, 25000);
    } catch (err) {
      $("login-error").textContent = err.message || "Erreur serveur.";
      $("login-error").classList.remove("hidden");
    } finally {
      btn.disabled = false;
    }
  }

  async function handleLogout() {
    if (sessionToken) {
      try {
        await callRpc("admin_logout", { p_session_token: sessionToken });
      } catch (_) {}
    }
    setLoggedOut("");
  }

  async function handleGenerate(ev) {
    ev.preventDefault();
    const total = parseInt($("generate-count").value, 10);
    if (!isFinite(total) || total < 1) {
      showToast("Indique un nombre valide (1 ou plus).");
      return;
    }
    const btn = $("generate-btn");
    const progress = $("generate-progress");
    btn.disabled = true;
    progress.classList.remove("hidden");

    let remaining = total;
    const collected = [];
    try {
      while (remaining > 0) {
        const batch = Math.min(remaining, BATCH_SIZE);
        progress.textContent = `Génération en cours : ${collected.length} / ${total}…`;
        const data = await callRpc("admin_generate_codes", {
          p_session_token: sessionToken,
          p_count: batch,
        });
        if (!data || !data.ok) {
          if (data && data.code === "SESSION_EXPIRED") {
            setLoggedOut(data.message);
            return;
          }
          showToast((data && data.message) || "Erreur pendant la génération.");
          break;
        }
        const rows = Array.isArray(data.codes) ? data.codes : [];
        rows.forEach((c) => collected.push(c));
        if (rows.length === 0) break;
        remaining -= batch;
      }

      lastGeneratedCodes = collected;
      $("generated-summary").textContent = `${collected.length} code(s) unique(s) généré(s)`;
      $("generated-output").value = collected.join("\n");
      $("generated-box").classList.remove("hidden");
      progress.textContent = `Terminé : ${collected.length} codes créés.`;
      showToast(`${collected.length} codes ajoutés !`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  async function handleCustomCode(ev) {
    ev.preventDefault();
    const code = normalizeCodeInput($("custom-code-input").value);
    if (code.length !== 12) {
      showToast("Le code personnalisé doit faire exactement 12 caractères (A-Z, 0-9).");
      return;
    }
    const btn = $("custom-code-btn");
    btn.disabled = true;
    try {
      const data = await callRpc("admin_create_custom_code", {
        p_session_token: sessionToken,
        p_code: code,
      });
      if (!data || !data.ok) {
        if (data && data.code === "SESSION_EXPIRED") setLoggedOut(data.message);
        else showToast((data && data.message) || "Création refusée.");
        return;
      }
      $("custom-code-input").value = "";
      $("custom-code-status").textContent = "0 / 12 caractères";
      showToast(`Code personnalisé ${code} créé !`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  function init() {
    if (!isConfigured()) {
      $("config-warning").classList.remove("hidden");
    }

    $("login-form").addEventListener("submit", handleLogin);
    $("logout-btn").addEventListener("click", handleLogout);
    $("refresh-btn").addEventListener("click", loadDashboard);
    $("generate-form").addEventListener("submit", handleGenerate);
    $("custom-code-form").addEventListener("submit", handleCustomCode);
    $("bot-search").addEventListener("input", renderBots);
    $("code-filter").addEventListener("change", loadDashboard);
    $("code-search-btn").addEventListener("click", loadDashboard);
    $("code-search").addEventListener("keydown", (e) => {
      if (e.key === "Enter") loadDashboard();
    });

    $("custom-code-input").addEventListener("input", (e) => {
      const clean = normalizeCodeInput(e.target.value);
      e.target.value = clean;
      $("custom-code-status").textContent = `${clean.length} / 12 caractères`;
    });

    document.querySelectorAll(".preset-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        $("generate-count").value = btn.getAttribute("data-count") || "100";
      });
    });

    $("copy-generated-btn").addEventListener("click", () => {
      if (lastGeneratedCodes.length > 0) {
        copyText(lastGeneratedCodes.join("\n"), `${lastGeneratedCodes.length} codes copiés !`);
      }
    });

    $("download-txt-btn").addEventListener("click", () => {
      if (lastGeneratedCodes.length > 0) {
        downloadFile(`pr-turbo-codes-${lastGeneratedCodes.length}.txt`, lastGeneratedCodes.join("\n"), "text/plain;charset=utf-8");
      }
    });

    $("download-csv-btn").addEventListener("click", () => {
      if (lastGeneratedCodes.length > 0) {
        const csv = ["code", ...lastGeneratedCodes].join("\n");
        downloadFile(`pr-turbo-codes-${lastGeneratedCodes.length}.csv`, csv, "text/csv;charset=utf-8");
      }
    });
  }

  init();
})();
