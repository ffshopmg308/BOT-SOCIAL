(function () {
  "use strict";

  const cfg = window.PRTURBO_CONFIG || {};
  const SUPABASE_URL = String(cfg.SUPABASE_URL || "").trim().replace(/\/+$/, "");
  const SUPABASE_ANON_KEY = String(cfg.SUPABASE_ANON_KEY || "").trim();
  const BATCH_SIZE = 2000;

  // Le jeton de session reste uniquement en mémoire (jamais en localStorage/sessionStorage).
  let sessionToken = "";
  let cachedBots = [];
  let cachedCodes = [];
  let cachedMaintenance = { active: false, message: "", affected_bots: 0 };
  let cachedNotifications = [];
  let cachedSecurityLogs = [];
  let cachedUpdate = {
    update_required: false,
    latest_version_name: "1.0.5",
    latest_version_code: 105,
    update_apk_size: "",
    update_changelog: "",
    update_download_url: "",
    force_update: true,
  };
  let cachedLeaderboard = [];
  let lastGeneratedCodes = [];
  let refreshTimer = null;
  let codeSearchTimer = null;

  const selectedBotIds = new Set();

  // Contexte des modales
  let banContext = null; // { mode: "single"|"bulk", botId?: string, pseudo?: string, ids?: string[] }
  let deleteContext = null; // { mode: "single"|"bulk", botId?: string, pseudo?: string, code?: string, ids?: string[] }
  let noteContext = null; // { botId: string, pseudo: string }
  let profileBotId = null;
  let notifyContext = null; // { targetType: "all"|"single"|"selected", ids: string[], label: string }
  let confirmCallback = null;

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
    showToast._t = window.setTimeout(() => el.classList.add("hidden"), 3400);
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

  function handleRpcFailure(data, fallbackMsg) {
    if (data && data.code === "SESSION_EXPIRED") {
      setLoggedOut(data.message || "Session expirée.");
      return;
    }
    showToast((data && data.message) || fallbackMsg || "Opération refusée.");
  }

  function setLoggedOut(message) {
    sessionToken = "";
    cachedBots = [];
    cachedCodes = [];
    cachedMaintenance = { active: false, message: "", affected_bots: 0 };
    cachedNotifications = [];
    cachedSecurityLogs = [];
    cachedLeaderboard = [];
    loadDashboard._updateHydrated = false;
    selectedBotIds.clear();
    closeAllModals();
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

  function shortDevice(deviceId) {
    const d = String(deviceId || "").trim();
    if (!d) return "";
    return d.length > 14 ? `${d.slice(0, 6)}…${d.slice(-6)}` : d;
  }

  function isBotPermBanned(bot) {
    return Boolean(bot && bot.is_permanently_banned);
  }

  function isBotBanned(bot) {
    if (!bot || !bot.banned_until) return false;
    const ms = Date.parse(bot.banned_until);
    return isFinite(ms) && ms > Date.now();
  }

  function isSafeHttpsUrl(raw) {
    const s = String(raw || "").trim();
    if (!s) return false;
    try {
      const u = new URL(s);
      return u.protocol === "https:";
    } catch (_) {
      return false;
    }
  }

  function formatRemainingBan(iso) {
    const ms = Date.parse(iso || "");
    if (!isFinite(ms)) return "";
    const diff = Math.max(0, ms - Date.now());
    const mins = Math.ceil(diff / 60000);
    if (mins < 60) return `${mins} min`;
    const hours = Math.floor(mins / 60);
    const remMins = mins % 60;
    if (hours < 24) return remMins > 0 ? `${hours}h${String(remMins).padStart(2, "0")}` : `${hours}h`;
    const days = Math.floor(hours / 24);
    const remHours = hours % 24;
    return remHours > 0 ? `${days}j ${remHours}h` : `${days}j`;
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

  function csvSafeCell(val) {
    let s = String(val ?? "");
    if (/^[=+\-@\t\r]/.test(s)) {
      s = `'${s}`;
    }
    if (/[",\n\r;]/.test(s)) {
      return `"${s.replace(/"/g, '""')}"`;
    }
    return s;
  }

  // --- Modales ---

  function openModal(id) {
    const el = $(id);
    if (el) el.classList.remove("hidden");
  }

  function closeModal(id) {
    const el = $(id);
    if (el) el.classList.add("hidden");
  }

  function closeAllModals() {
    ["ban-modal", "delete-bot-modal", "note-modal", "confirm-modal", "bot-profile-modal", "notify-modal"].forEach(closeModal);
    banContext = null;
    deleteContext = null;
    noteContext = null;
    profileBotId = null;
    notifyContext = null;
    confirmCallback = null;
  }

  function openConfirmModal(title, message, btnLabel, btnClass, onConfirm) {
    $("confirm-modal-title").textContent = title;
    $("confirm-modal-message").textContent = message;
    const okBtn = $("confirm-modal-ok");
    okBtn.textContent = btnLabel || "Confirmer";
    okBtn.className = `btn ${btnClass || "btn-primary"}`;
    confirmCallback = onConfirm;
    openModal("confirm-modal");
  }

  function openBanModal(ctx) {
    banContext = ctx;
    if (ctx.mode === "bulk") {
      $("ban-modal-title").textContent = "Bannissement groupé";
      $("ban-modal-subtitle").textContent = `${ctx.ids.length} bot(s) sélectionné(s) seront suspendus pendant la durée choisie.`;
    } else {
      $("ban-modal-title").textContent = `Bannir ${ctx.pseudo}`;
      $("ban-modal-subtitle").textContent = "Le bot s'arrêtera immédiatement et reviendra automatiquement à la normale à la fin du délai (ou dès que tu cliqueras sur « Normal »).";
    }
    $("ban-duration-value").value = "60";
    $("ban-duration-unit").value = "1";
    $("ban-reason-input").value = "";
    document.querySelectorAll(".ban-preset-btn").forEach((b) => {
      b.classList.toggle("active", b.getAttribute("data-mins") === "60");
    });
    openModal("ban-modal");
  }

  function openDeleteBotModal(ctx) {
    deleteContext = ctx;
    if (ctx.mode === "bulk") {
      $("delete-modal-title").textContent = `Supprimer ${ctx.ids.length} bot(s)`;
      $("delete-modal-subtitle").textContent = `Tu es sur le point de supprimer définitivement ${ctx.ids.length} bot(s) de la base.`;
    } else {
      $("delete-modal-title").textContent = `Supprimer ${ctx.pseudo}`;
      $("delete-modal-subtitle").textContent = `Bot « ${ctx.pseudo} » (${maskCode(ctx.code)}).`;
    }
    $("delete-release-code").checked = false;
    openModal("delete-bot-modal");
  }

  function openNoteModal(bot) {
    noteContext = { botId: bot.id, pseudo: bot.pseudo };
    $("note-modal-title").textContent = `Note — ${bot.pseudo}`;
    $("note-modal-subtitle").textContent = `Code ${maskCode(bot.activation_code)} · Appareil ${shortDevice(bot.device_id) || "inconnu"}`;
    $("note-input").value = String(bot.admin_note || "");
    openModal("note-modal");
    $("note-input").focus();
  }

  function openNotifyModal(ctx) {
    notifyContext = ctx;
    $("notify-modal-target").textContent = `Destinataire : ${ctx.label}`;
    $("notify-severity-select").value = "info";
    $("notify-title-input").value = "";
    $("notify-message-input").value = "";
    openModal("notify-modal");
    $("notify-title-input").focus();
  }

  function openBotProfileModal(bot) {
    if (!bot) return;
    profileBotId = bot.id;
    const banned = isBotBanned(bot);
    $("profile-modal-emoji").textContent = String(bot.avatar_emoji || "🤖");
    $("profile-modal-pseudo").textContent = String(bot.pseudo || "Bot");
    const statusPill = $("profile-modal-status-pill");
    if (banned) {
      statusPill.className = "status-pill pill-banned";
      statusPill.textContent = `Banni (${formatRemainingBan(bot.banned_until)})`;
    } else if (!bot.is_active && bot.disabled_by_maintenance) {
      statusPill.className = "status-pill pill-warning";
      statusPill.textContent = "Pause Maintenance";
    } else if (!bot.is_active) {
      statusPill.className = "status-pill pill-disabled";
      statusPill.textContent = "Désactivé";
    } else if (bot.is_online) {
      statusPill.className = "status-pill pill-online";
      statusPill.textContent = "En travail";
    } else {
      statusPill.className = "status-pill pill-active";
      statusPill.textContent = "Actif";
    }

    $("profile-modal-bio").textContent = bot.bio ? `« ${bot.bio} »` : "Aucune bio renseignée.";
    $("profile-modal-code").textContent = String(bot.activation_code || "—");
    $("profile-modal-device").textContent = String(bot.device_id || "—");
    $("profile-modal-stats").textContent = `${bot.likes_done || 0} likes · ${bot.total_tasks || 0} tâches · ${formatUsd(bot.earnings_usd)}`;
    $("profile-modal-theme").textContent = `${bot.theme_id || "obsidian_orange"} (${bot.display_style || "modern"})`;
    $("profile-modal-version").textContent = `APK ${bot.app_version || "—"} · Maint. : ${bot.disabled_by_maintenance ? "Oui" : "Non"}`;
    $("profile-modal-dates").textContent = `Créé ${formatDate(bot.created_at)} · Vu ${formatDate(bot.last_seen_at)}`;

    const banBox = $("profile-modal-ban-box");
    if (banned) {
      banBox.textContent = `Banni jusqu'au ${formatDate(bot.banned_until)}${bot.ban_reason ? ` — Motif : ${bot.ban_reason}` : ""}`;
      banBox.classList.remove("hidden");
    } else {
      banBox.classList.add("hidden");
    }

    $("profile-note-input").value = String(bot.admin_note || "");
    const toggleBtn = $("profile-toggle-btn");
    toggleBtn.textContent = bot.is_active ? "Désactiver" : "Réactiver";
    toggleBtn.className = bot.is_active ? "btn btn-amber-soft" : "btn btn-success";
    $("profile-ban-btn").textContent = banned ? "Normal (Débannir)" : "Bannir…";
    $("profile-ban-btn").className = banned ? "btn btn-cyan-soft" : "btn btn-warning";

    const notifsWrap = $("profile-notifs-list");
    clearNode(notifsWrap);
    const botNotifs = cachedNotifications.filter(
      (n) => n.target_type === "all" || (Array.isArray(n.target_bot_ids) && n.target_bot_ids.includes(bot.id))
    );
    if (botNotifs.length === 0) {
      const empty = document.createElement("div");
      empty.className = "muted small";
      empty.textContent = "Aucune notification reçue par ce bot.";
      notifsWrap.appendChild(empty);
    } else {
      botNotifs.slice(0, 8).forEach((n) => notifsWrap.appendChild(buildNotificationItem(n)));
    }

    openModal("bot-profile-modal");
  }

  function buildNotificationItem(n) {
    const item = document.createElement("div");
    item.className = "feed-item";
    const head = document.createElement("div");
    head.className = "feed-item-head";

    const title = document.createElement("strong");
    title.textContent = String(n.title || "Notification");
    head.appendChild(title);

    const sev = document.createElement("span");
    const s = String(n.severity || "info").toLowerCase();
    sev.className = `status-pill ${s === "urgent" ? "pill-urgent" : s === "warning" ? "pill-warning" : s === "success" ? "pill-success" : "pill-active"}`;
    sev.textContent = `${s.toUpperCase()} · ${n.target_type === "all" ? "Tous" : "Ciblé"}`;
    head.appendChild(sev);

    const body = document.createElement("div");
    body.className = "feed-item-body";
    body.textContent = `${n.message || ""} (${formatDate(n.created_at)})`;

    item.appendChild(head);
    item.appendChild(body);
    return item;
  }

  // --- Filtrage & Tri des Bots ---

  function populateVersionFilter() {
    const select = $("bot-version-filter");
    const current = select.value || "all";
    const versions = Array.from(
      new Set(
        cachedBots
          .map((b) => String(b.app_version || "").trim())
          .filter((v) => v.length > 0)
      )
    ).sort((a, b) => a.localeCompare(b, "fr"));

    clearNode(select);
    const allOpt = document.createElement("option");
    allOpt.value = "all";
    allOpt.textContent = "Toutes versions";
    select.appendChild(allOpt);

    versions.forEach((v) => {
      const opt = document.createElement("option");
      opt.value = v;
      opt.textContent = `Version ${v}`;
      select.appendChild(opt);
    });

    select.value = versions.includes(current) ? current : "all";
  }

  function getFilteredSortedBots() {
    const q = String($("bot-search").value || "").trim().toLowerCase();
    const statusFilter = $("bot-status-filter").value || "all";
    const versionFilter = $("bot-version-filter").value || "all";
    const activityFilter = $("bot-activity-filter").value || "all";
    const sortBy = $("bot-sort").value || "last_seen";

    const filtered = cachedBots.filter((b) => {
      const permBanned = isBotPermBanned(b);
      const banned = isBotBanned(b);
      const working = Boolean(b.is_online) && Boolean(b.is_active) && !banned && !permBanned;
      const activeOffline = Boolean(b.is_active) && !banned && !permBanned && !b.is_online;
      const disabled = !b.is_active && !banned && !permBanned;

      if (statusFilter === "working" && !working) return false;
      if (statusFilter === "active_offline" && !activeOffline) return false;
      if (statusFilter === "disabled" && !disabled) return false;
      if (statusFilter === "banned" && !banned) return false;
      if (statusFilter === "perm_banned" && !permBanned) return false;

      if (versionFilter !== "all" && String(b.app_version || "").trim() !== versionFilter) {
        return false;
      }

      const tasks = Number(b.total_tasks || 0);
      const earnings = Math.max(Number(b.lifetime_earnings_usd || 0), Number(b.earnings_usd || 0));
      if (activityFilter === "earning" && earnings <= 0) return false;
      if (activityFilter === "active_tasks" && tasks <= 0) return false;
      if (activityFilter === "zero_tasks" && tasks > 0) return false;

      if (q) {
        const haystack = [
          b.pseudo,
          b.activation_code,
          maskCode(b.activation_code),
          b.device_id,
          b.app_version,
          b.admin_note,
          b.ban_reason,
        ]
          .map((x) => String(x || "").toLowerCase())
          .join(" ");
        if (!haystack.includes(q)) return false;
      }

      return true;
    });

    filtered.sort((a, b) => {
      if (sortBy === "earnings_desc") {
        const eb = Math.max(Number(b.lifetime_earnings_usd || 0), Number(b.earnings_usd || 0));
        const ea = Math.max(Number(a.lifetime_earnings_usd || 0), Number(a.earnings_usd || 0));
        return eb - ea;
      }
      if (sortBy === "tasks_desc") {
        return Number(b.total_tasks || 0) - Number(a.total_tasks || 0);
      }
      if (sortBy === "pseudo_asc") {
        return String(a.pseudo || "").localeCompare(String(b.pseudo || ""), "fr", { sensitivity: "base" });
      }
      if (sortBy === "newest") {
        return Date.parse(b.created_at || 0) - Date.parse(a.created_at || 0);
      }
      return Date.parse(b.last_seen_at || 0) - Date.parse(a.last_seen_at || 0);
    });

    return filtered;
  }

  function updateBulkBar(displayedBots) {
    // Nettoyer les IDs qui n'existent plus
    const existingIds = new Set(cachedBots.map((b) => b.id));
    Array.from(selectedBotIds).forEach((id) => {
      if (!existingIds.has(id)) selectedBotIds.delete(id);
    });

    const count = selectedBotIds.size;
    const bulkBar = $("bulk-bar");
    if (count > 0) {
      bulkBar.classList.remove("hidden");
      $("bulk-selected-count").textContent = `${count} bot(s) sélectionné(s)`;
    } else {
      bulkBar.classList.add("hidden");
    }

    const selectAll = $("bots-select-all");
    if (displayedBots.length > 0 && displayedBots.every((b) => selectedBotIds.has(b.id))) {
      selectAll.checked = true;
      selectAll.indeterminate = false;
    } else if (displayedBots.some((b) => selectedBotIds.has(b.id))) {
      selectAll.checked = false;
      selectAll.indeterminate = true;
    } else {
      selectAll.checked = false;
      selectAll.indeterminate = false;
    }
  }

  function renderBots() {
    const tbody = $("bots-tbody");
    clearNode(tbody);
    const list = getFilteredSortedBots();

    $("bots-count-badge").textContent = `${list.length} / ${cachedBots.length}`;
    updateBulkBar(list);

    if (list.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 11;
      td.className = "muted";
      td.textContent = cachedBots.length === 0
        ? "Aucun bot enregistré pour le moment."
        : "Aucun bot ne correspond à tes filtres.";
      tr.appendChild(td);
      tbody.appendChild(tr);
      return;
    }

    list.forEach((bot) => {
      const tr = document.createElement("tr");
      const banned = isBotBanned(bot);
      const selected = selectedBotIds.has(bot.id);
      if (selected) tr.classList.add("row-selected");

      // Case à cocher
      const checkTd = document.createElement("td");
      checkTd.className = "col-check";
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.className = "row-checkbox";
      cb.checked = selected;
      cb.setAttribute("aria-label", `Sélectionner ${bot.pseudo}`);
      cb.addEventListener("change", () => {
        if (cb.checked) selectedBotIds.add(bot.id);
        else selectedBotIds.delete(bot.id);
        tr.classList.toggle("row-selected", cb.checked);
        updateBulkBar(list);
      });
      checkTd.appendChild(cb);
      tr.appendChild(checkTd);

      // Statut
      const statusTd = document.createElement("td");
      const pill = document.createElement("span");
      const permBanned = isBotPermBanned(bot);
      if (permBanned) {
        pill.className = "status-pill pill-perm-banned";
        pill.textContent = "Ban définitif";
      } else if (banned) {
        pill.className = "status-pill pill-banned";
        pill.textContent = `Banni (${formatRemainingBan(bot.banned_until)})`;
      } else if (!bot.is_active) {
        pill.className = "status-pill pill-disabled";
        pill.textContent = "Désactivé";
      } else if (bot.is_online) {
        pill.className = "status-pill pill-online";
        pill.textContent = "En travail";
      } else {
        pill.className = "status-pill pill-active";
        pill.textContent = "Actif";
      }
      statusTd.appendChild(pill);

      if (permBanned) {
        const sub = document.createElement("span");
        sub.className = "ban-subtext";
        sub.textContent = bot.ban_reason || "Nouveau code requis";
        statusTd.appendChild(sub);
      } else if (banned) {
        const sub = document.createElement("span");
        sub.className = "ban-subtext";
        const reasonTxt = bot.ban_reason ? ` · ${bot.ban_reason}` : "";
        sub.textContent = `Fin : ${formatDate(bot.banned_until)}${reasonTxt}`;
        statusTd.appendChild(sub);
      }
      tr.appendChild(statusTd);

      // Pseudo + détails (cliquable pour ouvrir le profil complet du bot)
      const pseudoTd = document.createElement("td");
      const pseudoBtn = document.createElement("button");
      pseudoBtn.type = "button";
      pseudoBtn.className = "bot-pseudo-link";
      pseudoBtn.textContent = `${bot.avatar_emoji || "🤖"} ${String(bot.pseudo || "—")}`;
      pseudoBtn.title = "Ouvrir le profil complet du bot";
      pseudoBtn.addEventListener("click", () => openBotProfileModal(bot));
      pseudoTd.appendChild(pseudoBtn);

      if (bot.device_id) {
        const devDiv = document.createElement("div");
        devDiv.className = "bot-cell-sub mono";
        devDiv.textContent = `ID: ${shortDevice(bot.device_id)}`;
        devDiv.title = String(bot.device_id);
        pseudoTd.appendChild(devDiv);
      }

      if (bot.admin_note) {
        const noteSpan = document.createElement("span");
        noteSpan.className = "note-badge";
        noteSpan.textContent = bot.admin_note;
        noteSpan.title = bot.admin_note;
        pseudoTd.appendChild(noteSpan);
      }
      tr.appendChild(pseudoTd);

      // Code d'activation
      const codeTd = document.createElement("td");
      const codeGroup = document.createElement("div");
      codeGroup.className = "btn-group";
      const codeSpan = document.createElement("span");
      codeSpan.className = "mono";
      codeSpan.textContent = maskCode(bot.activation_code);
      codeSpan.title = String(bot.activation_code || "");
      codeGroup.appendChild(codeSpan);
      const copyCodeBtn = document.createElement("button");
      copyCodeBtn.type = "button";
      copyCodeBtn.className = "btn btn-sm btn-ghost";
      copyCodeBtn.textContent = "Copier";
      copyCodeBtn.addEventListener("click", () => copyText(String(bot.activation_code || ""), "Code du bot copié !"));
      codeGroup.appendChild(copyCodeBtn);
      codeTd.appendChild(codeGroup);
      tr.appendChild(codeTd);

      tr.appendChild(makeCell(bot.follows_done || 0));
      tr.appendChild(makeCell(bot.likes_done || 0));
      tr.appendChild(makeCell(bot.total_tasks || 0));
      tr.appendChild(makeCell(formatUsd(bot.earnings_usd), "text-emerald"));
      tr.appendChild(makeCell(bot.app_version || "—"));
      tr.appendChild(makeCell(formatDate(bot.last_seen_at), "muted"));

      // Actions par bot
      const actionTd = document.createElement("td");
      const group = document.createElement("div");
      group.className = "btn-group";

      const toggleBtn = document.createElement("button");
      toggleBtn.type = "button";
      toggleBtn.className = bot.is_active ? "btn btn-sm btn-amber-soft" : "btn btn-sm btn-success";
      toggleBtn.textContent = bot.is_active ? "Désactiver" : "Réactiver";
      toggleBtn.addEventListener("click", () => handleToggleBot(bot.id, !bot.is_active, bot.pseudo));
      group.appendChild(toggleBtn);

      if (banned) {
        const normalBtn = document.createElement("button");
        normalBtn.type = "button";
        normalBtn.className = "btn btn-sm btn-cyan-soft";
        normalBtn.textContent = "Normal";
        normalBtn.title = "Lever le bannissement et remettre actif immédiatement";
        normalBtn.addEventListener("click", () => handleRestoreBot(bot.id, bot.pseudo));
        group.appendChild(normalBtn);
      } else {
        const banBtn = document.createElement("button");
        banBtn.type = "button";
        banBtn.className = "btn btn-sm btn-warning";
        banBtn.textContent = "Bannir…";
        banBtn.addEventListener("click", () => openBanModal({ mode: "single", botId: bot.id, pseudo: bot.pseudo }));
        group.appendChild(banBtn);
      }

      const profileBtn = document.createElement("button");
      profileBtn.type = "button";
      profileBtn.className = "btn btn-sm btn-cyan-soft";
      profileBtn.textContent = "Profil";
      profileBtn.addEventListener("click", () => openBotProfileModal(bot));
      group.appendChild(profileBtn);

      const notifBtn = document.createElement("button");
      notifBtn.type = "button";
      notifBtn.className = "btn btn-sm btn-primary";
      notifBtn.textContent = "Notif.";
      notifBtn.addEventListener("click", () => openNotifyModal({ targetType: "single", ids: [bot.id], label: `${bot.pseudo}` }));
      group.appendChild(notifBtn);

      const noteBtn = document.createElement("button");
      noteBtn.type = "button";
      noteBtn.className = "btn btn-sm btn-secondary";
      noteBtn.textContent = bot.admin_note ? "Note*" : "Note";
      noteBtn.addEventListener("click", () => openNoteModal(bot));
      group.appendChild(noteBtn);

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "btn btn-sm btn-danger";
      delBtn.textContent = "Suppr.";
      delBtn.addEventListener("click", () =>
        openDeleteBotModal({ mode: "single", botId: bot.id, pseudo: bot.pseudo, code: bot.activation_code })
      );
      group.appendChild(delBtn);

      actionTd.appendChild(group);
      tr.appendChild(actionTd);

      tbody.appendChild(tr);
    });
  }

  function renderMaintenanceAndFeeds() {
    const active = Boolean(cachedMaintenance.active);
    const pill = $("maintenance-status-pill");
    pill.textContent = active ? "MAINTENANCE ACTIVE" : "Normal";
    pill.className = active ? "status-pill pill-urgent" : "status-pill pill-active";
    $("maintenance-affected-badge").textContent = `${cachedMaintenance.affected_bots || 0} en pause maint.`;
    const toggleBtn = $("maintenance-toggle-btn");
    toggleBtn.textContent = active ? "Terminer maintenance" : "Activer maintenance";
    toggleBtn.className = active ? "btn btn-success" : "btn btn-warning";
    if (active && cachedMaintenance.message && !$("maintenance-message-input").value) {
      $("maintenance-message-input").value = cachedMaintenance.message;
    }

    const notifsWrap = $("admin-notifications-list");
    clearNode(notifsWrap);
    $("notifs-count-badge").textContent = `${cachedNotifications.length} récentes`;
    if (cachedNotifications.length === 0) {
      const empty = document.createElement("div");
      empty.className = "muted small";
      empty.textContent = "Aucune notification envoyée pour l'instant.";
      notifsWrap.appendChild(empty);
    } else {
      cachedNotifications.forEach((n) => notifsWrap.appendChild(buildNotificationItem(n)));
    }

    const secBody = $("security-logs-tbody");
    clearNode(secBody);
    $("security-logs-badge").textContent = `${cachedSecurityLogs.length} événements`;
    if (cachedSecurityLogs.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 4;
      td.className = "muted";
      td.textContent = "Aucun événement de sécurité enregistré.";
      tr.appendChild(td);
      secBody.appendChild(tr);
    } else {
      cachedSecurityLogs.forEach((ev) => {
        const tr = document.createElement("tr");
        tr.appendChild(makeCell(formatDate(ev.created_at), "muted"));
        tr.appendChild(makeCell(`${ev.actor_type || ""} : ${ev.actor_label || ""}`));
        tr.appendChild(makeCell(ev.event_type || "", "mono"));
        tr.appendChild(makeCell(ev.detail || "—"));
        secBody.appendChild(tr);
      });
    }
  }

  function renderUpdatePublisher(hydrateInputs) {
    const u = cachedUpdate || {};
    const required = Boolean(u.update_required);
    const pill = $("update-status-pill");
    pill.textContent = required ? "MAJ OBLIGATOIRE ACTIVE" : "Aucune MAJ forcée";
    pill.className = required ? "status-pill pill-urgent" : "status-pill pill-active";
    const metaParts = [`v${u.latest_version_name || "1.0.5"} (code ${u.latest_version_code || 105})`];
    if (u.update_apk_size) metaParts.push(String(u.update_apk_size));
    $("update-current-meta").textContent = `Actuelle : ${metaParts.join(" · ")}`;

    if (hydrateInputs) {
      $("update-version-name").value = String(u.latest_version_name || "1.0.5");
      $("update-version-code").value = String(u.latest_version_code || 105);
      $("update-apk-size").value = String(u.update_apk_size || "");
      $("update-download-url").value = String(u.update_download_url || "");
      $("update-changelog").value = String(u.update_changelog || "");
      $("update-required-toggle").checked = required;
    }
  }

  function renderLeaderboard() {
    const tbody = $("leaderboard-tbody");
    clearNode(tbody);
    const rows = cachedLeaderboard.length > 0
      ? cachedLeaderboard
      : [...cachedBots]
          .sort((a, b) => Math.max(Number(b.lifetime_earnings_usd || 0), Number(b.earnings_usd || 0)) - Math.max(Number(a.lifetime_earnings_usd || 0), Number(a.earnings_usd || 0)))
          .slice(0, 50)
          .map((b) => ({
            pseudo: b.pseudo,
            avatar_emoji: b.avatar_emoji || "⚡",
            lifetime_earnings_usd: Math.max(Number(b.lifetime_earnings_usd || 0), Number(b.earnings_usd || 0)),
            today_earnings_usd: Number(b.today_earnings_usd || 0),
            total_tasks: Number(b.total_tasks || 0),
            paid_tasks: Number(b.paid_tasks || 0),
            verifying_tasks: Number(b.verifying_tasks || 0),
            is_active: Boolean(b.is_active) && !isBotPermBanned(b),
            is_permanently_banned: isBotPermBanned(b),
            app_version: b.app_version || "—",
          }));

    $("leaderboard-count-badge").textContent = `Top ${rows.length}`;
    if (rows.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = 7;
      td.className = "muted";
      td.textContent = "Aucun gain enregistré pour l'instant.";
      tr.appendChild(td);
      tbody.appendChild(tr);
      return;
    }

    rows.forEach((row, idx) => {
      const tr = document.createElement("tr");
      const rankTd = document.createElement("td");
      const medal = document.createElement("span");
      const rank = idx + 1;
      medal.className = `rank-medal${rank <= 3 ? ` rank-${rank}` : ""}`;
      medal.textContent = rank === 1 ? "🥇 1" : rank === 2 ? "🥈 2" : rank === 3 ? "🥉 3" : `#${rank}`;
      rankTd.appendChild(medal);
      tr.appendChild(rankTd);

      tr.appendChild(makeCell(`${row.avatar_emoji || "⚡"} ${row.pseudo || "—"}`, "bot-cell-main"));
      tr.appendChild(makeCell(formatUsd(row.lifetime_earnings_usd || 0), "text-emerald mono"));
      tr.appendChild(makeCell(formatUsd(row.today_earnings_usd || 0), "muted mono"));
      tr.appendChild(makeCell(`${row.total_tasks || 0} / ${row.paid_tasks || 0} / ${row.verifying_tasks || 0}`));

      const stTd = document.createElement("td");
      const pill = document.createElement("span");
      if (row.is_permanently_banned) {
        pill.className = "status-pill pill-perm-banned";
        pill.textContent = "Ban déf.";
      } else if (row.is_active) {
        pill.className = "status-pill pill-online";
        pill.textContent = "Actif";
      } else {
        pill.className = "status-pill pill-disabled";
        pill.textContent = "Désactivé";
      }
      stTd.appendChild(pill);
      tr.appendChild(stTd);

      tr.appendChild(makeCell(row.app_version || "—", "muted"));
      tbody.appendChild(tr);
    });
  }

  // --- Filtrage & Tri des Codes ---

  function getSortedCodes() {
    const sortBy = $("code-sort").value || "newest";
    const list = [...cachedCodes];
    list.sort((a, b) => {
      if (sortBy === "oldest") {
        return Date.parse(a.created_at || 0) - Date.parse(b.created_at || 0);
      }
      if (sortBy === "code_asc") {
        return String(a.code || "").localeCompare(String(b.code || ""), "fr");
      }
      if (sortBy === "pseudo_asc") {
        return String(a.used_by_pseudo || "zzz").localeCompare(String(b.used_by_pseudo || "zzz"), "fr", {
          sensitivity: "base",
        });
      }
      return Date.parse(b.created_at || 0) - Date.parse(a.created_at || 0);
    });
    return list;
  }

  function renderCodes() {
    const tbody = $("codes-tbody");
    clearNode(tbody);
    const list = getSortedCodes();
    $("codes-count-badge").textContent = `${list.length} affiché(s)`;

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

  // --- Chargement Dashboard ---

  async function loadDashboard() {
    if (!sessionToken) return;
    try {
      const limitVal = parseInt($("code-limit").value, 10) || 1000;
      const data = await callRpc("admin_get_dashboard", {
        p_session_token: sessionToken,
        p_code_filter: $("code-filter").value || "all",
        p_code_search: $("code-search").value || "",
        p_code_limit: limitVal,
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Impossible de charger les données.");
        return;
      }

      const s = data.stats || {};
      $("stat-total-bots").textContent = String(s.total_bots || 0);
      $("stat-online-bots").textContent = `${s.online_bots || 0} en cours de travail`;
      $("stat-active-bots").textContent = String(s.active_bots || 0);
      $("stat-disabled-bots").textContent = `${s.disabled_bots || 0} désactivés · ${s.banned_bots || 0} bannis`;
      $("stat-total-tasks").textContent = String(s.total_tasks || 0);
      $("stat-total-earnings").textContent = formatUsd(s.total_earnings_usd || 0);
      $("stat-available-codes").textContent = String(s.available_codes || 0);
      $("stat-used-codes").textContent = `${s.used_codes || 0} utilisés / ${s.total_codes || 0} total (${s.custom_codes || 0} perso)`;
      $("last-sync-label").textContent = `MAJ ${new Date().toLocaleTimeString("fr-FR", { timeStyle: "medium" })}`;

      cachedBots = Array.isArray(data.bots) ? data.bots : [];
      cachedCodes = Array.isArray(data.codes) ? data.codes : [];
      cachedMaintenance = data.maintenance || { active: false, message: "", affected_bots: 0 };
      cachedNotifications = Array.isArray(data.notifications) ? data.notifications : [];
      cachedSecurityLogs = Array.isArray(data.security_logs) ? data.security_logs : [];

      const firstHydrate = !loadDashboard._updateHydrated;
      try {
        const pub = await callRpc("public_get_available_codes_and_leaderboard", {});
        if (pub && pub.ok) {
          if (pub.update) cachedUpdate = pub.update;
          if (Array.isArray(pub.leaderboard)) cachedLeaderboard = pub.leaderboard;
        }
      } catch (_) {
        // Fallback silencieux si la migration v3 SQL n'est pas encore appliquée
      }
      loadDashboard._updateHydrated = true;

      populateVersionFilter();
      renderBots();
      renderCodes();
      renderMaintenanceAndFeeds();
      renderUpdatePublisher(firstHydrate);
      renderLeaderboard();
      if (profileBotId) {
        const currentBot = cachedBots.find((b) => b.id === profileBotId);
        if (currentBot) openBotProfileModal(currentBot);
      }
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handlePublishUpdate(ev, forceDisable) {
    if (ev && typeof ev.preventDefault === "function") ev.preventDefault();
    const required = forceDisable ? false : Boolean($("update-required-toggle").checked);
    const versionName = String($("update-version-name").value || "1.0.5").trim();
    const versionCode = parseInt($("update-version-code").value, 10) || 105;
    const apkSize = String($("update-apk-size").value || "").trim();
    const downloadUrl = String($("update-download-url").value || "").trim();
    const changelog = String($("update-changelog").value || "").trim();

    if (required && downloadUrl && !isSafeHttpsUrl(downloadUrl)) {
      showToast("Le lien de téléchargement doit obligatoirement commencer par https://");
      return;
    }

    const btn = $("publish-update-btn");
    btn.disabled = true;
    try {
      const data = await callRpc("admin_publish_update", {
        p_session_token: sessionToken,
        p_update_required: required,
        p_version_name: versionName,
        p_version_code: versionCode,
        p_apk_size: apkSize,
        p_changelog: changelog,
        p_download_url: downloadUrl,
        p_force_update: true,
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Publication de la mise à jour impossible.");
        return;
      }
      if (data.update) cachedUpdate = data.update;
      renderUpdatePublisher(true);
      showToast(required ? `MAJ obligatoire v${versionName} publiée !` : "Blocage de mise à jour désactivé.");
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  async function handleInactivitySweep() {
    try {
      const data = await callRpc("admin_run_inactivity_sweep", {
        p_session_token: sessionToken,
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Balayage d'inactivité impossible.");
        return;
      }
      const res = data.result || {};
      showToast(`Inactivité : ${res.disabled_count || 0} désactivé(s) · ${res.perm_banned_count || 0} ban(s) définitif(s).`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  function handleDeleteByCriteria(criteria, title, message, versionLt) {
    const releaseCodes = Boolean($("cleanup-release-codes").checked);
    const extra = releaseCodes ? " Les codes d'activation seront LIBÉRÉS." : " Les codes resteront verrouillés (nouveau code requis).";
    openConfirmModal(title, message + extra, "Supprimer définitivement", "btn-danger", async () => {
      try {
        const data = await callRpc("admin_delete_bots_by_criteria", {
          p_session_token: sessionToken,
          p_criteria: criteria,
          p_version_lt: versionLt || "",
          p_release_codes: releaseCodes,
        });
        if (!data || !data.ok) {
          handleRpcFailure(data, "Suppression massive impossible.");
          return;
        }
        selectedBotIds.clear();
        showToast(`${data.deleted_count || 0} bot(s) supprimé(s) (${criteria}).`);
        await loadDashboard();
      } catch (err) {
        showToast(err.message || "Erreur réseau.");
      }
    });
  }

  async function handleToggleMaintenance() {
    const currentlyActive = Boolean(cachedMaintenance.active);
    const nextActive = !currentlyActive;
    const msg = String($("maintenance-message-input").value || "").trim();
    const title = nextActive ? "Activer le mode Maintenance ?" : "Terminer la Maintenance ?";
    const body = nextActive
      ? "Tous les bots actuellement actifs seront mis en pause immédiatement. Les bots déjà bannis ou désactivés manuellement conservent leur état."
      : "Seuls les bots mis en pause par cette maintenance seront automatiquement réactivés. Tout le reste demeure identique.";
    openConfirmModal(title, body, nextActive ? "Mettre en pause" : "Réactiver la flotte", nextActive ? "btn-warning" : "btn-success", async () => {
      try {
        const data = await callRpc("admin_set_maintenance", {
          p_session_token: sessionToken,
          p_active: nextActive,
          p_message: nextActive ? msg : "",
        });
        if (!data || !data.ok) {
          handleRpcFailure(data, "Action maintenance refusée.");
          return;
        }
        if (nextActive) {
          showToast(`Maintenance activée (${data.affected_count || 0} bots mis en pause).`);
        } else {
          $("maintenance-message-input").value = "";
          showToast(`Maintenance terminée (${data.restored_count || 0} bots restaurés).`);
        }
        await loadDashboard();
      } catch (err) {
        showToast(err.message || "Erreur réseau.");
      }
    });
  }

  async function handleNotifySubmit(ev) {
    ev.preventDefault();
    if (!notifyContext) return;
    const btn = $("notify-submit-btn");
    btn.disabled = true;
    try {
      const data = await callRpc("admin_send_notification", {
        p_session_token: sessionToken,
        p_title: $("notify-title-input").value.trim(),
        p_message: $("notify-message-input").value.trim(),
        p_severity: $("notify-severity-select").value || "info",
        p_target_type: notifyContext.targetType,
        p_target_bot_ids: notifyContext.ids || [],
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Envoi de la notification refusé.");
        return;
      }
      closeModal("notify-modal");
      notifyContext = null;
      showToast("Notification envoyée !");
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  // --- Actions Bots ---

  async function handleToggleBot(botId, nextActive, pseudo) {
    try {
      const data = await callRpc("admin_toggle_bot", {
        p_session_token: sessionToken,
        p_bot_id: botId,
        p_is_active: nextActive,
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Erreur modification bot.");
        return;
      }
      showToast(nextActive ? `${pseudo} réactivé` : `${pseudo} désactivé à distance`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleRestoreBot(botId, pseudo) {
    try {
      const data = await callRpc("admin_ban_bot", {
        p_session_token: sessionToken,
        p_bot_id: botId,
        p_duration_minutes: 0,
        p_reason: "",
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Impossible de rétablir ce bot.");
        return;
      }
      showToast(`${pseudo} est revenu à la normale !`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleToggleAllBots(nextActive, clearBans) {
    try {
      const data = await callRpc("admin_toggle_all_bots", {
        p_session_token: sessionToken,
        p_is_active: nextActive,
        p_clear_bans: clearBans,
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Action globale impossible.");
        return;
      }
      const n = data.updated_count || 0;
      if (!nextActive) {
        showToast(`${n} bot(s) désactivé(s) à distance.`);
      } else if (clearBans) {
        showToast(`${n} bot(s) débannis et remis à la normale.`);
      } else {
        showToast(`${n} bot(s) réactivé(s).`);
      }
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleBanSubmit(ev) {
    ev.preventDefault();
    if (!banContext) return;
    const rawVal = parseInt($("ban-duration-value").value, 10);
    const unit = parseInt($("ban-duration-unit").value, 10) || 1;
    const totalMins = rawVal * unit;
    if (!isFinite(totalMins) || totalMins < 1) {
      showToast("Indique une durée valide (> 0).");
      return;
    }
    const reason = String($("ban-reason-input").value || "").trim();
    const btn = $("ban-submit-btn");
    btn.disabled = true;

    try {
      let data;
      if (banContext.mode === "bulk") {
        data = await callRpc("admin_bulk_bot_action", {
          p_session_token: sessionToken,
          p_bot_ids: banContext.ids,
          p_action: "ban",
          p_duration_minutes: totalMins,
          p_reason: reason,
        });
      } else {
        data = await callRpc("admin_ban_bot", {
          p_session_token: sessionToken,
          p_bot_id: banContext.botId,
          p_duration_minutes: totalMins,
          p_reason: reason,
        });
      }

      if (!data || !data.ok) {
        handleRpcFailure(data, "Bannissement refusé.");
        return;
      }
      const label = banContext.mode === "bulk"
        ? `${data.updated_count || banContext.ids.length} bot(s) bannis temporairement`
        : `${banContext.pseudo} banni temporairement`;
      closeModal("ban-modal");
      banContext = null;
      selectedBotIds.clear();
      showToast(label);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  async function handleDeleteBotConfirm() {
    if (!deleteContext) return;
    const releaseCode = Boolean($("delete-release-code").checked);
    const btn = $("delete-bot-confirm-btn");
    btn.disabled = true;

    try {
      let data;
      if (deleteContext.mode === "bulk") {
        data = await callRpc("admin_bulk_bot_action", {
          p_session_token: sessionToken,
          p_bot_ids: deleteContext.ids,
          p_action: releaseCode ? "delete_release" : "delete",
          p_duration_minutes: 0,
          p_reason: "",
        });
      } else {
        data = await callRpc("admin_delete_bot", {
          p_session_token: sessionToken,
          p_bot_id: deleteContext.botId,
          p_release_code: releaseCode,
        });
      }

      if (!data || !data.ok) {
        handleRpcFailure(data, "Suppression impossible.");
        return;
      }
      const msg = deleteContext.mode === "bulk"
        ? `${data.updated_count || deleteContext.ids.length} bot(s) supprimé(s) définitivement`
        : `${deleteContext.pseudo} supprimé définitivement`;
      closeModal("delete-bot-modal");
      deleteContext = null;
      selectedBotIds.clear();
      showToast(msg);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  async function handleBulkSimpleAction(action, successMsg) {
    const ids = Array.from(selectedBotIds);
    if (ids.length === 0) return;
    try {
      const data = await callRpc("admin_bulk_bot_action", {
        p_session_token: sessionToken,
        p_bot_ids: ids,
        p_action: action,
        p_duration_minutes: 0,
        p_reason: "",
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Action groupée impossible.");
        return;
      }
      selectedBotIds.clear();
      showToast(`${data.updated_count || ids.length} ${successMsg}`);
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    }
  }

  async function handleNoteSubmit(ev) {
    ev.preventDefault();
    if (!noteContext) return;
    const btn = $("note-submit-btn");
    btn.disabled = true;
    try {
      const data = await callRpc("admin_update_bot_note", {
        p_session_token: sessionToken,
        p_bot_id: noteContext.botId,
        p_note: $("note-input").value || "",
      });
      if (!data || !data.ok) {
        handleRpcFailure(data, "Sauvegarde de la note impossible.");
        return;
      }
      closeModal("note-modal");
      noteContext = null;
      showToast("Note enregistrée.");
      await loadDashboard();
    } catch (err) {
      showToast(err.message || "Erreur réseau.");
    } finally {
      btn.disabled = false;
    }
  }

  // --- Actions Codes ---

  async function handleDeleteCode(code) {
    openConfirmModal(
      "Supprimer ce code ?",
      `Le code inutilisé ${code} sera définitivement retiré.`,
      "Supprimer",
      "btn-danger",
      async () => {
        try {
          const data = await callRpc("admin_delete_unused_code", {
            p_session_token: sessionToken,
            p_code: code,
          });
          if (!data || !data.ok) {
            handleRpcFailure(data, "Suppression impossible.");
            return;
          }
          showToast(`Code ${code} supprimé.`);
          await loadDashboard();
        } catch (err) {
          showToast(err.message || "Erreur réseau.");
        }
      }
    );
  }

  async function handlePurgeUnusedCodes() {
    openConfirmModal(
      "Vider tous les codes inutilisés ?",
      "Tous les codes encore disponibles (jamais activés) seront supprimés. Les codes déjà utilisés et leurs bots restent intacts.",
      "Tout supprimer",
      "btn-danger",
      async () => {
        try {
          const data = await callRpc("admin_purge_unused_codes", {
            p_session_token: sessionToken,
          });
          if (!data || !data.ok) {
            handleRpcFailure(data, "Nettoyage impossible.");
            return;
          }
          showToast(`${data.deleted_count || 0} code(s) inutilisé(s) supprimé(s).`);
          await loadDashboard();
        } catch (err) {
          showToast(err.message || "Erreur réseau.");
        }
      }
    );
  }

  // --- Utilitaires Presse-papier & Exports CSV ---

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

  function exportFilteredBotsCsv() {
    const list = getFilteredSortedBots();
    if (list.length === 0) {
      showToast("Aucun bot affiché à exporter.");
      return;
    }
    const headers = [
      "pseudo",
      "statut",
      "code",
      "appareil",
      "abonnements",
      "likes",
      "total_taches",
      "gains_usd",
      "version",
      "banni_jusqua",
      "motif_ban",
      "note_admin",
      "derniere_activite",
    ];
    const lines = [headers.join(",")];
    list.forEach((b) => {
      const banned = isBotBanned(b);
      const status = banned ? "Banni" : (!b.is_active ? "Désactivé" : (b.is_online ? "En travail" : "Actif"));
      lines.push(
        [
          b.pseudo,
          status,
          b.activation_code,
          b.device_id || "",
          b.follows_done || 0,
          b.likes_done || 0,
          b.total_tasks || 0,
          Number(b.earnings_usd || 0).toFixed(4),
          b.app_version || "",
          b.banned_until || "",
          b.ban_reason || "",
          b.admin_note || "",
          b.last_seen_at || "",
        ]
          .map(csvSafeCell)
          .join(",")
      );
    });
    downloadFile(`pr-turbo-bots-${list.length}.csv`, lines.join("\n"), "text/csv;charset=utf-8");
    showToast(`${list.length} bot(s) exporté(s) en CSV.`);
  }

  function exportFilteredCodesCsv() {
    const list = getSortedCodes();
    if (list.length === 0) {
      showToast("Aucun code affiché à exporter.");
      return;
    }
    const lines = ["code,etat,type,utilise_par,cree_le"];
    list.forEach((c) => {
      lines.push(
        [
          c.code,
          c.used ? "Utilisé" : "Disponible",
          c.is_custom ? "Personnalisé" : "Auto",
          c.used_by_pseudo || "",
          c.created_at || "",
        ]
          .map(csvSafeCell)
          .join(",")
      );
    });
    downloadFile(`pr-turbo-codes-liste-${list.length}.csv`, lines.join("\n"), "text/csv;charset=utf-8");
    showToast(`${list.length} code(s) exporté(s) en CSV.`);
  }

  function normalizeCodeInput(raw) {
    return String(raw || "").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 12);
  }

  // --- Auth & Génération ---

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
          handleRpcFailure(data, "Erreur pendant la génération.");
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
        handleRpcFailure(data, "Création refusée.");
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

  // --- Initialisation ---

  function init() {
    if (!isConfigured()) {
      $("config-warning").classList.remove("hidden");
    }

    $("login-form").addEventListener("submit", handleLogin);
    $("logout-btn").addEventListener("click", handleLogout);
    $("refresh-btn").addEventListener("click", loadDashboard);
    $("generate-form").addEventListener("submit", handleGenerate);
    $("custom-code-form").addEventListener("submit", handleCustomCode);

    // Contrôle global flotte
    $("disable-all-btn").addEventListener("click", () => {
      openConfirmModal(
        "Désactiver TOUS les bots ?",
        "Tous les bots connectés s'arrêteront au prochain contrôle (quelques secondes à 2 min) jusqu'à ce que tu les réactives.",
        "Tout désactiver",
        "btn-danger",
        () => handleToggleAllBots(false, false)
      );
    });

    $("enable-all-btn").addEventListener("click", () => {
      openConfirmModal(
        "Réactiver TOUS les bots ?",
        "Tous les bots désactivés pourront reprendre le travail (les bannissements temporaires en cours restent actifs).",
        "Tout réactiver",
        "btn-success",
        () => handleToggleAllBots(true, false)
      );
    });

    $("unban-all-btn").addEventListener("click", () => {
      openConfirmModal(
        "Tout débannir et réactiver ?",
        "Tous les bannissements temporaires et désactivations seront levés immédiatement. Toute la flotte reviendra à la normale.",
        "Tout remettre à la normale",
        "btn-cyan-soft",
        () => handleToggleAllBots(true, true)
      );
    });

    $("notify-all-btn").addEventListener("click", () => openNotifyModal({ targetType: "all", ids: [], label: "Tous les bots" }));
    $("open-notify-all-btn").addEventListener("click", () => openNotifyModal({ targetType: "all", ids: [], label: "Tous les bots" }));
    $("maintenance-toggle-btn").addEventListener("click", handleToggleMaintenance);
    $("notify-form").addEventListener("submit", handleNotifySubmit);

    // Mise à jour obligatoire
    $("update-publish-form").addEventListener("submit", (e) => handlePublishUpdate(e, false));
    $("disable-update-btn").addEventListener("click", () => handlePublishUpdate(null, true));

    // Contrôle & nettoyage massif par critère
    $("cleanup-inactivity-sweep-btn").addEventListener("click", handleInactivitySweep);
    $("cleanup-disabled-btn").addEventListener("click", () =>
      handleDeleteByCriteria("disabled", "Supprimer tous les comptes désactivés ?", "Tous les bots actuellement désactivés (hors bans définitifs) seront supprimés.")
    );
    $("cleanup-banned-btn").addEventListener("click", () =>
      handleDeleteByCriteria("banned", "Supprimer tous les comptes bannis ?", "Tous les bots bannis temporairement ou définitivement seront supprimés.")
    );
    $("cleanup-perm-banned-btn").addEventListener("click", () =>
      handleDeleteByCriteria("perm_banned", "Supprimer les bans définitifs ?", "Tous les bots bannis définitivement (inactivité ≥ 4 jours) seront supprimés.")
    );
    $("cleanup-older-version-btn").addEventListener("click", () => {
      const ver = String($("cleanup-version-input").value || "").trim();
      if (!ver) {
        showToast("Indique une version limite (ex: 1.0.5).");
        return;
      }
      handleDeleteByCriteria("older_version", `Supprimer les bots < ${ver} ?`, `Tous les bots utilisant une version inférieure à ${ver} seront supprimés.`, ver);
    });
    $("cleanup-all-btn").addEventListener("click", () =>
      handleDeleteByCriteria("all", "SUPPRIMER TOUS LES BOTS ?", "Action critique : TOUS les bots enregistrés seront effacés définitivement et devront entrer un nouveau code après mise à jour.")
    );

    // Profil complet du bot (actions rapides dans la modale)
    $("profile-copy-code-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (b) copyText(String(b.activation_code || ""), "Code complet copié !");
    });
    $("profile-copy-device-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (b) copyText(String(b.device_id || ""), "ID appareil copié !");
    });
    $("profile-note-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (!b) return;
      try {
        const res = await callRpc("admin_update_bot_note", {
          p_session_token: sessionToken,
          p_bot_id: b.id,
          p_note: $("profile-note-input").value || "",
        });
        if (res && res.ok) {
          showToast("Note enregistrée.");
          await loadDashboard();
        } else {
          handleRpcFailure(res, "Sauvegarde note impossible.");
        }
      } catch (err) {
        showToast(err.message || "Erreur réseau.");
      }
    });
    $("profile-toggle-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (b) handleToggleBot(b.id, !b.is_active, b.pseudo);
    });
    $("profile-ban-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (!b) return;
      if (isBotBanned(b)) handleRestoreBot(b.id, b.pseudo);
      else openBanModal({ mode: "single", botId: b.id, pseudo: b.pseudo });
    });
    $("profile-notify-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (b) openNotifyModal({ targetType: "single", ids: [b.id], label: b.pseudo });
    });
    $("profile-delete-btn").addEventListener("click", () => {
      const b = cachedBots.find((x) => x.id === profileBotId);
      if (b) {
        closeModal("bot-profile-modal");
        openDeleteBotModal({ mode: "single", botId: b.id, pseudo: b.pseudo, code: b.activation_code });
      }
    });

    $("export-bots-csv-btn").addEventListener("click", exportFilteredBotsCsv);

    // Filtres bots
    $("bot-search").addEventListener("input", renderBots);
    $("bot-status-filter").addEventListener("change", renderBots);
    $("bot-version-filter").addEventListener("change", renderBots);
    $("bot-activity-filter").addEventListener("change", renderBots);
    $("bot-sort").addEventListener("change", renderBots);
    $("reset-bot-filters-btn").addEventListener("click", () => {
      $("bot-search").value = "";
      $("bot-status-filter").value = "all";
      $("bot-version-filter").value = "all";
      $("bot-activity-filter").value = "all";
      $("bot-sort").value = "last_seen";
      renderBots();
    });

    // Sélection multiple & actions groupées
    $("bots-select-all").addEventListener("change", (e) => {
      const displayed = getFilteredSortedBots();
      if (e.target.checked) {
        displayed.forEach((b) => selectedBotIds.add(b.id));
      } else {
        displayed.forEach((b) => selectedBotIds.delete(b.id));
      }
      renderBots();
    });

    $("bulk-notify-btn").addEventListener("click", () => {
      const ids = Array.from(selectedBotIds);
      if (ids.length > 0) {
        openNotifyModal({ targetType: "selected", ids, label: `${ids.length} bot(s) sélectionné(s)` });
      }
    });
    $("bulk-enable-btn").addEventListener("click", () => handleBulkSimpleAction("enable", "bot(s) réactivé(s)."));
    $("bulk-disable-btn").addEventListener("click", () => handleBulkSimpleAction("disable", "bot(s) désactivé(s)."));
    $("bulk-unban-btn").addEventListener("click", () => handleBulkSimpleAction("unban", "bot(s) remis à la normale."));
    $("bulk-ban-btn").addEventListener("click", () => {
      const ids = Array.from(selectedBotIds);
      if (ids.length > 0) openBanModal({ mode: "bulk", ids });
    });
    $("bulk-delete-btn").addEventListener("click", () => {
      const ids = Array.from(selectedBotIds);
      if (ids.length > 0) openDeleteBotModal({ mode: "bulk", ids });
    });
    $("bulk-clear-btn").addEventListener("click", () => {
      selectedBotIds.clear();
      renderBots();
    });

    // Filtres & utilitaires codes
    $("code-filter").addEventListener("change", loadDashboard);
    $("code-limit").addEventListener("change", loadDashboard);
    $("code-sort").addEventListener("change", renderCodes);
    $("code-search-btn").addEventListener("click", loadDashboard);
    $("code-search").addEventListener("input", () => {
      window.clearTimeout(codeSearchTimer);
      codeSearchTimer = window.setTimeout(loadDashboard, 320);
    });
    $("code-search").addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        window.clearTimeout(codeSearchTimer);
        loadDashboard();
      }
    });

    $("copy-available-codes-btn").addEventListener("click", () => {
      const available = getSortedCodes()
        .filter((c) => !c.used)
        .map((c) => c.code);
      if (available.length === 0) {
        showToast("Aucun code disponible dans la liste affichée.");
        return;
      }
      copyText(available.join("\n"), `${available.length} code(s) disponible(s) copié(s) !`);
    });

    $("export-codes-csv-btn").addEventListener("click", exportFilteredCodesCsv);
    $("purge-unused-codes-btn").addEventListener("click", handlePurgeUnusedCodes);

    // Générateur de codes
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
        const csv = ["code", ...lastGeneratedCodes.map(csvSafeCell)].join("\n");
        downloadFile(`pr-turbo-codes-${lastGeneratedCodes.length}.csv`, csv, "text/csv;charset=utf-8");
      }
    });

    // Modales : presets ban, soumission et fermeture
    document.querySelectorAll(".ban-preset-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const mins = parseInt(btn.getAttribute("data-mins"), 10) || 60;
        if (mins >= 1440 && mins % 1440 === 0) {
          $("ban-duration-value").value = String(mins / 1440);
          $("ban-duration-unit").value = "1440";
        } else if (mins >= 60 && mins % 60 === 0) {
          $("ban-duration-value").value = String(mins / 60);
          $("ban-duration-unit").value = "60";
        } else {
          $("ban-duration-value").value = String(mins);
          $("ban-duration-unit").value = "1";
        }
        document.querySelectorAll(".ban-preset-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
      });
    });

    $("ban-form").addEventListener("submit", handleBanSubmit);
    $("delete-bot-confirm-btn").addEventListener("click", handleDeleteBotConfirm);
    $("note-form").addEventListener("submit", handleNoteSubmit);
    $("note-clear-btn").addEventListener("click", () => {
      $("note-input").value = "";
      $("note-input").focus();
    });

    $("confirm-modal-ok").addEventListener("click", async () => {
      const fn = confirmCallback;
      closeModal("confirm-modal");
      confirmCallback = null;
      if (typeof fn === "function") {
        await fn();
      }
    });

    document.querySelectorAll(".modal-close").forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = btn.getAttribute("data-close-modal");
        if (target) closeModal(target);
      });
    });

    document.querySelectorAll(".modal-backdrop").forEach((backdrop) => {
      backdrop.addEventListener("click", (e) => {
        if (e.target === backdrop) {
          backdrop.classList.add("hidden");
        }
      });
    });

    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        closeAllModals();
      }
    });
  }

  init();
})();
