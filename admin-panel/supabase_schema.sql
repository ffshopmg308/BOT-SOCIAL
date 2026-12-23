-- =====================================================================
-- PR-Turbo V2 — Schéma Supabase sécurisé (Non destructif)
-- Inclut : Licences, Bans temporaires, Notes, Profils, Maintenance sync,
-- Notifications admin, Chat (Global / DM / Groupe), Journal sécurité.
-- À exécuter intégralement dans Supabase -> SQL Editor -> New Query
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;

-- 1. Tables de base
CREATE TABLE IF NOT EXISTS public.admin_users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  username text UNIQUE NOT NULL,
  password_hash text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.admin_sessions (
  token text PRIMARY KEY,
  admin_id uuid NOT NULL REFERENCES public.admin_users(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS public.activation_codes (
  code text PRIMARY KEY CHECK (code ~ '^[A-Z0-9]{12}$'),
  used boolean NOT NULL DEFAULT false,
  is_custom boolean NOT NULL DEFAULT false,
  used_by_bot_id uuid,
  used_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.bots (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  pseudo text NOT NULL,
  pseudo_lower text UNIQUE NOT NULL,
  activation_code text UNIQUE NOT NULL REFERENCES public.activation_codes(code),
  bot_token text UNIQUE NOT NULL,
  device_id text NOT NULL,
  is_active boolean NOT NULL DEFAULT true,
  follows_done integer NOT NULL DEFAULT 0,
  likes_done integer NOT NULL DEFAULT 0,
  total_tasks integer NOT NULL DEFAULT 0,
  earnings_usd numeric(12,4) NOT NULL DEFAULT 0,
  app_version text NOT NULL DEFAULT '',
  last_seen_at timestamptz NOT NULL DEFAULT now(),
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Migrations non destructives V2 sur public.bots
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS is_banned boolean NOT NULL DEFAULT false;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS banned_until timestamptz;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS ban_reason text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS admin_note text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS bio text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS avatar_emoji text NOT NULL DEFAULT '⚡';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS theme_id text NOT NULL DEFAULT 'cyan_daylight';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS display_style text NOT NULL DEFAULT 'modern';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS disabled_by_maintenance boolean NOT NULL DEFAULT false;

-- 2. Tables V2 : Paramètres globaux (maintenance), Notifications, Chat, Audit
CREATE TABLE IF NOT EXISTS public.app_settings (
  key text PRIMARY KEY,
  value_json jsonb NOT NULL DEFAULT '{}'::jsonb,
  updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO public.app_settings (key, value_json)
VALUES ('maintenance', jsonb_build_object('enabled', false, 'message', ''))
ON CONFLICT (key) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.admin_notifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  title text NOT NULL,
  body text NOT NULL,
  severity text NOT NULL DEFAULT 'info',
  target_scope text NOT NULL DEFAULT 'all',
  target_bot_ids uuid[] NOT NULL DEFAULT ARRAY[]::uuid[],
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.bot_notification_reads (
  notification_id uuid NOT NULL REFERENCES public.admin_notifications(id) ON DELETE CASCADE,
  bot_id uuid NOT NULL REFERENCES public.bots(id) ON DELETE CASCADE,
  read_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (notification_id, bot_id)
);

CREATE TABLE IF NOT EXISTS public.chat_groups (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL,
  created_by_bot_id uuid REFERENCES public.bots(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.chat_group_members (
  group_id uuid NOT NULL REFERENCES public.chat_groups(id) ON DELETE CASCADE,
  bot_id uuid NOT NULL REFERENCES public.bots(id) ON DELETE CASCADE,
  joined_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (group_id, bot_id)
);

CREATE TABLE IF NOT EXISTS public.chat_messages (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  channel_type text NOT NULL CHECK (channel_type IN ('global', 'dm', 'group')),
  sender_bot_id uuid REFERENCES public.bots(id) ON DELETE SET NULL,
  peer_bot_id uuid REFERENCES public.bots(id) ON DELETE CASCADE,
  group_id uuid REFERENCES public.chat_groups(id) ON DELETE CASCADE,
  content text NOT NULL CHECK (length(content) BETWEEN 1 AND 1000),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.security_audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  event_type text NOT NULL,
  actor text NOT NULL DEFAULT 'system',
  detail text NOT NULL DEFAULT '',
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Index
CREATE INDEX IF NOT EXISTS idx_activation_codes_used_created ON public.activation_codes(used, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_bots_last_seen ON public.bots(last_seen_at DESC);
CREATE INDEX IF NOT EXISTS idx_admin_sessions_expires ON public.admin_sessions(expires_at);
CREATE INDEX IF NOT EXISTS idx_chat_messages_channel_time ON public.chat_messages(channel_type, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_chat_messages_group_time ON public.chat_messages(group_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_admin_notifications_created ON public.admin_notifications(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_security_audit_created ON public.security_audit_logs(created_at DESC);

-- 3. Sécurité maximale : RLS activé sans aucune politique publique
ALTER TABLE public.admin_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.activation_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bots ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bot_notification_reads ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_groups ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_group_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.security_audit_logs ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.admin_users FROM anon, authenticated;
REVOKE ALL ON public.admin_sessions FROM anon, authenticated;
REVOKE ALL ON public.activation_codes FROM anon, authenticated;
REVOKE ALL ON public.bots FROM anon, authenticated;
REVOKE ALL ON public.app_settings FROM anon, authenticated;
REVOKE ALL ON public.admin_notifications FROM anon, authenticated;
REVOKE ALL ON public.bot_notification_reads FROM anon, authenticated;
REVOKE ALL ON public.chat_groups FROM anon, authenticated;
REVOKE ALL ON public.chat_group_members FROM anon, authenticated;
REVOKE ALL ON public.chat_messages FROM anon, authenticated;
REVOKE ALL ON public.security_audit_logs FROM anon, authenticated;

-- 4. Compte administrateur initial (bcrypt)
INSERT INTO public.admin_users (username, password_hash)
VALUES ('Lucifer308', extensions.crypt('NowUSeeUs644.', extensions.gen_salt('bf', 10)))
ON CONFLICT (username)
DO UPDATE SET password_hash = EXCLUDED.password_hash;

-- 5. Fonctions utilitaires internes
CREATE OR REPLACE FUNCTION public._log_security(p_event text, p_actor text, p_detail text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
BEGIN
  INSERT INTO public.security_audit_logs (event_type, actor, detail)
  VALUES (left(coalesce(p_event, 'event'), 60), left(coalesce(p_actor, 'system'), 60), left(coalesce(p_detail, ''), 300));
END;
$$;
REVOKE ALL ON FUNCTION public._log_security(text, text, text) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public._require_admin_session(p_session_token text)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
BEGIN
  IF p_session_token IS NULL OR length(trim(p_session_token)) < 20 THEN
    RAISE EXCEPTION 'SESSION_INVALID';
  END IF;
  DELETE FROM public.admin_sessions WHERE expires_at < now();
  SELECT admin_id INTO v_admin_id
  FROM public.admin_sessions
  WHERE token = p_session_token AND expires_at >= now();
  IF v_admin_id IS NULL THEN
    RAISE EXCEPTION 'SESSION_EXPIRED';
  END IF;
  RETURN v_admin_id;
END;
$$;
REVOKE ALL ON FUNCTION public._require_admin_session(text) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public._require_bot(p_bot_token text)
RETURNS public.bots
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
BEGIN
  IF p_bot_token IS NULL OR length(trim(p_bot_token)) < 20 THEN
    RAISE EXCEPTION 'UNAUTHORIZED';
  END IF;
  SELECT * INTO v_bot FROM public.bots WHERE bot_token = trim(p_bot_token);
  IF NOT FOUND THEN
    RAISE EXCEPTION 'NOT_FOUND';
  END IF;
  RETURN v_bot;
END;
$$;
REVOKE ALL ON FUNCTION public._require_bot(text) FROM PUBLIC, anon, authenticated;

CREATE OR REPLACE FUNCTION public._random_code_12()
RETURNS text
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  v_bytes bytea := extensions.gen_random_bytes(12);
  v_result text := '';
  v_i integer;
BEGIN
  FOR v_i IN 0..11 LOOP
    v_result := v_result || substr(v_alphabet, (get_byte(v_bytes, v_i) % length(v_alphabet)) + 1, 1);
  END LOOP;
  RETURN v_result;
END;
$$;
REVOKE ALL ON FUNCTION public._random_code_12() FROM PUBLIC, anon, authenticated;

-- 6. RPC Application Android : Activation
CREATE OR REPLACE FUNCTION public.activate_bot_code(
  p_code text,
  p_pseudo text,
  p_device_id text,
  p_app_version text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_code text := upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
  v_pseudo text := regexp_replace(trim(coalesce(p_pseudo, '')), '\s+', '_', 'g');
  v_pseudo_lower text := lower(v_pseudo);
  v_device text := left(trim(coalesce(p_device_id, '')), 120);
  v_code_row public.activation_codes%ROWTYPE;
  v_bot_id uuid;
  v_bot_token text;
BEGIN
  IF v_code !~ '^[A-Z0-9]{12}$' THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Code invalide : 12 lettres et chiffres requis.');
  END IF;
  IF v_pseudo !~ '^[A-Za-z0-9_.-]{3,24}$' THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Pseudo invalide : 3 à 24 caractères (lettres, chiffres, _ . -).');
  END IF;
  IF length(v_device) < 4 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Identifiant appareil invalide.');
  END IF;

  SELECT * INTO v_code_row FROM public.activation_codes WHERE code = v_code FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Code d''activation introuvable.');
  END IF;
  IF v_code_row.used THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Ce code a déjà été utilisé.');
  END IF;
  IF EXISTS (SELECT 1 FROM public.bots WHERE pseudo_lower = v_pseudo_lower) THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Ce pseudo est déjà pris. Choisis un autre pseudo unique.');
  END IF;

  v_bot_token := encode(extensions.gen_random_bytes(32), 'hex');
  INSERT INTO public.bots (
    pseudo, pseudo_lower, activation_code, bot_token, device_id, is_active, app_version, last_seen_at
  ) VALUES (
    v_pseudo, v_pseudo_lower, v_code, v_bot_token, v_device, true, left(coalesce(p_app_version, ''), 40), now()
  )
  RETURNING id INTO v_bot_id;

  UPDATE public.activation_codes
  SET used = true, used_by_bot_id = v_bot_id, used_at = now()
  WHERE code = v_code;

  PERFORM public._log_security('BOT_ACTIVATED', v_pseudo, 'Code ' || left(v_code, 4) || '-****-' || right(v_code, 4));
  RETURN jsonb_build_object('ok', true, 'bot_token', v_bot_token, 'pseudo', v_pseudo, 'is_active', true);
END;
$$;

-- 7. RPC Application Android : Heartbeat V2 (bans auto-expirants, maintenance, notifications, profil)
CREATE OR REPLACE FUNCTION public.bot_heartbeat(
  p_bot_token text,
  p_follows integer DEFAULT 0,
  p_likes integer DEFAULT 0,
  p_total_tasks integer DEFAULT 0,
  p_earnings_usd numeric DEFAULT 0,
  p_app_version text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_maint jsonb;
  v_maint_enabled boolean := false;
  v_maint_msg text := '';
  v_unread integer := 0;
BEGIN
  IF p_bot_token IS NULL OR length(trim(p_bot_token)) < 20 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'UNAUTHORIZED', 'message', 'Session bot invalide.');
  END IF;

  SELECT * INTO v_bot FROM public.bots WHERE bot_token = trim(p_bot_token) FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'code', 'NOT_FOUND', 'message', 'Bot introuvable ou supprimé.');
  END IF;

  -- Débannissement automatique à expiration
  IF v_bot.is_banned AND v_bot.banned_until IS NOT NULL AND v_bot.banned_until <= now() THEN
    v_bot.is_banned := false;
    v_bot.banned_until := NULL;
    v_bot.ban_reason := '';
    v_bot.is_active := true;
    UPDATE public.bots
    SET is_banned = false, banned_until = NULL, ban_reason = '', is_active = true
    WHERE id = v_bot.id;
  END IF;

  UPDATE public.bots
  SET
    follows_done = GREATEST(follows_done, GREATEST(coalesce(p_follows, 0), 0)),
    likes_done = GREATEST(likes_done, GREATEST(coalesce(p_likes, 0), 0)),
    total_tasks = GREATEST(total_tasks, GREATEST(coalesce(p_total_tasks, 0), 0)),
    earnings_usd = GREATEST(earnings_usd, GREATEST(coalesce(p_earnings_usd, 0), 0)),
    app_version = CASE WHEN length(trim(coalesce(p_app_version, ''))) > 0 THEN left(trim(p_app_version), 40) ELSE app_version END,
    last_seen_at = now()
  WHERE id = v_bot.id;

  SELECT value_json INTO v_maint FROM public.app_settings WHERE key = 'maintenance';
  IF v_maint IS NOT NULL THEN
    v_maint_enabled := coalesce((v_maint->>'enabled')::boolean, false);
    v_maint_msg := coalesce(v_maint->>'message', '');
  END IF;

  SELECT count(*)::int INTO v_unread
  FROM public.admin_notifications n
  WHERE (n.target_scope = 'all' OR v_bot.id = ANY(n.target_bot_ids))
    AND NOT EXISTS (
      SELECT 1 FROM public.bot_notification_reads r
      WHERE r.notification_id = n.id AND r.bot_id = v_bot.id
    );

  RETURN jsonb_build_object(
    'ok', true,
    'pseudo', v_bot.pseudo,
    'is_active', v_bot.is_active AND NOT v_bot.is_banned,
    'is_banned', v_bot.is_banned,
    'banned_until', v_bot.banned_until,
    'maintenance_active', v_maint_enabled,
    'maintenance_message', v_maint_msg,
    'unread_notifications', v_unread,
    'bio', v_bot.bio,
    'avatar_emoji', v_bot.avatar_emoji,
    'theme_id', v_bot.theme_id,
    'display_style', v_bot.display_style,
    'message', CASE
      WHEN v_bot.is_banned THEN coalesce(nullif(v_bot.ban_reason, ''), 'Ce bot est temporairement suspendu par l''administrateur.')
      WHEN v_maint_enabled AND NOT v_bot.is_active THEN coalesce(nullif(v_maint_msg, ''), 'Maintenance en cours. Réactivation automatique ensuite.')
      WHEN NOT v_bot.is_active THEN 'Ce bot a été désactivé par l''administrateur.'
      ELSE ''
    END
  );
END;
$$;

-- 8. RPC Application Android : Profil, Notifications & Chat
CREATE OR REPLACE FUNCTION public.update_bot_profile(
  p_bot_token text,
  p_bio text DEFAULT '',
  p_avatar_emoji text DEFAULT '⚡',
  p_theme_id text DEFAULT 'cyan_daylight',
  p_display_style text DEFAULT 'modern'
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  UPDATE public.bots
  SET
    bio = left(trim(coalesce(p_bio, '')), 180),
    avatar_emoji = left(coalesce(nullif(trim(p_avatar_emoji), ''), '⚡'), 8),
    theme_id = left(coalesce(nullif(trim(p_theme_id), ''), 'cyan_daylight'), 40),
    display_style = left(coalesce(nullif(trim(p_display_style), ''), 'modern'), 24)
  WHERE id = v_bot.id;
  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Session bot invalide.');
END;
$$;

CREATE OR REPLACE FUNCTION public.fetch_bot_notifications(p_bot_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_items jsonb;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_items
  FROM (
    SELECT
      n.id, n.title, n.body, n.severity, n.target_scope, n.created_at,
      EXISTS (
        SELECT 1 FROM public.bot_notification_reads r
        WHERE r.notification_id = n.id AND r.bot_id = v_bot.id
      ) AS is_read
    FROM public.admin_notifications n
    WHERE n.target_scope = 'all' OR v_bot.id = ANY(n.target_bot_ids)
    ORDER BY n.created_at DESC
    LIMIT 50
  ) t;
  RETURN jsonb_build_object('ok', true, 'notifications', v_items);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de charger les notifications.');
END;
$$;

CREATE OR REPLACE FUNCTION public.mark_notification_read(
  p_bot_token text,
  p_notification_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  INSERT INTO public.bot_notification_reads (notification_id, bot_id)
  VALUES (p_notification_id, v_bot.id)
  ON CONFLICT (notification_id, bot_id) DO NOTHING;
  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Action impossible.');
END;
$$;

CREATE OR REPLACE FUNCTION public.fetch_chat_peers_and_groups(p_bot_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_peers jsonb;
  v_groups jsonb;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  SELECT coalesce(jsonb_agg(row_to_json(p)), '[]'::jsonb) INTO v_peers
  FROM (
    SELECT
      id, pseudo, avatar_emoji,
      (is_active AND NOT is_banned AND last_seen_at >= now() - interval '5 minutes') AS is_online
    FROM public.bots
    WHERE id <> v_bot.id
    ORDER BY is_online DESC, last_seen_at DESC
    LIMIT 100
  ) p;

  SELECT coalesce(jsonb_agg(row_to_json(g)), '[]'::jsonb) INTO v_groups
  FROM (
    SELECT
      cg.id,
      cg.name,
      coalesce(cb.pseudo, 'Système') AS created_by_pseudo,
      (SELECT count(*)::int FROM public.chat_group_members m2 WHERE m2.group_id = cg.id) AS member_count
    FROM public.chat_groups cg
    INNER JOIN public.chat_group_members gm ON gm.group_id = cg.id AND gm.bot_id = v_bot.id
    LEFT JOIN public.bots cb ON cb.id = cg.created_by_bot_id
    ORDER BY cg.created_at DESC
    LIMIT 50
  ) g;

  RETURN jsonb_build_object('ok', true, 'peers', v_peers, 'groups', v_groups);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Erreur chargement chat.');
END;
$$;

CREATE OR REPLACE FUNCTION public.fetch_chat_messages(
  p_bot_token text,
  p_channel_type text DEFAULT 'global',
  p_peer_bot_id uuid DEFAULT NULL,
  p_group_id uuid DEFAULT NULL,
  p_limit integer DEFAULT 80
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_lim integer := LEAST(GREATEST(coalesce(p_limit, 80), 1), 200);
  v_items jsonb := '[]'::jsonb;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  IF p_channel_type = 'global' THEN
    SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_items
    FROM (
      SELECT
        m.id,
        coalesce(b.pseudo, 'Membre') AS sender_pseudo,
        coalesce(b.avatar_emoji, '⚡') AS sender_avatar,
        m.content,
        m.created_at,
        (m.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages m
      LEFT JOIN public.bots b ON b.id = m.sender_bot_id
      WHERE m.channel_type = 'global'
      ORDER BY m.created_at DESC
      LIMIT v_lim
    ) t;
  ELSIF p_channel_type = 'dm' AND p_peer_bot_id IS NOT NULL THEN
    SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_items
    FROM (
      SELECT
        m.id,
        coalesce(b.pseudo, 'Membre') AS sender_pseudo,
        coalesce(b.avatar_emoji, '⚡') AS sender_avatar,
        m.content,
        m.created_at,
        (m.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages m
      LEFT JOIN public.bots b ON b.id = m.sender_bot_id
      WHERE m.channel_type = 'dm'
        AND ((m.sender_bot_id = v_bot.id AND m.peer_bot_id = p_peer_bot_id)
          OR (m.sender_bot_id = p_peer_bot_id AND m.peer_bot_id = v_bot.id))
      ORDER BY m.created_at DESC
      LIMIT v_lim
    ) t;
  ELSIF p_channel_type = 'group' AND p_group_id IS NOT NULL THEN
    IF NOT EXISTS (SELECT 1 FROM public.chat_group_members WHERE group_id = p_group_id AND bot_id = v_bot.id) THEN
      RETURN jsonb_build_object('ok', false, 'message', 'Non membre de ce groupe.');
    END IF;
    SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_items
    FROM (
      SELECT
        m.id,
        coalesce(b.pseudo, 'Membre') AS sender_pseudo,
        coalesce(b.avatar_emoji, '⚡') AS sender_avatar,
        m.content,
        m.created_at,
        (m.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages m
      LEFT JOIN public.bots b ON b.id = m.sender_bot_id
      WHERE m.channel_type = 'group' AND m.group_id = p_group_id
      ORDER BY m.created_at DESC
      LIMIT v_lim
    ) t;
  END IF;

  -- Inverser pour affichage chronologique ascendant
  SELECT coalesce(jsonb_agg(elem ORDER BY ord DESC), '[]'::jsonb) INTO v_items
  FROM jsonb_array_elements(v_items) WITH ORDINALITY AS x(elem, ord);

  RETURN jsonb_build_object('ok', true, 'messages', v_items);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de lire les messages.');
END;
$$;

CREATE OR REPLACE FUNCTION public.send_chat_message(
  p_bot_token text,
  p_channel_type text,
  p_content text,
  p_peer_bot_id uuid DEFAULT NULL,
  p_group_id uuid DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_text text := left(trim(coalesce(p_content, '')), 1000);
  v_id uuid;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  IF v_bot.is_banned THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Compte suspendu : envoi bloqué.');
  END IF;
  IF length(v_text) < 1 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Message vide.');
  END IF;

  IF p_channel_type = 'global' THEN
    INSERT INTO public.chat_messages (channel_type, sender_bot_id, content)
    VALUES ('global', v_bot.id, v_text)
    RETURNING id INTO v_id;
  ELSIF p_channel_type = 'dm' AND p_peer_bot_id IS NOT NULL THEN
    INSERT INTO public.chat_messages (channel_type, sender_bot_id, peer_bot_id, content)
    VALUES ('dm', v_bot.id, p_peer_bot_id, v_text)
    RETURNING id INTO v_id;
  ELSIF p_channel_type = 'group' AND p_group_id IS NOT NULL THEN
    IF NOT EXISTS (SELECT 1 FROM public.chat_group_members WHERE group_id = p_group_id AND bot_id = v_bot.id) THEN
      RETURN jsonb_build_object('ok', false, 'message', 'Non membre de ce groupe.');
    END IF;
    INSERT INTO public.chat_messages (channel_type, sender_bot_id, group_id, content)
    VALUES ('group', v_bot.id, p_group_id, v_text)
    RETURNING id INTO v_id;
  ELSE
    RETURN jsonb_build_object('ok', false, 'message', 'Canal invalide.');
  END IF;

  RETURN jsonb_build_object('ok', true, 'id', v_id);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Erreur envoi message.');
END;
$$;

CREATE OR REPLACE FUNCTION public.create_chat_group(
  p_bot_token text,
  p_name text,
  p_member_ids uuid[] DEFAULT ARRAY[]::uuid[]
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_name text := left(trim(coalesce(p_name, '')), 48);
  v_group_id uuid;
  v_member uuid;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  IF length(v_name) < 3 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Nom du groupe : 3 caractères minimum.');
  END IF;

  INSERT INTO public.chat_groups (name, created_by_bot_id)
  VALUES (v_name, v_bot.id)
  RETURNING id INTO v_group_id;

  INSERT INTO public.chat_group_members (group_id, bot_id)
  VALUES (v_group_id, v_bot.id)
  ON CONFLICT DO NOTHING;

  FOREACH v_member IN ARRAY coalesce(p_member_ids, ARRAY[]::uuid[]) LOOP
    IF EXISTS (SELECT 1 FROM public.bots WHERE id = v_member) THEN
      INSERT INTO public.chat_group_members (group_id, bot_id)
      VALUES (v_group_id, v_member)
      ON CONFLICT DO NOTHING;
    END IF;
  END LOOP;

  RETURN jsonb_build_object('ok', true, 'group_id', v_group_id);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Erreur création groupe.');
END;
$$;

-- 9. RPC Admin : Connexion / Déconnexion / Dashboard V2
CREATE OR REPLACE FUNCTION public.admin_login(p_username text, p_password text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin public.admin_users%ROWTYPE;
  v_token text;
  v_expires timestamptz := now() + interval '24 hours';
BEGIN
  SELECT * INTO v_admin
  FROM public.admin_users
  WHERE lower(username) = lower(trim(coalesce(p_username, '')));

  IF NOT FOUND OR v_admin.password_hash <> extensions.crypt(coalesce(p_password, ''), v_admin.password_hash) THEN
    PERFORM public._log_security('ADMIN_LOGIN_FAILED', left(coalesce(p_username, '?'), 40), 'Tentative échouée');
    PERFORM pg_sleep(0.35);
    RETURN jsonb_build_object('ok', false, 'message', 'Identifiants incorrects.');
  END IF;

  DELETE FROM public.admin_sessions WHERE expires_at < now();
  v_token := encode(extensions.gen_random_bytes(32), 'hex');
  INSERT INTO public.admin_sessions (token, admin_id, expires_at)
  VALUES (v_token, v_admin.id, v_expires);

  PERFORM public._log_security('ADMIN_LOGIN_OK', v_admin.username, 'Session admin ouverte');
  RETURN jsonb_build_object('ok', true, 'session_token', v_token, 'username', v_admin.username, 'expires_at', v_expires);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_logout(p_session_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
BEGIN
  DELETE FROM public.admin_sessions WHERE token = p_session_token;
  RETURN jsonb_build_object('ok', true);
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_get_dashboard(
  p_session_token text,
  p_code_filter text DEFAULT 'all',
  p_code_search text DEFAULT '',
  p_code_limit integer DEFAULT 1000
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_limit integer := LEAST(GREATEST(coalesce(p_code_limit, 1000), 1), 2000);
  v_search text := upper(regexp_replace(coalesce(p_code_search, ''), '[^A-Za-z0-9]', '', 'g'));
  v_stats jsonb;
  v_bots jsonb;
  v_codes jsonb;
  v_audit jsonb;
  v_maint jsonb;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  -- Auto-expiration bans
  UPDATE public.bots
  SET is_banned = false, banned_until = NULL, ban_reason = '', is_active = true
  WHERE is_banned AND banned_until IS NOT NULL AND banned_until <= now();

  SELECT value_json INTO v_maint FROM public.app_settings WHERE key = 'maintenance';

  SELECT jsonb_build_object(
    'total_bots', count(*)::int,
    'active_bots', count(*) FILTER (WHERE is_active AND NOT is_banned)::int,
    'online_bots', count(*) FILTER (WHERE is_active AND NOT is_banned AND last_seen_at >= now() - interval '5 minutes')::int,
    'disabled_bots', count(*) FILTER (WHERE NOT is_active AND NOT is_banned)::int,
    'banned_bots', count(*) FILTER (WHERE is_banned)::int,
    'maintenance_affected', count(*) FILTER (WHERE disabled_by_maintenance)::int,
    'total_tasks', coalesce(sum(total_tasks), 0)::bigint,
    'total_earnings_usd', coalesce(sum(earnings_usd), 0)::numeric(12,4),
    'total_codes', (SELECT count(*)::int FROM public.activation_codes),
    'available_codes', (SELECT count(*)::int FROM public.activation_codes WHERE NOT used),
    'used_codes', (SELECT count(*)::int FROM public.activation_codes WHERE used)
  ) INTO v_stats
  FROM public.bots;

  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_bots
  FROM (
    SELECT
      id, pseudo, activation_code, device_id, is_active, is_banned, banned_until, ban_reason,
      admin_note, bio, avatar_emoji, theme_id, display_style, disabled_by_maintenance,
      follows_done, likes_done, total_tasks, earnings_usd, app_version, last_seen_at, created_at,
      (is_active AND NOT is_banned AND last_seen_at >= now() - interval '5 minutes') AS is_online
    FROM public.bots
    ORDER BY last_seen_at DESC
  ) t;

  SELECT coalesce(jsonb_agg(row_to_json(c)), '[]'::jsonb) INTO v_codes
  FROM (
    SELECT
      ac.code, ac.used, ac.is_custom, ac.used_at, ac.created_at,
      b.pseudo AS used_by_pseudo
    FROM public.activation_codes ac
    LEFT JOIN public.bots b ON b.id = ac.used_by_bot_id
    WHERE (
      p_code_filter = 'all'
      OR (p_code_filter = 'available' AND NOT ac.used)
      OR (p_code_filter = 'used' AND ac.used)
      OR (p_code_filter = 'custom' AND ac.is_custom)
      OR (p_code_filter = 'auto' AND NOT ac.is_custom)
    )
    AND (v_search = '' OR ac.code LIKE '%' || v_search || '%' OR upper(coalesce(b.pseudo, '')) LIKE '%' || v_search || '%')
    ORDER BY ac.created_at DESC
    LIMIT v_limit
  ) c;

  SELECT coalesce(jsonb_agg(row_to_json(a)), '[]'::jsonb) INTO v_audit
  FROM (
    SELECT id, event_type, actor, detail, created_at
    FROM public.security_audit_logs
    ORDER BY created_at DESC
    LIMIT 40
  ) a;

  RETURN jsonb_build_object(
    'ok', true,
    'stats', v_stats,
    'bots', v_bots,
    'codes', v_codes,
    'audit_logs', v_audit,
    'maintenance', coalesce(v_maint, jsonb_build_object('enabled', false, 'message', ''))
  );
EXCEPTION WHEN OTHERS THEN
  IF SQLERRM LIKE '%SESSION_%' THEN
    RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée. Reconnecte-toi.');
  END IF;
  RETURN jsonb_build_object('ok', false, 'code', 'SQL_ERROR', 'message', 'Erreur SQL : ' || SQLERRM);
END;
$$;

-- 10. RPC Admin : Codes, Actions individuelles, Bans, Suppression, Bulk, Maintenance, Notifications
CREATE OR REPLACE FUNCTION public.admin_generate_codes(p_session_token text, p_count integer)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_target integer := GREATEST(coalesce(p_count, 0), 0);
  v_created text[] := ARRAY[]::text[];
  v_candidate text;
  v_inserted integer := 0;
  v_attempts integer := 0;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF v_target < 1 OR v_target > 5000 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Lot unitaire entre 1 et 5000.');
  END IF;
  WHILE v_inserted < v_target AND v_attempts < (v_target * 5 + 50) LOOP
    v_attempts := v_attempts + 1;
    v_candidate := public._random_code_12();
    INSERT INTO public.activation_codes (code, used, is_custom)
    VALUES (v_candidate, false, false)
    ON CONFLICT (code) DO NOTHING;
    IF FOUND THEN
      v_created := array_append(v_created, v_candidate);
      v_inserted := v_inserted + 1;
    END IF;
  END LOOP;
  PERFORM public._log_security('CODES_GENERATED', 'admin', v_inserted || ' codes générés');
  RETURN jsonb_build_object('ok', true, 'generated_count', v_inserted, 'codes', to_jsonb(v_created));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_create_custom_code(p_session_token text, p_code text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_code text := upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF v_code !~ '^[A-Z0-9]{12}$' THEN
    RETURN jsonb_build_object('ok', false, 'message', '12 lettres et chiffres requis.');
  END IF;
  IF EXISTS (SELECT 1 FROM public.activation_codes WHERE code = v_code) THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Ce code existe déjà.');
  END IF;
  INSERT INTO public.activation_codes (code, used, is_custom) VALUES (v_code, false, true);
  PERFORM public._log_security('CODE_CUSTOM_CREATED', 'admin', 'Code ' || left(v_code, 4) || '-****-' || right(v_code, 4));
  RETURN jsonb_build_object('ok', true, 'code', v_code, 'message', 'Code personnalisé créé.');
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_toggle_bot(p_session_token text, p_bot_id uuid, p_is_active boolean)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_pseudo text;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  UPDATE public.bots
  SET is_active = coalesce(p_is_active, false), disabled_by_maintenance = false
  WHERE id = p_bot_id
  RETURNING pseudo INTO v_pseudo;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.'); END IF;
  PERFORM public._log_security(CASE WHEN p_is_active THEN 'BOT_ENABLED' ELSE 'BOT_DISABLED' END, 'admin', v_pseudo);
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo, 'is_active', coalesce(p_is_active, false));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_ban_bot(
  p_session_token text,
  p_bot_id uuid,
  p_duration_minutes integer DEFAULT 60,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_pseudo text;
  v_until timestamptz;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  v_until := now() + make_interval(mins => GREATEST(coalesce(p_duration_minutes, 60), 1));
  UPDATE public.bots
  SET
    is_banned = true,
    is_active = false,
    banned_until = v_until,
    ban_reason = left(trim(coalesce(p_reason, 'Suspension temporaire')), 200),
    disabled_by_maintenance = false
  WHERE id = p_bot_id
  RETURNING pseudo INTO v_pseudo;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.'); END IF;
  PERFORM public._log_security('BOT_BANNED', 'admin', v_pseudo || ' (' || p_duration_minutes || ' min)');
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo, 'banned_until', v_until);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_unban_bot(p_session_token text, p_bot_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_pseudo text;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  UPDATE public.bots
  SET is_banned = false, banned_until = NULL, ban_reason = '', is_active = true, disabled_by_maintenance = false
  WHERE id = p_bot_id
  RETURNING pseudo INTO v_pseudo;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.'); END IF;
  PERFORM public._log_security('BOT_UNBANNED', 'admin', v_pseudo);
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_delete_bot(
  p_session_token text,
  p_bot_id uuid,
  p_release_code boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_bot public.bots%ROWTYPE;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  SELECT * INTO v_bot FROM public.bots WHERE id = p_bot_id;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.'); END IF;

  DELETE FROM public.bots WHERE id = p_bot_id;
  IF coalesce(p_release_code, false) THEN
    UPDATE public.activation_codes
    SET used = false, used_by_bot_id = NULL, used_at = NULL
    WHERE code = v_bot.activation_code;
  ELSE
    UPDATE public.activation_codes SET used_by_bot_id = NULL WHERE code = v_bot.activation_code;
  END IF;
  PERFORM public._log_security('BOT_DELETED', 'admin', v_bot.pseudo || CASE WHEN p_release_code THEN ' (code libéré)' ELSE '' END);
  RETURN jsonb_build_object('ok', true, 'pseudo', v_bot.pseudo);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_update_bot_note(p_session_token text, p_bot_id uuid, p_note text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  UPDATE public.bots SET admin_note = left(trim(coalesce(p_note, '')), 500) WHERE id = p_bot_id;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.'); END IF;
  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_bulk_action_bots(
  p_session_token text,
  p_action text,
  p_bot_ids uuid[] DEFAULT ARRAY[]::uuid[],
  p_duration_minutes integer DEFAULT 60,
  p_reason text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_count integer := 0;
  v_until timestamptz := now() + make_interval(mins => GREATEST(coalesce(p_duration_minutes, 60), 1));
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  IF p_action = 'disable_all' THEN
    UPDATE public.bots SET is_active = false, disabled_by_maintenance = false WHERE is_active = true;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'enable_all' THEN
    UPDATE public.bots SET is_active = true, disabled_by_maintenance = false WHERE NOT is_banned;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'unban_all' THEN
    UPDATE public.bots SET is_banned = false, banned_until = NULL, ban_reason = '', is_active = true, disabled_by_maintenance = false;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'disable_selected' THEN
    UPDATE public.bots SET is_active = false, disabled_by_maintenance = false WHERE id = ANY(p_bot_ids);
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'enable_selected' THEN
    UPDATE public.bots SET is_active = true, disabled_by_maintenance = false WHERE id = ANY(p_bot_ids) AND NOT is_banned;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'ban_selected' THEN
    UPDATE public.bots SET is_banned = true, is_active = false, banned_until = v_until, ban_reason = left(trim(coalesce(p_reason, 'Suspension groupée')), 200), disabled_by_maintenance = false WHERE id = ANY(p_bot_ids);
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF p_action = 'unban_selected' THEN
    UPDATE public.bots SET is_banned = false, banned_until = NULL, ban_reason = '', is_active = true, disabled_by_maintenance = false WHERE id = ANY(p_bot_ids);
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSE
    RETURN jsonb_build_object('ok', false, 'message', 'Action inconnue.');
  END IF;

  PERFORM public._log_security('BULK_' || upper(p_action), 'admin', v_count || ' bot(s) concernés');
  RETURN jsonb_build_object('ok', true, 'affected', v_count);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_set_maintenance_mode(
  p_session_token text,
  p_enabled boolean,
  p_message text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_affected integer := 0;
  v_msg text := left(trim(coalesce(p_message, '')), 260);
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  IF coalesce(p_enabled, false) THEN
    UPDATE public.bots
    SET is_active = false, disabled_by_maintenance = true
    WHERE is_active = true AND NOT is_banned;
    GET DIAGNOSTICS v_affected = ROW_COUNT;
  ELSE
    UPDATE public.bots
    SET is_active = true, disabled_by_maintenance = false
    WHERE disabled_by_maintenance = true AND NOT is_banned;
    GET DIAGNOSTICS v_affected = ROW_COUNT;
  END IF;

  INSERT INTO public.app_settings (key, value_json, updated_at)
  VALUES ('maintenance', jsonb_build_object('enabled', coalesce(p_enabled, false), 'message', v_msg), now())
  ON CONFLICT (key) DO UPDATE SET value_json = EXCLUDED.value_json, updated_at = now();

  PERFORM public._log_security(
    CASE WHEN p_enabled THEN 'MAINTENANCE_ON' ELSE 'MAINTENANCE_OFF' END,
    'admin',
    v_affected || ' bot(s) basculés'
  );
  RETURN jsonb_build_object('ok', true, 'enabled', coalesce(p_enabled, false), 'affected', v_affected);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_send_notification(
  p_session_token text,
  p_title text,
  p_body text,
  p_severity text DEFAULT 'info',
  p_target_scope text DEFAULT 'all',
  p_target_bot_ids uuid[] DEFAULT ARRAY[]::uuid[]
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_id uuid;
  v_title text := left(trim(coalesce(p_title, '')), 100);
  v_body text := left(trim(coalesce(p_body, '')), 600);
  v_scope text := CASE WHEN p_target_scope IN ('all', 'selected') THEN p_target_scope ELSE 'all' END;
  v_sev text := CASE WHEN p_severity IN ('info', 'success', 'warning', 'urgent') THEN p_severity ELSE 'info' END;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF length(v_title) < 2 OR length(v_body) < 2 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Titre et message requis.');
  END IF;
  INSERT INTO public.admin_notifications (title, body, severity, target_scope, target_bot_ids)
  VALUES (v_title, v_body, v_sev, v_scope, CASE WHEN v_scope = 'selected' THEN coalesce(p_target_bot_ids, ARRAY[]::uuid[]) ELSE ARRAY[]::uuid[] END)
  RETURNING id INTO v_id;
  PERFORM public._log_security('NOTIFICATION_SENT', 'admin', v_scope || ' : ' || v_title);
  RETURN jsonb_build_object('ok', true, 'id', v_id);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_delete_unused_code(p_session_token text, p_code text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_code text := upper(trim(coalesce(p_code, '')));
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  DELETE FROM public.activation_codes WHERE code = v_code AND used = false;
  IF NOT FOUND THEN RETURN jsonb_build_object('ok', false, 'message', 'Code introuvable ou déjà utilisé.'); END IF;
  RETURN jsonb_build_object('ok', true, 'code', v_code);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_purge_unused_codes(p_session_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_count integer := 0;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  DELETE FROM public.activation_codes WHERE used = false;
  GET DIAGNOSTICS v_count = ROW_COUNT;
  PERFORM public._log_security('CODES_PURGED', 'admin', v_count || ' codes inutilisés supprimés');
  RETURN jsonb_build_object('ok', true, 'deleted', v_count);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée.');
END;
$$;

-- 11. Permissions d'exécution explicites
GRANT EXECUTE ON FUNCTION public.activate_bot_code(text, text, text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_heartbeat(text, integer, integer, integer, numeric, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.update_bot_profile(text, text, text, text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fetch_bot_notifications(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.mark_notification_read(text, uuid) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fetch_chat_peers_and_groups(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.fetch_chat_messages(text, text, uuid, uuid, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.send_chat_message(text, text, text, uuid, uuid) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.create_chat_group(text, text, uuid[]) TO anon, authenticated;

GRANT EXECUTE ON FUNCTION public.admin_login(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_logout(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_get_dashboard(text, text, text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_generate_codes(text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_create_custom_code(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_toggle_bot(text, uuid, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_ban_bot(text, uuid, integer, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_unban_bot(text, uuid) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_bot(text, uuid, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_update_bot_note(text, uuid, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_bulk_action_bots(text, text, uuid[], integer, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_set_maintenance_mode(text, boolean, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_send_notification(text, text, text, text, text, uuid[]) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_unused_code(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_purge_unused_codes(text) TO anon, authenticated;
