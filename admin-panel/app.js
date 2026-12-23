/* PR-Turbo Admin V2 — Zéro innerHTML, session en mémoire uniquement, CSV protégé. */
(function () {
  "use strict";

  const cfg = window.PRTURBO_CONFIG || window.PRTURBO_ADMIN_CONFIG || window.SUPABASE_CONFIG || {};
  const SUPABASE_URL = String(cfg.SUPABASE_URL || cfg.supabaseUrl || "").trim().replace(/\/+$/, "");
  const SUPABASE_ANON_KEY = String(cfg.SUPABASE_ANON_KEY || cfg.supabaseAnonKey || "").trim();

  let sessionToken = "";
  let allBots = [];
  let allCodes = [];
  let selectedBotIds = new Set();
  let banTargetIds = [];
  let deleteTargetBot = null;
  let profileTargetBot = null;

  const $ = (id) => document.getElementById(id);

  function showToast(msg) {
    const el = $("toast");
    el.textContent = String(msg);
    el.hidden = false;
    window.clearTimeout(el._timer);
    el._timer = window.setTimeout(() => { el.hidden = true; }, 3200);
  }

  function clearNode(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function makeEl(tag, className, text) {
    const el = document.createElement(tag);
    if (className) el.className = className;
    if (text !== undefined && text !== null) el.textContent = String(text);
    return el;
  }

  function maskCode(code) {
    const c = String(code || "").toUpperCase();
    if (c.length !== 12) return c;
    return c.slice(0, 4) + "-****-" + c.slice(8);
  }

  function formatDate(iso) {
    if (!iso) return "—";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return String(iso);
    return d.toLocaleString("fr-FR");
  }

  function sanitizeCsvCell(value) {
    let s = String(value === null || value === undefined ? "" : value);
    if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
    return '"' + s.replace(/"/g, '""') + '"';
  }

  async function rpc(name, body) {
    if (!SUPABASE_URL.startsWith("https://") || SUPABASE_ANON_KEY.length < 20) {
      return { ok: false, message: "config.js incomplet (SUPABASE_URL HTTPS / SUPABASE_ANON_KEY)." };
    }
    const res = await fetch(SUPABASE_URL + "/rest/v1/rpc/" + name, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        apikey: SUPABASE_ANON_KEY,
        Authorization: "Bearer " + SUPABASE_ANON_KEY,
      },
      body: JSON.stringify(body || {}),
    });
    const text = await res.text();
    let json;
    try { json = JSON.parse(text); } catch { return { ok: false, message: "Réponse serveur illisible." }; }
    if (!res.ok) return { ok: false, message: json.message || "Erreur HTTP " + res.status };
    if (json && json.code === "SESSION_EXPIRED") {
      sessionToken = "";
      $("appView").hidden = true;
      $("loginView").hidden = false;
      $("loginError").textContent = json.message || "Session expirée ou schéma Supabase V2 non exécuté.";
      $("loginError").hidden = false;
    }
    return json;
  }

  function renderStats(stats, maint) {
    const grid = $("statsGrid");
    clearNode(grid);
    const entries = [
      ["Bots totaux", stats.total_bots || 0],
      ["En ligne", stats.online_bots || 0],
      ["Actifs", stats.active_bots || 0],
      ["Désactivés", stats.disabled_bots || 0],
      ["Bannis", stats.banned_bots || 0],
      ["Tâches totales", stats.total_tasks || 0],
      ["Gains ($)", Number(stats.total_earnings_usd || 0).toFixed(2)],
      ["Codes dispo", stats.available_codes || 0],
      ["Codes utilisés", stats.used_codes || 0],
    ];
    entries.forEach(([label, val]) => {
      const card = makeEl("div", "stat-card");
      card.appendChild(makeEl("div", "stat-label", label));
      card.appendChild(makeEl("div", "stat-value", val));
      grid.appendChild(card);
    });

    const isOn = Boolean(maint && maint.enabled);
    $("maintBadge").hidden = !isOn;
    $("maintStatusText").textContent = isOn
      ? "Maintenance ACTIVE (" + (stats.maintenance_affected || 0) + " bot(s) suspendus pour maintenance)"
      : "Maintenance inactive.";
    if (maint && maint.message && !$("maintMessageInput").value) {
      $("maintMessageInput").value = maint.message;
    }
  }

  function botStatusInfo(b) {
    if (b.is_banned) return ["BANNI", "badge badge-danger", "banned"];
    if (!b.is_active) return ["DÉSACTIVÉ", "badge badge-warn", "disabled"];
    if (b.is_online) return ["EN TRAVAIL", "badge badge-ok", "online"];
    return ["ACTIF (Hors ligne)", "badge badge-info", "active_offline"];
  }

  function populateVersions() {
    const sel = $("botVersionFilter");
    const current = sel.value || "all";
    clearNode(sel);
    sel.appendChild(makeEl("option", "", "Toutes versions")).value = "all";
    const versions = Array.from(new Set(allBots.map((b) => b.app_version).filter(Boolean))).sort();
    versions.forEach((v) => {
      const opt = makeEl("option", "", v);
      opt.value = v;
      sel.appendChild(opt);
    });
    sel.value = versions.includes(current) ? current : "all";
  }

  function getFilteredBots() {
    const q = $("botSearchInput").value.trim().toLowerCase();
    const st = $("botStatusFilter").value;
    const ver = $("botVersionFilter").value;
    const sort = $("botSort").value;

    let rows = allBots.filter((b) => {
      const [, , key] = botStatusInfo(b);
      if (st !== "all" && key !== st) return false;
      if (ver !== "all" && b.app_version !== ver) return false;
      if (q) {
        const hay = [b.pseudo, b.activation_code, b.admin_note, b.device_id, b.app_version, b.bio].join(" ").toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });

    rows.sort((a, b) => {
      if (sort === "tasks") return (b.total_tasks || 0) - (a.total_tasks || 0);
      if (sort === "earnings") return Number(b.earnings_usd || 0) - Number(a.earnings_usd || 0);
      if (sort === "pseudo") return String(a.pseudo || "").localeCompare(String(b.pseudo || ""));
      return new Date(b.last_seen_at || 0).getTime() - new Date(a.last_seen_at || 0).getTime();
    });
    return rows;
  }

  function renderBots() {
    const tbody = $("botsTableBody");
    clearNode(tbody);
    const rows = getFilteredBots();
    $("selectedCountLabel").textContent = selectedBotIds.size + " sélectionné(s)";

    rows.forEach((b) => {
      const tr = makeEl("tr", "clickable-row");
      const tdCheck = makeEl("td");
      const cb = makeEl("input");
      cb.type = "checkbox";
      cb.checked = selectedBotIds.has(b.id);
      cb.addEventListener("click", (e) => e.stopPropagation());
      cb.addEventListener("change", () => {
        if (cb.checked) selectedBotIds.add(b.id); else selectedBotIds.delete(b.id);
        $("selectedCountLabel").textContent = selectedBotIds.size + " sélectionné(s)";
      });
      tdCheck.appendChild(cb);
      tr.appendChild(tdCheck);

      tr.appendChild(makeEl("td", "", (b.avatar_emoji || "⚡") + " " + b.pseudo));
      const tdSt = makeEl("td");
      const [label, cls] = botStatusInfo(b);
      tdSt.appendChild(makeEl("span", cls, label));
      tr.appendChild(tdSt);
      tr.appendChild(makeEl("td", "", maskCode(b.activation_code)));
      tr.appendChild(makeEl("td", "", b.total_tasks || 0));
      tr.appendChild(makeEl("td", "", "$" + Number(b.earnings_usd || 0).toFixed(2)));
      tr.appendChild(makeEl("td", "", b.app_version || "—"));

      const tdAct = makeEl("td");
      const wrap = makeEl("div", "row-actions");

      const btnToggle = makeEl("button", "btn btn-sm " + (b.is_active ? "btn-warn" : "btn-ok"), b.is_active ? "Off" : "On");
      btnToggle.addEventListener("click", async (e) => {
        e.stopPropagation();
        const r = await rpc("admin_toggle_bot", { p_session_token: sessionToken, p_bot_id: b.id, p_is_active: !b.is_active });
        showToast(r.ok ? "Bot mis à jour." : r.message);
        await loadDashboard();
      });
      wrap.appendChild(btnToggle);

      if (b.is_banned) {
        const btnUnban = makeEl("button", "btn btn-sm btn-ok", "Débannir");
        btnUnban.addEventListener("click", async (e) => {
          e.stopPropagation();
          const r = await rpc("admin_unban_bot", { p_session_token: sessionToken, p_bot_id: b.id });
          showToast(r.ok ? "Bot débanni." : r.message);
          await loadDashboard();
        });
        wrap.appendChild(btnUnban);
      } else {
        const btnBan = makeEl("button", "btn btn-sm btn-danger", "Ban");
        btnBan.addEventListener("click", (e) => {
          e.stopPropagation();
          banTargetIds = [b.id];
          $("banModal").hidden = false;
        });
        wrap.appendChild(btnBan);
      }

      const btnDel = makeEl("button", "btn btn-sm", "Suppr");
      btnDel.addEventListener("click", (e) => {
        e.stopPropagation();
        deleteTargetBot = b;
        $("deleteTargetText").textContent = "Supprimer définitivement le bot « " + b.pseudo + " » ?";
        $("deleteReleaseCode").checked = false;
        $("deleteModal").hidden = false;
      });
      wrap.appendChild(btnDel);

      tdAct.appendChild(wrap);
      tr.appendChild(tdAct);

      tr.addEventListener("click", () => openProfileModal(b));
      tbody.appendChild(tr);
    });
  }

  function openProfileModal(b) {
    profileTargetBot = b;
    $("modalTitle").textContent = (b.avatar_emoji || "⚡") + " " + b.pseudo;
    const d = $("modalDetails");
    clearNode(d);
    const items = [
      ["Code", maskCode(b.activation_code)],
      ["Appareil (SHA-256)", b.device_id || "—"],
      ["Bio", b.bio || "—"],
      ["Thème / Style", (b.theme_id || "—") + " / " + (b.display_style || "—")],
      ["Abonnements / Likes", (b.follows_done || 0) + " / " + (b.likes_done || 0)],
      ["Dernière activité", formatDate(b.last_seen_at)],
      ["Ban", b.is_banned ? "Jusqu'au " + formatDate(b.banned_until) + " (" + (b.ban_reason || "") + ")" : "Non"],
      ["Version", b.app_version || "—"],
    ];
    items.forEach(([k, v]) => {
      const box = makeEl("div", "detail-box");
      box.appendChild(makeEl("div", "stat-label", k));
      box.appendChild(makeEl("div", "", v));
      d.appendChild(box);
    });
    $("modalNoteInput").value = b.admin_note || "";
    $("profileModal").hidden = false;
  }

  function renderCodes() {
    const tbody = $("codesTableBody");
    clearNode(tbody);
    allCodes.forEach((c) => {
      const tr = makeEl("tr");
      tr.appendChild(makeEl("td", "", c.code));
      const tdState = makeEl("td");
      tdState.appendChild(makeEl("span", c.used ? "badge badge-warn" : "badge badge-ok", c.used ? "UTILISÉ" : "DISPO"));
      tr.appendChild(tdState);
      tr.appendChild(makeEl("td", "", c.is_custom ? "Perso" : "Auto"));
      tr.appendChild(makeEl("td", "", c.used_by_pseudo || "—"));
      const tdAct = makeEl("td");
      const btnCopy = makeEl("button", "btn btn-sm", "Copier");
      btnCopy.addEventListener("click", () => {
        navigator.clipboard?.writeText(c.code);
        showToast("Code copié.");
      });
      tdAct.appendChild(btnCopy);
      if (!c.used) {
        const btnDel = makeEl("button", "btn btn-sm btn-danger", "Suppr");
        btnDel.style.marginLeft = "6px";
        btnDel.addEventListener("click", async () => {
          const r = await rpc("admin_delete_unused_code", { p_session_token: sessionToken, p_code: c.code });
          showToast(r.ok ? "Code supprimé." : r.message);
          await loadDashboard();
        });
        tdAct.appendChild(btnDel);
      }
      tr.appendChild(tdAct);
      tbody.appendChild(tr);
    });
  }

  function renderAudit(logs) {
    const tbody = $("auditTableBody");
    clearNode(tbody);
    (logs || []).forEach((l) => {
      const tr = makeEl("tr");
      tr.appendChild(makeEl("td", "", formatDate(l.created_at)));
      tr.appendChild(makeEl("td", "", l.event_type));
      tr.appendChild(makeEl("td", "", l.actor));
      tr.appendChild(makeEl("td", "", l.detail));
      tbody.appendChild(tr);
    });
  }

  async function loadDashboard() {
    const r = await rpc("admin_get_dashboard", {
      p_session_token: sessionToken,
      p_code_filter: $("codeFilterSelect").value,
      p_code_search: $("codeSearchInput").value.trim(),
      p_code_limit: 1000,
    });
    if (!r.ok) {
      showToast(r.message || "Erreur chargement.");
      return;
    }
    allBots = r.bots || [];
    allCodes = r.codes || [];
    renderStats(r.stats || {}, r.maintenance || {});
    populateVersions();
    renderBots();
    renderCodes();
    renderAudit(r.audit_logs || []);
  }

  async function bulkAction(action, extra) {
    const ids = action.endsWith("_selected") ? Array.from(selectedBotIds) : [];
    if (action.endsWith("_selected") && ids.length === 0) {
      showToast("Sélectionne au moins un bot.");
      return;
    }
    const r = await rpc("admin_bulk_action_bots", Object.assign({
      p_session_token: sessionToken,
      p_action: action,
      p_bot_ids: ids,
    }, extra || {}));
    showToast(r.ok ? (r.affected + " bot(s) mis à jour.") : r.message);
    await loadDashboard();
  }

  // Event bindings
  $("loginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const submitBtn = $("loginForm").querySelector('button[type="submit"]');
    $("loginError").hidden = true;
    if (submitBtn) {
      submitBtn.disabled = true;
      submitBtn.textContent = "Connexion…";
    }
    try {
      const r = await rpc("admin_login", {
        p_username: $("usernameInput").value.trim(),
        p_password: $("passwordInput").value,
      });
      if (!r.ok) {
        $("loginError").textContent = r.message || "Connexion refusée.";
        $("loginError").hidden = false;
        return;
      }
      sessionToken = r.session_token;
      $("passwordInput").value = "";
      $("loginView").hidden = true;
      $("appView").hidden = false;
      await loadDashboard();
    } catch (err) {
      $("loginError").textContent = "Erreur réseau ou serveur : " + (err && err.message ? err.message : "inconnue");
      $("loginError").hidden = false;
      $("appView").hidden = true;
      $("loginView").hidden = false;
    } finally {
      if (submitBtn) {
        submitBtn.disabled = false;
        submitBtn.textContent = "Se connecter";
      }
    }
  });

  $("btnLogout").addEventListener("click", async () => {
    await rpc("admin_logout", { p_session_token: sessionToken });
    sessionToken = "";
    $("appView").hidden = true;
    $("loginView").hidden = false;
  });

  $("btnRefresh").addEventListener("click", loadDashboard);
  $("botSearchInput").addEventListener("input", renderBots);
  $("botStatusFilter").addEventListener("change", renderBots);
  $("botVersionFilter").addEventListener("change", renderBots);
  $("botSort").addEventListener("change", renderBots);
  $("codeSearchInput").addEventListener("input", loadDashboard);
  $("codeFilterSelect").addEventListener("change", loadDashboard);

  $("selectAllBots").addEventListener("change", (e) => {
    const visible = getFilteredBots();
    if (e.target.checked) visible.forEach((b) => selectedBotIds.add(b.id));
    else selectedBotIds.clear();
    renderBots();
  });

  $("btnDisableAll").addEventListener("click", () => bulkAction("disable_all"));
  $("btnEnableAll").addEventListener("click", () => bulkAction("enable_all"));
  $("btnUnbanAll").addEventListener("click", () => bulkAction("unban_all"));
  $("btnBulkDisable").addEventListener("click", () => bulkAction("disable_selected"));
  $("btnBulkEnable").addEventListener("click", () => bulkAction("enable_selected"));
  $("btnBulkUnban").addEventListener("click", () => bulkAction("unban_selected"));
  $("btnBulkBan").addEventListener("click", () => {
    if (selectedBotIds.size === 0) { showToast("Sélectionne au moins un bot."); return; }
    banTargetIds = Array.from(selectedBotIds);
    $("banModal").hidden = false;
  });

  $("btnMaintOn").addEventListener("click", async () => {
    const r = await rpc("admin_set_maintenance_mode", {
      p_session_token: sessionToken,
      p_enabled: true,
      p_message: $("maintMessageInput").value.trim(),
    });
    showToast(r.ok ? "Maintenance activée (" + r.affected + " bot(s) en pause)." : r.message);
    await loadDashboard();
  });
  $("btnMaintOff").addEventListener("click", async () => {
    const r = await rpc("admin_set_maintenance_mode", {
      p_session_token: sessionToken,
      p_enabled: false,
      p_message: "",
    });
    showToast(r.ok ? "Maintenance terminée (" + r.affected + " bot(s) réactivés)." : r.message);
    await loadDashboard();
  });

  $("btnSendNotif").addEventListener("click", async () => {
    const scope = $("notifScope").value;
    const ids = scope === "selected" ? Array.from(selectedBotIds) : [];
    if (scope === "selected" && ids.length === 0) { showToast("Sélectionne au moins un bot cible."); return; }
    const r = await rpc("admin_send_notification", {
      p_session_token: sessionToken,
      p_title: $("notifTitleInput").value.trim(),
      p_body: $("notifBodyInput").value.trim(),
      p_severity: $("notifSeverity").value,
      p_target_scope: scope,
      p_target_bot_ids: ids,
    });
    if (r.ok) {
      $("notifTitleInput").value = "";
      $("notifBodyInput").value = "";
      showToast("Notification envoyée.");
    } else {
      showToast(r.message);
    }
  });

  $("btnGenerateCodes").addEventListener("click", async () => {
    let remaining = Math.max(1, parseInt($("genCountInput").value, 10) || 0);
    let total = 0;
    while (remaining > 0) {
      const batch = Math.min(remaining, 2000);
      const r = await rpc("admin_generate_codes", { p_session_token: sessionToken, p_count: batch });
      if (!r.ok) { showToast(r.message); break; }
      total += r.generated_count || 0;
      remaining -= batch;
    }
    showToast(total + " codes générés.");
    await loadDashboard();
  });

  $("btnAddCustomCode").addEventListener("click", async () => {
    const r = await rpc("admin_create_custom_code", { p_session_token: sessionToken, p_code: $("customCodeInput").value.trim() });
    showToast(r.ok ? "Code personnalisé créé." : r.message);
    if (r.ok) $("customCodeInput").value = "";
    await loadDashboard();
  });

  $("btnPurgeUnused").addEventListener("click", async () => {
    const r = await rpc("admin_purge_unused_codes", { p_session_token: sessionToken });
    showToast(r.ok ? (r.deleted + " codes inutilisés supprimés.") : r.message);
    await loadDashboard();
  });

  $("btnExportCsv").addEventListener("click", () => {
    const header = ["code", "used", "is_custom", "used_by_pseudo", "created_at"].map(sanitizeCsvCell).join(",");
    const lines = allCodes.map((c) => [c.code, c.used, c.is_custom, c.used_by_pseudo || "", c.created_at || ""].map(sanitizeCsvCell).join(","));
    const blob = new Blob([[header].concat(lines).join("\n")], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "prturbo_codes.csv";
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
  });

  // Modals
  $("btnCloseProfile").addEventListener("click", () => { $("profileModal").hidden = true; });
  $("btnSaveNote").addEventListener("click", async () => {
    if (!profileTargetBot) return;
    const r = await rpc("admin_update_bot_note", {
      p_session_token: sessionToken,
      p_bot_id: profileTargetBot.id,
      p_note: $("modalNoteInput").value.trim(),
    });
    showToast(r.ok ? "Note enregistrée." : r.message);
    if (r.ok) { $("profileModal").hidden = true; await loadDashboard(); }
  });

  $("btnCloseBan").addEventListener("click", () => { $("banModal").hidden = true; });
  $("btnConfirmBan").addEventListener("click", async () => {
    const mins = parseInt($("banDurationSelect").value, 10) || 60;
    const reason = $("banReasonInput").value.trim();
    if (banTargetIds.length === 1) {
      const r = await rpc("admin_ban_bot", { p_session_token: sessionToken, p_bot_id: banTargetIds[0], p_duration_minutes: mins, p_reason: reason });
      showToast(r.ok ? "Bot banni temporairement." : r.message);
    } else if (banTargetIds.length > 1) {
      await bulkAction("ban_selected", { p_duration_minutes: mins, p_reason: reason });
    }
    $("banModal").hidden = true;
    await loadDashboard();
  });

  $("btnCloseDelete").addEventListener("click", () => { $("deleteModal").hidden = true; });
  $("btnConfirmDelete").addEventListener("click", async () => {
    if (!deleteTargetBot) return;
    const r = await rpc("admin_delete_bot", {
      p_session_token: sessionToken,
      p_bot_id: deleteTargetBot.id,
      p_release_code: $("deleteReleaseCode").checked,
    });
    showToast(r.ok ? "Bot supprimé." : r.message);
    $("deleteModal").hidden = true;
    deleteTargetBot = null;
    await loadDashboard();
  });
})();
