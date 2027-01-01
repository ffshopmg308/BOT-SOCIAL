-- =====================================================================
-- PR-Turbo / A-Free-Bot — Schéma Supabase Sécurisé V2
-- (Licences, Sécurité Renforcée, Chat Global/DM/Groupe, Profils,
--  Notifications Admin, Mode Maintenance & Journal d'Audit)
-- À exécuter intégralement dans Supabase -> SQL Editor -> New Query
-- (100% compatible mise à jour sans perte de données existantes)
-- =====================================================================

-- 1. Extension cryptographique
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;

-- 2. Tables principales (toutes verrouillées par RLS)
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
  banned_until timestamptz,
  ban_reason text NOT NULL DEFAULT '',
  admin_note text NOT NULL DEFAULT '',
  bio text NOT NULL DEFAULT '',
  avatar_emoji text NOT NULL DEFAULT '🤖',
  theme_id text NOT NULL DEFAULT 'obsidian_orange',
  display_style text NOT NULL DEFAULT 'modern',
  disabled_by_maintenance boolean NOT NULL DEFAULT false,
  follows_done integer NOT NULL DEFAULT 0,
  likes_done integer NOT NULL DEFAULT 0,
  total_tasks integer NOT NULL DEFAULT 0,
  earnings_usd numeric(12,4) NOT NULL DEFAULT 0,
  app_version text NOT NULL DEFAULT '',
  last_seen_at timestamptz NOT NULL DEFAULT now(),
  created_at timestamptz NOT NULL DEFAULT now(),
  token_rotated_at timestamptz NOT NULL DEFAULT now()
);

-- Migrations non-destructives si la table bots existait déjà
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS banned_until timestamptz;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS ban_reason text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS admin_note text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS bio text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS avatar_emoji text NOT NULL DEFAULT '🤖';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS theme_id text NOT NULL DEFAULT 'obsidian_orange';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS display_style text NOT NULL DEFAULT 'modern';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS disabled_by_maintenance boolean NOT NULL DEFAULT false;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS token_rotated_at timestamptz NOT NULL DEFAULT now();

-- Configuration globale (Maintenance & Mises à jour)
-- Compatible avec une base existante : si une ancienne table app_settings n'a pas
-- de colonne entière "id" (ou de clé unique dessus), elle est archivée sans perte de données.
DO $$
DECLARE
  v_table_exists boolean;
  v_has_valid_id boolean := false;
  v_archive_name text;
BEGIN
  SELECT EXISTS (
    SELECT 1
    FROM information_schema.tables
    WHERE table_schema = 'public' AND table_name = 'app_settings'
  ) INTO v_table_exists;

  IF v_table_exists THEN
    SELECT EXISTS (
      SELECT 1
      FROM information_schema.columns c
      JOIN information_schema.key_column_usage kcu
        ON kcu.table_schema = c.table_schema
       AND kcu.table_name = c.table_name
       AND kcu.column_name = c.column_name
      JOIN information_schema.table_constraints tc
        ON tc.constraint_schema = kcu.constraint_schema
       AND tc.constraint_name = kcu.constraint_name
       AND tc.constraint_type IN ('PRIMARY KEY', 'UNIQUE')
      WHERE c.table_schema = 'public'
        AND c.table_name = 'app_settings'
        AND c.column_name = 'id'
        AND c.data_type IN ('integer', 'smallint', 'bigint')
    ) INTO v_has_valid_id;

    IF NOT v_has_valid_id THEN
      v_archive_name := 'app_settings_legacy_' || to_char(now(), 'YYYYMMDD_HH24MISS');
      EXECUTE format('ALTER TABLE public.app_settings RENAME TO %I', v_archive_name);
      EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', v_archive_name);
      EXECUTE format('REVOKE ALL ON public.%I FROM anon, authenticated', v_archive_name);
      RAISE NOTICE 'Ancienne table app_settings archivée sous public.%', v_archive_name;
    END IF;
  END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.app_settings (
  id integer PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  maintenance_active boolean NOT NULL DEFAULT false,
  maintenance_message text NOT NULL DEFAULT '',
  maintenance_started_at timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE public.app_settings ADD COLUMN IF NOT EXISTS maintenance_active boolean NOT NULL DEFAULT false;
ALTER TABLE public.app_settings ADD COLUMN IF NOT EXISTS maintenance_message text NOT NULL DEFAULT '';
ALTER TABLE public.app_settings ADD COLUMN IF NOT EXISTS maintenance_started_at timestamptz;
ALTER TABLE public.app_settings ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();

DO $$
BEGIN
  INSERT INTO public.app_settings (id, maintenance_active, maintenance_message)
  SELECT 1, false, ''
  WHERE NOT EXISTS (SELECT 1 FROM public.app_settings WHERE id = 1);
END $$;

-- Notifications envoyées par l'administrateur
CREATE TABLE IF NOT EXISTS public.admin_notifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  title text NOT NULL,
  message text NOT NULL,
  severity text NOT NULL DEFAULT 'info' CHECK (severity IN ('info', 'success', 'warning', 'urgent')),
  target_type text NOT NULL DEFAULT 'all' CHECK (target_type IN ('all', 'single', 'selected')),
  target_bot_ids uuid[] NOT NULL DEFAULT '{}'::uuid[],
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.bot_notification_reads (
  bot_id uuid NOT NULL REFERENCES public.bots(id) ON DELETE CASCADE,
  notification_id uuid NOT NULL REFERENCES public.admin_notifications(id) ON DELETE CASCADE,
  read_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (bot_id, notification_id)
);

-- Chat entre utilisateurs (Global, Individuel DM, Groupe)
CREATE TABLE IF NOT EXISTS public.chat_groups (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL CHECK (length(trim(name)) BETWEEN 2 AND 48),
  description text NOT NULL DEFAULT '',
  created_by_bot_id uuid REFERENCES public.bots(id) ON DELETE SET NULL,
  member_bot_ids uuid[] NOT NULL DEFAULT '{}'::uuid[],
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.chat_messages (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  channel_type text NOT NULL CHECK (channel_type IN ('global', 'dm', 'group')),
  sender_bot_id uuid NOT NULL REFERENCES public.bots(id) ON DELETE CASCADE,
  recipient_bot_id uuid REFERENCES public.bots(id) ON DELETE CASCADE,
  group_id uuid REFERENCES public.chat_groups(id) ON DELETE CASCADE,
  body text NOT NULL CHECK (length(trim(body)) BETWEEN 1 AND 800),
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Journal d'audit sécurité et tentatives échouées (anti-bruteforce)
CREATE TABLE IF NOT EXISTS public.security_audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_type text NOT NULL CHECK (actor_type IN ('admin', 'bot', 'system')),
  actor_label text NOT NULL DEFAULT '',
  event_type text NOT NULL,
  detail text NOT NULL DEFAULT '',
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Migrations non-destructives sur toutes les tables (compatibilité bases v1/v2 existantes)
ALTER TABLE public.admin_users ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.admin_sessions ADD COLUMN IF NOT EXISTS admin_id uuid REFERENCES public.admin_users(id) ON DELETE CASCADE;
ALTER TABLE public.admin_sessions ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE public.admin_sessions ADD COLUMN IF NOT EXISTS expires_at timestamptz NOT NULL DEFAULT (now() + interval '24 hours');

ALTER TABLE public.activation_codes ADD COLUMN IF NOT EXISTS used boolean NOT NULL DEFAULT false;
ALTER TABLE public.activation_codes ADD COLUMN IF NOT EXISTS is_custom boolean NOT NULL DEFAULT false;
ALTER TABLE public.activation_codes ADD COLUMN IF NOT EXISTS used_by_bot_id uuid;
ALTER TABLE public.activation_codes ADD COLUMN IF NOT EXISTS used_at timestamptz;
ALTER TABLE public.activation_codes ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS is_active boolean NOT NULL DEFAULT true;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS follows_done integer NOT NULL DEFAULT 0;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS likes_done integer NOT NULL DEFAULT 0;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS total_tasks integer NOT NULL DEFAULT 0;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS earnings_usd numeric(12,4) NOT NULL DEFAULT 0;
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS app_version text NOT NULL DEFAULT '';
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS last_seen_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE public.bots ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS title text NOT NULL DEFAULT '';
ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS message text NOT NULL DEFAULT '';
ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS severity text NOT NULL DEFAULT 'info';
ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS target_type text NOT NULL DEFAULT 'all';
ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS target_bot_ids uuid[] NOT NULL DEFAULT '{}'::uuid[];
ALTER TABLE public.admin_notifications ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.bot_notification_reads ADD COLUMN IF NOT EXISTS read_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.chat_groups ADD COLUMN IF NOT EXISTS description text NOT NULL DEFAULT '';
ALTER TABLE public.chat_groups ADD COLUMN IF NOT EXISTS created_by_bot_id uuid REFERENCES public.bots(id) ON DELETE SET NULL;
ALTER TABLE public.chat_groups ADD COLUMN IF NOT EXISTS member_bot_ids uuid[] NOT NULL DEFAULT '{}'::uuid[];
ALTER TABLE public.chat_groups ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS channel_type text NOT NULL DEFAULT 'global';
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS sender_bot_id uuid REFERENCES public.bots(id) ON DELETE CASCADE;
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS recipient_bot_id uuid REFERENCES public.bots(id) ON DELETE CASCADE;
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS group_id uuid REFERENCES public.chat_groups(id) ON DELETE CASCADE;
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS body text NOT NULL DEFAULT '';
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE public.security_audit_logs ADD COLUMN IF NOT EXISTS actor_type text NOT NULL DEFAULT 'system';
ALTER TABLE public.security_audit_logs ADD COLUMN IF NOT EXISTS actor_label text NOT NULL DEFAULT '';
ALTER TABLE public.security_audit_logs ADD COLUMN IF NOT EXISTS event_type text NOT NULL DEFAULT '';
ALTER TABLE public.security_audit_logs ADD COLUMN IF NOT EXISTS detail text NOT NULL DEFAULT '';
ALTER TABLE public.security_audit_logs ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();

-- Index performants
CREATE INDEX IF NOT EXISTS idx_activation_codes_used_created ON public.activation_codes(used, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_bots_last_seen ON public.bots(last_seen_at DESC);
CREATE INDEX IF NOT EXISTS idx_bots_banned_until ON public.bots(banned_until);
CREATE INDEX IF NOT EXISTS idx_admin_sessions_expires ON public.admin_sessions(expires_at);
CREATE INDEX IF NOT EXISTS idx_notifications_created ON public.admin_notifications(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_chat_messages_channel_created ON public.chat_messages(channel_type, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_chat_messages_dm_pair ON public.chat_messages(sender_bot_id, recipient_bot_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_chat_messages_group_created ON public.chat_messages(group_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_security_logs_created ON public.security_audit_logs(created_at DESC);

-- 3. RLS strict : ZERO accès direct aux tables depuis le web ou l'APK
ALTER TABLE public.admin_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.activation_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bots ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bot_notification_reads ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_groups ENABLE ROW LEVEL SECURITY;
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
REVOKE ALL ON public.chat_messages FROM anon, authenticated;
REVOKE ALL ON public.security_audit_logs FROM anon, authenticated;

-- 4. Compte administrateur initial (mot de passe haché bcrypt côté serveur)
INSERT INTO public.admin_users (username, password_hash)
VALUES ('Lucifer308', extensions.crypt('NowUSeeUs644.', extensions.gen_salt('bf', 10)))
ON CONFLICT (username)
DO UPDATE SET password_hash = EXCLUDED.password_hash;

-- 5. Fonctions utilitaires internes
CREATE OR REPLACE FUNCTION public._log_security(
  p_actor_type text,
  p_actor_label text,
  p_event_type text,
  p_detail text DEFAULT ''
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
BEGIN
  INSERT INTO public.security_audit_logs (actor_type, actor_label, event_type, detail)
  VALUES (
    coalesce(p_actor_type, 'system'),
    left(coalesce(p_actor_label, ''), 80),
    left(coalesce(p_event_type, ''), 60),
    left(coalesce(p_detail, ''), 220)
  );
END;
$$;

REVOKE ALL ON FUNCTION public._log_security(text, text, text, text) FROM PUBLIC, anon, authenticated;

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
    RAISE EXCEPTION 'BOT_UNAUTHORIZED';
  END IF;

  SELECT * INTO v_bot
  FROM public.bots
  WHERE bot_token = trim(p_bot_token);

  IF NOT FOUND THEN
    RAISE EXCEPTION 'BOT_NOT_FOUND';
  END IF;

  -- Expiration auto d'un ban passé
  IF v_bot.banned_until IS NOT NULL AND v_bot.banned_until <= now() THEN
    UPDATE public.bots
    SET banned_until = NULL, ban_reason = ''
    WHERE id = v_bot.id
    RETURNING * INTO v_bot;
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

-- 6. RPC Android : Activation code à usage unique + pseudo unique + liaison appareil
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
  v_maint public.app_settings%ROWTYPE;
  v_recent_fails integer := 0;
BEGIN
  -- Anti-bruteforce par appareil
  SELECT count(*)::int INTO v_recent_fails
  FROM public.security_audit_logs
  WHERE actor_type = 'bot'
    AND actor_label = v_device
    AND event_type = 'ACTIVATE_FAILED'
    AND created_at >= now() - interval '10 minutes';

  IF v_recent_fails >= 10 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Trop de tentatives échouées. Patiente 10 minutes par sécurité.');
  END IF;

  IF v_code !~ '^[A-Z0-9]{12}$' THEN
    PERFORM public._log_security('bot', v_device, 'ACTIVATE_FAILED', 'Format code invalide');
    RETURN jsonb_build_object('ok', false, 'message', 'Code invalide : 12 lettres et chiffres requis.');
  END IF;

  IF v_pseudo !~ '^[A-Za-z0-9_.-]{3,24}$' THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Pseudo invalide : 3 à 24 caractères (lettres, chiffres, _ . -).');
  END IF;

  IF length(v_device) < 4 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Identifiant appareil invalide.');
  END IF;

  SELECT * INTO v_maint FROM public.app_settings WHERE id = 1;

  SELECT * INTO v_code_row
  FROM public.activation_codes
  WHERE code = v_code
  FOR UPDATE;

  IF NOT FOUND THEN
    PERFORM public._log_security('bot', v_device, 'ACTIVATE_FAILED', 'Code introuvable');
    RETURN jsonb_build_object('ok', false, 'message', 'Code d''activation introuvable.');
  END IF;

  IF v_code_row.used THEN
    PERFORM public._log_security('bot', v_device, 'ACTIVATE_FAILED', 'Tentative code déjà utilisé');
    RETURN jsonb_build_object('ok', false, 'message', 'Ce code a déjà été utilisé.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.bots WHERE pseudo_lower = v_pseudo_lower) THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Ce pseudo est déjà pris. Choisis un autre pseudo unique.');
  END IF;

  v_bot_token := encode(extensions.gen_random_bytes(32), 'hex');

  INSERT INTO public.bots (
    pseudo, pseudo_lower, activation_code, bot_token, device_id,
    is_active, disabled_by_maintenance, app_version, last_seen_at
  ) VALUES (
    v_pseudo, v_pseudo_lower, v_code, v_bot_token, v_device,
    NOT coalesce(v_maint.maintenance_active, false),
    coalesce(v_maint.maintenance_active, false),
    left(coalesce(p_app_version, ''), 40),
    now()
  )
  RETURNING id INTO v_bot_id;

  UPDATE public.activation_codes
  SET used = true, used_by_bot_id = v_bot_id, used_at = now()
  WHERE code = v_code;

  PERFORM public._log_security('bot', v_pseudo, 'ACTIVATE_OK', 'Activation réussie');

  RETURN jsonb_build_object(
    'ok', true,
    'bot_id', v_bot_id,
    'bot_token', v_bot_token,
    'pseudo', v_pseudo,
    'is_active', NOT coalesce(v_maint.maintenance_active, false),
    'maintenance_active', coalesce(v_maint.maintenance_active, false),
    'maintenance_message', coalesce(v_maint.maintenance_message, '')
  );
END;
$$;

-- 7. RPC Android : Heartbeat + statut maintenance + notifications non lues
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
  v_maint public.app_settings%ROWTYPE;
  v_is_banned boolean := false;
  v_effective_active boolean := false;
  v_msg text := '';
  v_unread integer := 0;
BEGIN
  IF p_bot_token IS NULL OR length(trim(p_bot_token)) < 20 THEN
    RETURN jsonb_build_object('ok', false, 'code', 'UNAUTHORIZED', 'message', 'Session bot invalide.');
  END IF;

  SELECT * INTO v_bot
  FROM public.bots
  WHERE bot_token = trim(p_bot_token)
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'code', 'NOT_FOUND', 'message', 'Bot introuvable ou supprimé.');
  END IF;

  SELECT * INTO v_maint FROM public.app_settings WHERE id = 1;

  IF v_bot.banned_until IS NOT NULL AND v_bot.banned_until <= now() THEN
    UPDATE public.bots
    SET banned_until = NULL, ban_reason = ''
    WHERE id = v_bot.id;
    v_bot.banned_until := NULL;
    v_bot.ban_reason := '';
  END IF;

  v_is_banned := v_bot.banned_until IS NOT NULL AND v_bot.banned_until > now();
  v_effective_active := v_bot.is_active AND NOT v_is_banned AND NOT coalesce(v_maint.maintenance_active, false);

  IF coalesce(v_maint.maintenance_active, false) THEN
    v_msg := coalesce(nullif(trim(v_maint.maintenance_message), ''), 'Maintenance en cours par l''administrateur. Les bots reprendront automatiquement à la fin.');
  ELSIF v_is_banned THEN
    v_msg := 'Bot banni temporairement jusqu''au ' || to_char(v_bot.banned_until AT TIME ZONE 'UTC', 'DD/MM HH24:MI') || ' UTC.';
    IF length(trim(coalesce(v_bot.ban_reason, ''))) > 0 THEN
      v_msg := v_msg || ' Motif : ' || v_bot.ban_reason;
    END IF;
  ELSIF NOT v_bot.is_active THEN
    v_msg := 'Ce bot a été désactivé par l''administrateur.';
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

  SELECT count(*)::int INTO v_unread
  FROM public.admin_notifications n
  WHERE (
    n.target_type = 'all'
    OR v_bot.id = ANY(n.target_bot_ids)
  )
  AND n.created_at >= v_bot.created_at - interval '1 day'
  AND NOT EXISTS (
    SELECT 1 FROM public.bot_notification_reads r
    WHERE r.bot_id = v_bot.id AND r.notification_id = n.id
  );

  RETURN jsonb_build_object(
    'ok', true,
    'bot_id', v_bot.id,
    'pseudo', v_bot.pseudo,
    'bio', v_bot.bio,
    'avatar_emoji', v_bot.avatar_emoji,
    'theme_id', v_bot.theme_id,
    'display_style', v_bot.display_style,
    'is_active', v_effective_active,
    'is_banned', v_is_banned,
    'banned_until', v_bot.banned_until,
    'maintenance_active', coalesce(v_maint.maintenance_active, false),
    'maintenance_message', coalesce(v_maint.maintenance_message, ''),
    'unread_notifications', v_unread,
    'message', v_msg
  );
END;
$$;

-- 8. RPC Android : Profil utilisateur (bio, emoji, thème, style) + rotation token sécurisée
CREATE OR REPLACE FUNCTION public.bot_update_profile(
  p_bot_token text,
  p_bio text DEFAULT '',
  p_avatar_emoji text DEFAULT '🤖',
  p_theme_id text DEFAULT 'obsidian_orange',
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
    bio = left(regexp_replace(trim(coalesce(p_bio, '')), '[\x00-\x1F]', ' ', 'g'), 160),
    avatar_emoji = left(coalesce(nullif(trim(p_avatar_emoji), ''), '🤖'), 12),
    theme_id = left(regexp_replace(coalesce(p_theme_id, 'obsidian_orange'), '[^a-z0-9_]', '', 'g'), 40),
    display_style = left(regexp_replace(coalesce(p_display_style, 'modern'), '[^a-z0-9_]', '', 'g'), 30),
    last_seen_at = now()
  WHERE id = v_bot.id;

  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Session bot invalide.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_rotate_token(p_bot_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_new_token text;
BEGIN
  v_bot := public._require_bot(p_bot_token);
  v_new_token := encode(extensions.gen_random_bytes(32), 'hex');

  UPDATE public.bots
  SET bot_token = v_new_token, token_rotated_at = now()
  WHERE id = v_bot.id;

  PERFORM public._log_security('bot', v_bot.pseudo, 'TOKEN_ROTATED', 'Renouvellement jeton bot');
  RETURN jsonb_build_object('ok', true, 'bot_token', v_new_token);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de renouveler le jeton.');
END;
$$;

-- 9. RPC Android : Notifications reçues depuis l'Admin
CREATE OR REPLACE FUNCTION public.bot_get_notifications(
  p_bot_token text,
  p_limit integer DEFAULT 40
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_lim integer := LEAST(GREATEST(coalesce(p_limit, 40), 1), 100);
  v_rows jsonb;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_rows
  FROM (
    SELECT
      n.id,
      n.title,
      n.message,
      n.severity,
      n.target_type,
      n.created_at,
      EXISTS (
        SELECT 1 FROM public.bot_notification_reads r
        WHERE r.bot_id = v_bot.id AND r.notification_id = n.id
      ) AS is_read
    FROM public.admin_notifications n
    WHERE (n.target_type = 'all' OR v_bot.id = ANY(n.target_bot_ids))
      AND n.created_at >= v_bot.created_at - interval '7 days'
    ORDER BY n.created_at DESC
    LIMIT v_lim
  ) t;

  RETURN jsonb_build_object('ok', true, 'notifications', v_rows);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de charger les notifications.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_mark_notifications_read(
  p_bot_token text,
  p_notification_ids uuid[] DEFAULT NULL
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

  INSERT INTO public.bot_notification_reads (bot_id, notification_id)
  SELECT v_bot.id, n.id
  FROM public.admin_notifications n
  WHERE (n.target_type = 'all' OR v_bot.id = ANY(n.target_bot_ids))
    AND (p_notification_ids IS NULL OR n.id = ANY(p_notification_ids))
  ON CONFLICT DO NOTHING;

  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Erreur mise à jour lecture.');
END;
$$;

-- 10. RPC Android : Chat entre utilisateurs (Global / Individuel DM / Groupe)
--     Sécurité : aucun bot_token, aucun code d'activation ni device_id n'est exposé.
CREATE OR REPLACE FUNCTION public.bot_list_chat_peers(p_bot_token text)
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
      id,
      pseudo,
      avatar_emoji,
      bio,
      theme_id,
      likes_done,
      (is_active AND (banned_until IS NULL OR banned_until <= now()) AND last_seen_at >= now() - interval '5 minutes') AS is_online
    FROM public.bots
    WHERE id <> v_bot.id
      AND (banned_until IS NULL OR banned_until <= now())
    ORDER BY (last_seen_at >= now() - interval '5 minutes') DESC, last_seen_at DESC
    LIMIT 150
  ) p;

  SELECT coalesce(jsonb_agg(row_to_json(g)), '[]'::jsonb) INTO v_groups
  FROM (
    SELECT
      cg.id,
      cg.name,
      cg.description,
      cardinality(cg.member_bot_ids) AS member_count,
      (v_bot.id = ANY(cg.member_bot_ids) OR cg.created_by_bot_id = v_bot.id) AS is_member,
      cg.created_at
    FROM public.chat_groups cg
    ORDER BY cg.created_at DESC
    LIMIT 60
  ) g;

  RETURN jsonb_build_object(
    'ok', true,
    'self_id', v_bot.id,
    'self_pseudo', v_bot.pseudo,
    'peers', v_peers,
    'groups', v_groups
  );
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de charger les discussions.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_create_chat_group(
  p_bot_token text,
  p_name text,
  p_description text DEFAULT '',
  p_member_ids uuid[] DEFAULT '{}'::uuid[]
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_name text := left(regexp_replace(trim(coalesce(p_name, '')), '[\x00-\x1F]', ' ', 'g'), 48);
  v_desc text := left(regexp_replace(trim(coalesce(p_description, '')), '[\x00-\x1F]', ' ', 'g'), 140);
  v_members uuid[];
  v_group_id uuid;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  IF v_bot.banned_until IS NOT NULL AND v_bot.banned_until > now() THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Action interdite pendant un bannissement.');
  END IF;

  IF length(v_name) < 2 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Nom de groupe trop court (min 2 caractères).');
  END IF;

  SELECT array_agg(DISTINCT x) INTO v_members
  FROM unnest(array_append(coalesce(p_member_ids, '{}'::uuid[]), v_bot.id)) AS x
  WHERE x IS NOT NULL;

  INSERT INTO public.chat_groups (name, description, created_by_bot_id, member_bot_ids)
  VALUES (v_name, v_desc, v_bot.id, coalesce(v_members, ARRAY[v_bot.id]))
  RETURNING id INTO v_group_id;

  RETURN jsonb_build_object('ok', true, 'group_id', v_group_id, 'name', v_name);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de créer le groupe.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_join_chat_group(
  p_bot_token text,
  p_group_id uuid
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

  UPDATE public.chat_groups
  SET member_bot_ids = (
    SELECT array_agg(DISTINCT x)
    FROM unnest(array_append(member_bot_ids, v_bot.id)) AS x
  )
  WHERE id = p_group_id;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Groupe introuvable.');
  END IF;

  RETURN jsonb_build_object('ok', true);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Impossible de rejoindre le groupe.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_get_chat_messages(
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
  v_chan text := lower(trim(coalesce(p_channel_type, 'global')));
  v_lim integer := LEAST(GREATEST(coalesce(p_limit, 80), 1), 150);
  v_rows jsonb;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  IF v_chan = 'global' THEN
    SELECT coalesce(jsonb_agg(row_to_json(m) ORDER BY m.created_at ASC), '[]'::jsonb) INTO v_rows
    FROM (
      SELECT
        cm.id,
        cm.channel_type,
        cm.sender_bot_id,
        b.pseudo AS sender_pseudo,
        b.avatar_emoji AS sender_emoji,
        cm.body,
        cm.created_at,
        (cm.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages cm
      JOIN public.bots b ON b.id = cm.sender_bot_id
      WHERE cm.channel_type = 'global'
      ORDER BY cm.created_at DESC
      LIMIT v_lim
    ) m;

  ELSIF v_chan = 'dm' AND p_peer_bot_id IS NOT NULL THEN
    SELECT coalesce(jsonb_agg(row_to_json(m) ORDER BY m.created_at ASC), '[]'::jsonb) INTO v_rows
    FROM (
      SELECT
        cm.id,
        cm.channel_type,
        cm.sender_bot_id,
        b.pseudo AS sender_pseudo,
        b.avatar_emoji AS sender_emoji,
        cm.body,
        cm.created_at,
        (cm.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages cm
      JOIN public.bots b ON b.id = cm.sender_bot_id
      WHERE cm.channel_type = 'dm'
        AND (
          (cm.sender_bot_id = v_bot.id AND cm.recipient_bot_id = p_peer_bot_id)
          OR (cm.sender_bot_id = p_peer_bot_id AND cm.recipient_bot_id = v_bot.id)
        )
      ORDER BY cm.created_at DESC
      LIMIT v_lim
    ) m;

  ELSIF v_chan = 'group' AND p_group_id IS NOT NULL THEN
    SELECT coalesce(jsonb_agg(row_to_json(m) ORDER BY m.created_at ASC), '[]'::jsonb) INTO v_rows
    FROM (
      SELECT
        cm.id,
        cm.channel_type,
        cm.sender_bot_id,
        b.pseudo AS sender_pseudo,
        b.avatar_emoji AS sender_emoji,
        cm.body,
        cm.created_at,
        (cm.sender_bot_id = v_bot.id) AS is_mine
      FROM public.chat_messages cm
      JOIN public.bots b ON b.id = cm.sender_bot_id
      WHERE cm.channel_type = 'group' AND cm.group_id = p_group_id
      ORDER BY cm.created_at DESC
      LIMIT v_lim
    ) m;
  ELSE
    v_rows := '[]'::jsonb;
  END IF;

  RETURN jsonb_build_object('ok', true, 'messages', v_rows);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Erreur chargement messages.');
END;
$$;

CREATE OR REPLACE FUNCTION public.bot_send_chat_message(
  p_bot_token text,
  p_channel_type text,
  p_body text,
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
  v_chan text := lower(trim(coalesce(p_channel_type, 'global')));
  v_body text := left(regexp_replace(trim(coalesce(p_body, '')), '[\x00-\x08\x0B\x0C\x0E-\x1F]', ' ', 'g'), 800);
  v_recent integer := 0;
  v_msg_id uuid;
BEGIN
  v_bot := public._require_bot(p_bot_token);

  IF v_bot.banned_until IS NOT NULL AND v_bot.banned_until > now() THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Chat bloqué pendant le bannissement.');
  END IF;

  IF length(v_body) < 1 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Message vide.');
  END IF;

  -- Anti-spam : max 8 messages toutes les 15 secondes
  SELECT count(*)::int INTO v_recent
  FROM public.chat_messages
  WHERE sender_bot_id = v_bot.id AND created_at >= now() - interval '15 seconds';

  IF v_recent >= 8 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Envoi trop rapide. Patiente quelques secondes.');
  END IF;

  IF v_chan = 'global' THEN
    INSERT INTO public.chat_messages (channel_type, sender_bot_id, body)
    VALUES ('global', v_bot.id, v_body)
    RETURNING id INTO v_msg_id;
  ELSIF v_chan = 'dm' THEN
    IF p_peer_bot_id IS NULL OR NOT EXISTS (SELECT 1 FROM public.bots WHERE id = p_peer_bot_id) THEN
      RETURN jsonb_build_object('ok', false, 'message', 'Destinataire introuvable.');
    END IF;
    INSERT INTO public.chat_messages (channel_type, sender_bot_id, recipient_bot_id, body)
    VALUES ('dm', v_bot.id, p_peer_bot_id, v_body)
    RETURNING id INTO v_msg_id;
  ELSIF v_chan = 'group' THEN
    IF p_group_id IS NULL OR NOT EXISTS (SELECT 1 FROM public.chat_groups WHERE id = p_group_id) THEN
      RETURN jsonb_build_object('ok', false, 'message', 'Groupe introuvable.');
    END IF;
    -- Auto-adhésion à l'envoi si non membre
    UPDATE public.chat_groups
    SET member_bot_ids = (
      SELECT array_agg(DISTINCT x) FROM unnest(array_append(member_bot_ids, v_bot.id)) AS x
    )
    WHERE id = p_group_id AND NOT (v_bot.id = ANY(member_bot_ids));

    INSERT INTO public.chat_messages (channel_type, sender_bot_id, group_id, body)
    VALUES ('group', v_bot.id, p_group_id, v_body)
    RETURNING id INTO v_msg_id;
  ELSE
    RETURN jsonb_build_object('ok', false, 'message', 'Canal inconnu.');
  END IF;

  RETURN jsonb_build_object('ok', true, 'id', v_msg_id);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'message', 'Envoi impossible.');
END;
$$;

-- 11. RPC Panel Admin : Connexion sécurisée avec anti-bruteforce
CREATE OR REPLACE FUNCTION public.admin_login(
  p_username text,
  p_password text
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin public.admin_users%ROWTYPE;
  v_token text;
  v_expires timestamptz := now() + interval '24 hours';
  v_user text := trim(coalesce(p_username, ''));
  v_fails integer := 0;
BEGIN
  SELECT count(*)::int INTO v_fails
  FROM public.security_audit_logs
  WHERE actor_type = 'admin'
    AND lower(actor_label) = lower(v_user)
    AND event_type = 'ADMIN_LOGIN_FAILED'
    AND created_at >= now() - interval '10 minutes';

  IF v_fails >= 8 THEN
    PERFORM pg_sleep(0.5);
    RETURN jsonb_build_object('ok', false, 'message', 'Compte temporairement verrouillé (trop d''échecs). Réessaie dans 10 minutes.');
  END IF;

  SELECT * INTO v_admin
  FROM public.admin_users
  WHERE lower(username) = lower(v_user);

  IF NOT FOUND OR v_admin.password_hash <> extensions.crypt(coalesce(p_password, ''), v_admin.password_hash) THEN
    PERFORM pg_sleep(0.45);
    PERFORM public._log_security('admin', v_user, 'ADMIN_LOGIN_FAILED', 'Identifiants invalides');
    RETURN jsonb_build_object('ok', false, 'message', 'Identifiants incorrects.');
  END IF;

  DELETE FROM public.admin_sessions WHERE expires_at < now();

  v_token := encode(extensions.gen_random_bytes(32), 'hex');
  INSERT INTO public.admin_sessions (token, admin_id, expires_at)
  VALUES (v_token, v_admin.id, v_expires);

  PERFORM public._log_security('admin', v_admin.username, 'ADMIN_LOGIN_OK', 'Session ouverte');

  RETURN jsonb_build_object(
    'ok', true,
    'session_token', v_token,
    'username', v_admin.username,
    'expires_at', v_expires
  );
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

-- 12. RPC Panel Admin : Dashboard complet (bots, codes, maintenance, notifs, audit sécurité)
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
  v_raw_search text := lower(trim(coalesce(p_code_search, '')));
  v_code_search text := upper(regexp_replace(coalesce(p_code_search, ''), '[^A-Za-z0-9]', '', 'g'));
  v_stats jsonb;
  v_bots jsonb;
  v_codes jsonb;
  v_maint jsonb;
  v_notifs jsonb;
  v_audit jsonb;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  UPDATE public.bots
  SET banned_until = NULL, ban_reason = ''
  WHERE banned_until IS NOT NULL AND banned_until <= now();

  SELECT jsonb_build_object(
    'active', maintenance_active,
    'message', maintenance_message,
    'started_at', maintenance_started_at,
    'affected_bots', (SELECT count(*)::int FROM public.bots WHERE disabled_by_maintenance)
  ) INTO v_maint
  FROM public.app_settings WHERE id = 1;

  SELECT jsonb_build_object(
    'total_bots', count(*)::int,
    'active_bots', count(*) FILTER (WHERE is_active AND (banned_until IS NULL OR banned_until <= now()))::int,
    'online_bots', count(*) FILTER (WHERE is_active AND (banned_until IS NULL OR banned_until <= now()) AND last_seen_at >= now() - interval '5 minutes')::int,
    'disabled_bots', count(*) FILTER (WHERE NOT is_active AND (banned_until IS NULL OR banned_until <= now()))::int,
    'banned_bots', count(*) FILTER (WHERE banned_until IS NOT NULL AND banned_until > now())::int,
    'total_tasks', coalesce(sum(total_tasks), 0)::bigint,
    'total_earnings_usd', coalesce(sum(earnings_usd), 0)::numeric(12,4),
    'total_codes', (SELECT count(*)::int FROM public.activation_codes),
    'available_codes', (SELECT count(*)::int FROM public.activation_codes WHERE NOT used),
    'used_codes', (SELECT count(*)::int FROM public.activation_codes WHERE used),
    'custom_codes', (SELECT count(*)::int FROM public.activation_codes WHERE is_custom)
  ) INTO v_stats
  FROM public.bots;

  SELECT coalesce(jsonb_agg(row_to_json(t)), '[]'::jsonb) INTO v_bots
  FROM (
    SELECT
      id,
      pseudo,
      activation_code,
      device_id,
      is_active,
      banned_until,
      ban_reason,
      admin_note,
      bio,
      avatar_emoji,
      theme_id,
      display_style,
      disabled_by_maintenance,
      follows_done,
      likes_done,
      total_tasks,
      earnings_usd,
      app_version,
      last_seen_at,
      created_at,
      COALESCE(is_permanently_banned, false) AS is_permanently_banned,
      last_active_at,
      COALESCE(today_earnings_usd, 0) AS today_earnings_usd,
      COALESCE(last_30d_earnings_usd, 0) AS last_30d_earnings_usd,
      GREATEST(COALESCE(lifetime_earnings_usd, 0), COALESCE(earnings_usd, 0)) AS lifetime_earnings_usd,
      COALESCE(verifying_tasks, 0) AS verifying_tasks,
      COALESCE(paid_tasks, 0) AS paid_tasks,
      COALESCE(rejected_tasks, 0) AS rejected_tasks,
      (banned_until IS NOT NULL AND banned_until > now()) AS is_banned,
      (is_active AND NOT COALESCE(is_permanently_banned, false) AND (banned_until IS NULL OR banned_until <= now()) AND last_seen_at >= now() - interval '5 minutes') AS is_online
    FROM public.bots
    ORDER BY last_seen_at DESC
  ) t;

  SELECT coalesce(jsonb_agg(row_to_json(c)), '[]'::jsonb) INTO v_codes
  FROM (
    SELECT
      ac.code,
      ac.used,
      ac.is_custom,
      ac.used_at,
      ac.created_at,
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
    AND (
      v_raw_search = ''
      OR (v_code_search <> '' AND ac.code LIKE '%' || v_code_search || '%')
      OR lower(coalesce(b.pseudo, '')) LIKE '%' || v_raw_search || '%'
    )
    ORDER BY ac.created_at DESC
    LIMIT v_limit
  ) c;

  SELECT coalesce(jsonb_agg(row_to_json(n)), '[]'::jsonb) INTO v_notifs
  FROM (
    SELECT id, title, message, severity, target_type, target_bot_ids, created_at
    FROM public.admin_notifications
    ORDER BY created_at DESC
    LIMIT 30
  ) n;

  SELECT coalesce(jsonb_agg(row_to_json(a)), '[]'::jsonb) INTO v_audit
  FROM (
    SELECT id, actor_type, actor_label, event_type, detail, created_at
    FROM public.security_audit_logs
    ORDER BY created_at DESC
    LIMIT 40
  ) a;

  RETURN jsonb_build_object(
    'ok', true,
    'maintenance', v_maint,
    'stats', v_stats,
    'bots', v_bots,
    'codes', v_codes,
    'notifications', v_notifs,
    'security_logs', v_audit
  );
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée. Reconnecte-toi.');
END;
$$;

-- 13. RPC Panel Admin : Mode Maintenance (snapshot des bots actifs -> désactivation -> restauration exacte)
CREATE OR REPLACE FUNCTION public.admin_set_maintenance(
  p_session_token text,
  p_active boolean,
  p_message text DEFAULT ''
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_count integer := 0;
  v_msg text := left(trim(coalesce(p_message, '')), 240);
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  IF coalesce(p_active, false) THEN
    -- Activer la maintenance : mémoriser UNIQUEMENT les bots qui étaient actifs
    UPDATE public.bots
    SET disabled_by_maintenance = true, is_active = false
    WHERE is_active = true;
    GET DIAGNOSTICS v_count = ROW_COUNT;

    UPDATE public.app_settings
    SET
      maintenance_active = true,
      maintenance_message = CASE WHEN v_msg <> '' THEN v_msg ELSE 'Maintenance en cours par l''administrateur.' END,
      maintenance_started_at = now(),
      updated_at = now()
    WHERE id = 1;

    PERFORM public._log_security('admin', 'Admin', 'MAINTENANCE_START', format('%s bots mis en pause maintenance', v_count));
    RETURN jsonb_build_object('ok', true, 'maintenance_active', true, 'affected_count', v_count);
  ELSE
    -- Fin de maintenance : réactiver UNIQUEMENT ceux qui ont été désactivés par la maintenance
    UPDATE public.bots
    SET is_active = true, disabled_by_maintenance = false
    WHERE disabled_by_maintenance = true;
    GET DIAGNOSTICS v_count = ROW_COUNT;

    UPDATE public.app_settings
    SET
      maintenance_active = false,
      maintenance_message = '',
      maintenance_started_at = NULL,
      updated_at = now()
    WHERE id = 1;

    PERFORM public._log_security('admin', 'Admin', 'MAINTENANCE_END', format('%s bots restaurés', v_count));
    RETURN jsonb_build_object('ok', true, 'maintenance_active', false, 'restored_count', v_count);
  END IF;
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- 14. RPC Panel Admin : Envoyer une notification (tous, un bot, ou sélection)
CREATE OR REPLACE FUNCTION public.admin_send_notification(
  p_session_token text,
  p_title text,
  p_message text,
  p_severity text DEFAULT 'info',
  p_target_type text DEFAULT 'all',
  p_target_bot_ids uuid[] DEFAULT '{}'::uuid[]
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_title text := left(trim(coalesce(p_title, '')), 80);
  v_msg text := left(trim(coalesce(p_message, '')), 500);
  v_sev text := CASE WHEN lower(trim(coalesce(p_severity, ''))) IN ('info', 'success', 'warning', 'urgent') THEN lower(trim(p_severity)) ELSE 'info' END;
  v_target text := CASE WHEN lower(trim(coalesce(p_target_type, ''))) IN ('all', 'single', 'selected') THEN lower(trim(p_target_type)) ELSE 'all' END;
  v_notif_id uuid;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  IF length(v_title) < 2 OR length(v_msg) < 2 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Titre et message obligatoires (min 2 car.).');
  END IF;

  IF v_target <> 'all' AND (p_target_bot_ids IS NULL OR array_length(p_target_bot_ids, 1) IS NULL) THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Aucun bot destinataire sélectionné.');
  END IF;

  INSERT INTO public.admin_notifications (title, message, severity, target_type, target_bot_ids)
  VALUES (v_title, v_msg, v_sev, v_target, CASE WHEN v_target = 'all' THEN '{}'::uuid[] ELSE p_target_bot_ids END)
  RETURNING id INTO v_notif_id;

  PERFORM public._log_security('admin', 'Admin', 'NOTIFICATION_SENT', format('%s (%s)', v_title, v_target));
  RETURN jsonb_build_object('ok', true, 'id', v_notif_id);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- 15. RPCs existants préservés & mis à jour
CREATE OR REPLACE FUNCTION public.admin_generate_codes(
  p_session_token text,
  p_count integer
)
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
  v_max_attempts integer;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF v_target < 1 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Indique un nombre supérieur ou égal à 1.');
  END IF;
  IF v_target > 5000 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Lot unitaire max : 5000.');
  END IF;
  v_max_attempts := v_target * 5 + 50;
  WHILE v_inserted < v_target AND v_attempts < v_max_attempts LOOP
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
  RETURN jsonb_build_object('ok', true, 'generated_count', v_inserted, 'codes', to_jsonb(v_created));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée ou erreur génération.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_create_custom_code(
  p_session_token text,
  p_code text
)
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
    RETURN jsonb_build_object('ok', false, 'message', 'Le code doit contenir exactement 12 lettres et chiffres (A-Z, 0-9).');
  END IF;
  IF EXISTS (SELECT 1 FROM public.activation_codes WHERE code = v_code) THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Ce code existe déjà dans la base de données.');
  END IF;
  INSERT INTO public.activation_codes (code, used, is_custom)
  VALUES (v_code, false, true);
  RETURN jsonb_build_object('ok', true, 'code', v_code, 'message', 'Code personnalisé créé avec succès.');
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée ou code invalide.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_toggle_bot(
  p_session_token text,
  p_bot_id uuid,
  p_is_active boolean
)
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
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.');
  END IF;
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo, 'is_active', coalesce(p_is_active, false));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_toggle_all_bots(
  p_session_token text,
  p_is_active boolean,
  p_clear_bans boolean DEFAULT false
)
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
  UPDATE public.bots
  SET
    is_active = coalesce(p_is_active, false),
    disabled_by_maintenance = false,
    banned_until = CASE WHEN coalesce(p_clear_bans, false) THEN NULL ELSE banned_until END,
    ban_reason = CASE WHEN coalesce(p_clear_bans, false) THEN '' ELSE ban_reason END,
    is_permanently_banned = CASE WHEN coalesce(p_clear_bans, false) THEN false ELSE is_permanently_banned END,
    permanently_banned_at = CASE WHEN coalesce(p_clear_bans, false) THEN NULL ELSE permanently_banned_at END,
    deactivated_at = CASE WHEN coalesce(p_clear_bans, false) THEN NULL ELSE deactivated_at END
  WHERE true;
  GET DIAGNOSTICS v_count = ROW_COUNT;
  RETURN jsonb_build_object('ok', true, 'updated_count', v_count, 'is_active', coalesce(p_is_active, false));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_ban_bot(
  p_session_token text,
  p_bot_id uuid,
  p_duration_minutes integer,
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
  v_mins integer := LEAST(GREATEST(coalesce(p_duration_minutes, 0), 0), 525600);
  v_until timestamptz;
  v_reason text := left(trim(coalesce(p_reason, '')), 180);
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF v_mins > 0 THEN
    v_until := now() + make_interval(mins => v_mins);
    UPDATE public.bots
    SET banned_until = v_until, ban_reason = v_reason
    WHERE id = p_bot_id
    RETURNING pseudo INTO v_pseudo;
  ELSE
    v_until := NULL;
    UPDATE public.bots
    SET banned_until = NULL, ban_reason = '', is_active = true, disabled_by_maintenance = false,
        is_permanently_banned = false, permanently_banned_at = NULL, deactivated_at = NULL
    WHERE id = p_bot_id
    RETURNING pseudo INTO v_pseudo;
  END IF;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.');
  END IF;
  PERFORM public._log_security('admin', v_pseudo, CASE WHEN v_mins > 0 THEN 'BOT_BANNED' ELSE 'BOT_UNBANNED' END, v_reason);
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo, 'banned_until', v_until);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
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
  SELECT * INTO v_bot FROM public.bots WHERE id = p_bot_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.');
  END IF;
  DELETE FROM public.bots WHERE id = p_bot_id;
  IF coalesce(p_release_code, false) THEN
    UPDATE public.activation_codes SET used = false, used_by_bot_id = NULL, used_at = NULL WHERE code = v_bot.activation_code;
  ELSE
    UPDATE public.activation_codes SET used_by_bot_id = NULL WHERE code = v_bot.activation_code;
  END IF;
  PERFORM public._log_security('admin', v_bot.pseudo, 'BOT_DELETED', format('Code libéré: %s', coalesce(p_release_code, false)));
  RETURN jsonb_build_object('ok', true, 'pseudo', v_bot.pseudo, 'code', v_bot.activation_code, 'code_released', coalesce(p_release_code, false));
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_bulk_bot_action(
  p_session_token text,
  p_bot_ids uuid[],
  p_action text,
  p_duration_minutes integer DEFAULT 0,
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
  v_mins integer := LEAST(GREATEST(coalesce(p_duration_minutes, 0), 0), 525600);
  v_reason text := left(trim(coalesce(p_reason, '')), 180);
  v_codes text[];
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF p_bot_ids IS NULL OR array_length(p_bot_ids, 1) IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Aucun bot sélectionné.');
  END IF;
  CASE lower(trim(coalesce(p_action, '')))
    WHEN 'enable' THEN
      UPDATE public.bots SET is_active = true, disabled_by_maintenance = false WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
    WHEN 'disable' THEN
      UPDATE public.bots SET is_active = false, disabled_by_maintenance = false WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
    WHEN 'ban' THEN
      IF v_mins < 1 THEN
        RETURN jsonb_build_object('ok', false, 'message', 'Durée de bannissement requise (> 0 min).');
      END IF;
      UPDATE public.bots SET banned_until = now() + make_interval(mins => v_mins), ban_reason = v_reason WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
    WHEN 'unban' THEN
      UPDATE public.bots
      SET banned_until = NULL, ban_reason = '', is_active = true, disabled_by_maintenance = false,
          is_permanently_banned = false, permanently_banned_at = NULL, deactivated_at = NULL
      WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
    WHEN 'delete' THEN
      SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE id = ANY(p_bot_ids);
      DELETE FROM public.bots WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
      IF v_codes IS NOT NULL THEN
        UPDATE public.activation_codes SET used_by_bot_id = NULL WHERE code = ANY(v_codes);
      END IF;
    WHEN 'delete_release' THEN
      SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE id = ANY(p_bot_ids);
      DELETE FROM public.bots WHERE id = ANY(p_bot_ids);
      GET DIAGNOSTICS v_count = ROW_COUNT;
      IF v_codes IS NOT NULL THEN
        UPDATE public.activation_codes SET used = false, used_by_bot_id = NULL, used_at = NULL WHERE code = ANY(v_codes);
      END IF;
    ELSE
      RETURN jsonb_build_object('ok', false, 'message', 'Action groupée inconnue.');
  END CASE;
  RETURN jsonb_build_object('ok', true, 'updated_count', v_count);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_update_bot_note(
  p_session_token text,
  p_bot_id uuid,
  p_note text
)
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
  SET admin_note = left(trim(coalesce(p_note, '')), 200)
  WHERE id = p_bot_id
  RETURNING pseudo INTO v_pseudo;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.');
  END IF;
  RETURN jsonb_build_object('ok', true, 'pseudo', v_pseudo);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_delete_unused_code(
  p_session_token text,
  p_code text
)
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
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Code introuvable ou déjà utilisé.');
  END IF;
  RETURN jsonb_build_object('ok', true, 'code', v_code);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

CREATE OR REPLACE FUNCTION public.admin_purge_unused_codes(
  p_session_token text
)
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
  RETURN jsonb_build_object('ok', true, 'deleted_count', v_count);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- 16. Permissions explicites sur les RPC uniquement
GRANT EXECUTE ON FUNCTION public.activate_bot_code(text, text, text, text) TO anon, authenticated;
-- (Grant de bot_heartbeat déplacé en section 17 après migration v3)
GRANT EXECUTE ON FUNCTION public.bot_update_profile(text, text, text, text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_rotate_token(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_get_notifications(text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_mark_notifications_read(text, uuid[]) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_list_chat_peers(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_create_chat_group(text, text, text, uuid[]) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_join_chat_group(text, uuid) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_get_chat_messages(text, text, uuid, uuid, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_send_chat_message(text, text, text, uuid, uuid) TO anon, authenticated;

GRANT EXECUTE ON FUNCTION public.admin_login(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_logout(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_get_dashboard(text, text, text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_set_maintenance(text, boolean, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_send_notification(text, text, text, text, text, uuid[]) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_generate_codes(text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_create_custom_code(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_toggle_bot(text, uuid, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_toggle_all_bots(text, boolean, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_ban_bot(text, uuid, integer, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_bot(text, uuid, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_bulk_bot_action(text, uuid[], text, integer, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_update_bot_note(text, uuid, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_unused_code(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_purge_unused_codes(text) TO anon, authenticated;

-- ============================================================================
-- 17. MIGRATION v3 (Non-destructive) :
--     - Mise à jour obligatoire (version, taille, changelog, lien HTTPS)
--     - Inactivité automatique (2j -> désactivé, +2j / 4j total -> ban définitif)
--     - Gains réels DEPUIS LE DÉBUT + classement Leaderboard
--     - Suppression massive par critère (sélection, désactivés, bans, version < X, TOUT)
--     - RPC publique sécurisée pour le site des codes disponibles & leaderboard
-- ============================================================================

ALTER TABLE public.app_settings
  ADD COLUMN IF NOT EXISTS update_required boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS latest_version_name text NOT NULL DEFAULT '1.0.5',
  ADD COLUMN IF NOT EXISTS latest_version_code integer NOT NULL DEFAULT 105,
  ADD COLUMN IF NOT EXISTS update_apk_size text NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS update_changelog text NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS update_download_url text NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS force_update boolean NOT NULL DEFAULT true;

ALTER TABLE public.bots
  ADD COLUMN IF NOT EXISTS is_permanently_banned boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS deactivated_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS permanently_banned_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS last_active_at timestamptz NULL,
  ADD COLUMN IF NOT EXISTS today_earnings_usd numeric(12,4) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS last_30d_earnings_usd numeric(12,4) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS lifetime_earnings_usd numeric(12,4) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS verifying_tasks integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS paid_tasks integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS rejected_tasks integer NOT NULL DEFAULT 0;

UPDATE public.bots
SET last_active_at = COALESCE(last_active_at, last_seen_at, created_at)
WHERE last_active_at IS NULL;

CREATE OR REPLACE FUNCTION public._update_info_json()
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
  SELECT jsonb_build_object(
    'update_required', COALESCE(s.update_required, false),
    'latest_version_name', COALESCE(s.latest_version_name, '1.0.5'),
    'latest_version_code', COALESCE(s.latest_version_code, 105),
    'update_apk_size', COALESCE(s.update_apk_size, ''),
    'update_changelog', COALESCE(s.update_changelog, ''),
    'update_download_url', COALESCE(s.update_download_url, ''),
    'force_update', COALESCE(s.force_update, true)
  )
  FROM public.app_settings s
  LIMIT 1;
$$;

-- Applique la règle stricte d'inactivité :
--   >= 2 jours sans activité réelle -> désactivation automatique
--   >= 2 jours supplémentaires (4 jours total) -> ban définitif (nouveau code requis)
CREATE OR REPLACE FUNCTION public._apply_inactivity_enforcement()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_disabled_count integer := 0;
  v_perm_banned_count integer := 0;
BEGIN
  UPDATE public.bots
  SET
    is_active = false,
    disabled_by_maintenance = false,
    deactivated_at = COALESCE(deactivated_at, now())
  WHERE is_active = true
    AND is_permanently_banned = false
    AND COALESCE(last_active_at, last_seen_at, created_at) <= now() - interval '2 days';
  GET DIAGNOSTICS v_disabled_count = ROW_COUNT;

  UPDATE public.bots
  SET
    is_active = false,
    is_permanently_banned = true,
    permanently_banned_at = COALESCE(permanently_banned_at, now()),
    ban_reason = 'Ban définitif automatique (inactivité ≥ 4 jours)'
  WHERE is_permanently_banned = false
    AND COALESCE(last_active_at, last_seen_at, created_at) <= now() - interval '4 days'
    AND (deactivated_at IS NULL OR deactivated_at <= now() - interval '2 days');
  GET DIAGNOSTICS v_perm_banned_count = ROW_COUNT;

  IF v_disabled_count > 0 OR v_perm_banned_count > 0 THEN
    PERFORM public._log_security(
      'system',
      'inactivity_sweep',
      'INACTIVITY_ENFORCED',
      format('Désactivés: %s • Ban déf.: %s', v_disabled_count, v_perm_banned_count)
    );
  END IF;

  RETURN jsonb_build_object(
    'disabled_count', v_disabled_count,
    'perm_banned_count', v_perm_banned_count
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.public_get_update_info()
RETURNS jsonb
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
  SELECT COALESCE(
    public._update_info_json(),
    jsonb_build_object(
      'update_required', false,
      'latest_version_name', '1.0.5',
      'latest_version_code', 105,
      'update_apk_size', '',
      'update_changelog', '',
      'update_download_url', '',
      'force_update', true
    )
  );
$$;

-- RPC publique sécurisée pour le 2e site (codes DISPONIBLES uniquement + classement gains réels + bannière MAJ)
-- Ne renvoie JAMAIS bot_token, device_id, notes privées, ni les codes déjà utilisés.
CREATE OR REPLACE FUNCTION public.public_get_available_codes_and_leaderboard()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_codes jsonb;
  v_board jsonb;
  v_update jsonb;
  v_avail_count integer := 0;
BEGIN
  PERFORM public._apply_inactivity_enforcement();

  SELECT count(*)::integer INTO v_avail_count
  FROM public.activation_codes
  WHERE used = false;

  SELECT COALESCE(jsonb_agg(row_to_json(c)), '[]'::jsonb) INTO v_codes
  FROM (
    SELECT code, is_custom, created_at
    FROM public.activation_codes
    WHERE used = false
    ORDER BY created_at DESC
    LIMIT 500
  ) c;

  SELECT COALESCE(jsonb_agg(row_to_json(b)), '[]'::jsonb) INTO v_board
  FROM (
    SELECT
      pseudo,
      COALESCE(avatar_emoji, '⚡') AS avatar_emoji,
      GREATEST(COALESCE(lifetime_earnings_usd, 0), COALESCE(earnings_usd, 0)) AS lifetime_earnings_usd,
      COALESCE(today_earnings_usd, 0) AS today_earnings_usd,
      COALESCE(total_tasks, 0) AS total_tasks,
      COALESCE(paid_tasks, 0) AS paid_tasks,
      COALESCE(verifying_tasks, 0) AS verifying_tasks,
      COALESCE(is_active, false) AND NOT COALESCE(is_permanently_banned, false) AS is_active,
      COALESCE(is_permanently_banned, false) AS is_permanently_banned,
      app_version
    FROM public.bots
    ORDER BY GREATEST(COALESCE(lifetime_earnings_usd, 0), COALESCE(earnings_usd, 0)) DESC, total_tasks DESC
    LIMIT 50
  ) b;

  v_update := public.public_get_update_info();

  RETURN jsonb_build_object(
    'ok', true,
    'available_count', v_avail_count,
    'codes', v_codes,
    'leaderboard', v_board,
    'update', v_update
  );
END;
$$;

-- Heartbeat v3 (remplace proprement l'ancienne signature 6 paramètres sans ambiguïté)
DROP FUNCTION IF EXISTS public.bot_heartbeat(text, integer, integer, integer, numeric, text);
CREATE OR REPLACE FUNCTION public.bot_heartbeat(
  p_bot_token text,
  p_follows integer DEFAULT 0,
  p_likes integer DEFAULT 0,
  p_total_tasks integer DEFAULT 0,
  p_earnings_usd numeric DEFAULT 0,
  p_app_version text DEFAULT '',
  p_today_earnings_usd numeric DEFAULT 0,
  p_last_30d_earnings_usd numeric DEFAULT 0,
  p_lifetime_earnings_usd numeric DEFAULT 0,
  p_verifying_tasks integer DEFAULT 0,
  p_paid_tasks integer DEFAULT 0,
  p_rejected_tasks integer DEFAULT 0,
  p_has_active_work boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_bot public.bots%ROWTYPE;
  v_maint public.app_settings%ROWTYPE;
  v_update jsonb;
  v_is_banned boolean := false;
  v_effective_active boolean := false;
  v_unread integer := 0;
  v_msg text := NULL;
  v_best_life numeric(12,4);
BEGIN
  PERFORM public._apply_inactivity_enforcement();
  v_update := public.public_get_update_info();
  SELECT * INTO v_maint FROM public.app_settings LIMIT 1;

  SELECT * INTO v_bot
  FROM public.bots
  WHERE bot_token = trim(coalesce(p_bot_token, ''))
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object(
      'ok', false,
      'code', 'NOT_FOUND',
      'message', 'Compte supprimé ou révoqué. Un nouveau code est requis.',
      'update', v_update
    );
  END IF;

  v_best_life := GREATEST(
    COALESCE(v_bot.lifetime_earnings_usd, 0),
    COALESCE(v_bot.earnings_usd, 0),
    GREATEST(COALESCE(p_earnings_usd, 0), 0),
    GREATEST(COALESCE(p_lifetime_earnings_usd, 0), 0)
  );

  UPDATE public.bots
  SET
    follows_done = GREATEST(COALESCE(follows_done, 0), GREATEST(COALESCE(p_follows, 0), 0)),
    likes_done = GREATEST(COALESCE(likes_done, 0), GREATEST(COALESCE(p_likes, 0), 0)),
    total_tasks = GREATEST(COALESCE(total_tasks, 0), GREATEST(COALESCE(p_total_tasks, 0), 0)),
    earnings_usd = v_best_life,
    lifetime_earnings_usd = v_best_life,
    today_earnings_usd = GREATEST(COALESCE(p_today_earnings_usd, 0), 0),
    last_30d_earnings_usd = GREATEST(COALESCE(p_last_30d_earnings_usd, 0), 0),
    verifying_tasks = GREATEST(COALESCE(p_verifying_tasks, 0), 0),
    paid_tasks = GREATEST(COALESCE(paid_tasks, 0), 0),
    rejected_tasks = GREATEST(COALESCE(rejected_tasks, 0), 0),
    app_version = CASE WHEN trim(coalesce(p_app_version, '')) <> '' THEN left(trim(p_app_version), 32) ELSE app_version END,
    last_seen_at = now(),
    last_active_at = CASE
      WHEN COALESCE(p_has_active_work, false)
        OR GREATEST(COALESCE(p_total_tasks, 0), 0) > COALESCE(total_tasks, 0)
        OR GREATEST(COALESCE(p_lifetime_earnings_usd, 0), 0) > COALESCE(lifetime_earnings_usd, 0)
      THEN now()
      ELSE last_active_at
    END
  WHERE id = v_bot.id
  RETURNING * INTO v_bot;

  v_is_banned := (v_bot.banned_until IS NOT NULL AND v_bot.banned_until > now());
  v_effective_active := COALESCE(v_bot.is_active, false)
    AND NOT COALESCE(v_bot.is_permanently_banned, false)
    AND NOT v_is_banned
    AND NOT COALESCE(v_maint.maintenance_active, false);

  SELECT count(*)::integer INTO v_unread
  FROM public.admin_notifications n
  WHERE (n.target_type = 'all' OR v_bot.id = ANY(n.target_bot_ids))
    AND n.created_at >= v_bot.created_at - interval '7 days'
    AND NOT EXISTS (
      SELECT 1 FROM public.bot_notification_reads r
      WHERE r.bot_id = v_bot.id AND r.notification_id = n.id
    );

  IF COALESCE(v_bot.is_permanently_banned, false) THEN
    v_msg := COALESCE(NULLIF(v_bot.ban_reason, ''), 'Ban définitif après inactivité prolongée. Un nouveau code est requis.');
  ELSIF v_is_banned THEN
    v_msg := COALESCE(NULLIF(v_bot.ban_reason, ''), 'Bot temporairement suspendu par l''administrateur.');
  ELSIF COALESCE(v_maint.maintenance_active, false) THEN
    v_msg := COALESCE(NULLIF(v_maint.maintenance_message, ''), 'Maintenance serveur en cours.');
  ELSIF NOT COALESCE(v_bot.is_active, false) THEN
    v_msg := 'Bot désactivé (admin ou inactivité ≥ 2 jours).';
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'pseudo', v_bot.pseudo,
    'bio', COALESCE(v_bot.bio, ''),
    'avatar_emoji', COALESCE(v_bot.avatar_emoji, '⚡'),
    'theme_id', COALESCE(v_bot.theme_id, 'cyan_daylight'),
    'display_style', COALESCE(v_bot.display_style, 'modern'),
    'is_active', v_effective_active,
    'is_banned', v_is_banned,
    'is_permanently_banned', COALESCE(v_bot.is_permanently_banned, false),
    'banned_until', v_bot.banned_until,
    'maintenance_active', COALESCE(v_maint.maintenance_active, false),
    'maintenance_message', COALESCE(v_maint.maintenance_message, ''),
    'unread_notifications', v_unread,
    'message', v_msg,
    'update', v_update
  );
END;
$$;

-- Publication de mise à jour obligatoire depuis le site admin (lien HTTPS obligatoire)
CREATE OR REPLACE FUNCTION public.admin_publish_update(
  p_session_token text,
  p_update_required boolean,
  p_version_name text,
  p_version_code integer,
  p_apk_size text DEFAULT '',
  p_changelog text DEFAULT '',
  p_download_url text DEFAULT '',
  p_force_update boolean DEFAULT true
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_url text := trim(coalesce(p_download_url, ''));
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  IF p_update_required AND v_url <> '' AND NOT (v_url ~* '^https://') THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Le lien de téléchargement doit commencer par https://');
  END IF;

  UPDATE public.app_settings
  SET
    update_required = COALESCE(p_update_required, false),
    latest_version_name = left(trim(coalesce(p_version_name, '1.0.5')), 32),
    latest_version_code = GREATEST(COALESCE(p_version_code, 105), 1),
    update_apk_size = left(trim(coalesce(p_apk_size, '')), 40),
    update_changelog = left(trim(coalesce(p_changelog, '')), 1500),
    update_download_url = left(v_url, 600),
    force_update = COALESCE(p_force_update, true),
    updated_at = now()
  WHERE id = 1;

  PERFORM public._log_security(
    'admin',
    'update_publisher',
    CASE WHEN p_update_required THEN 'UPDATE_PUBLISHED' ELSE 'UPDATE_DISABLED' END,
    format('v%s (code %s) • %s', trim(coalesce(p_version_name, '')), COALESCE(p_version_code, 0), left(trim(coalesce(p_apk_size, '')), 20))
  );

  RETURN jsonb_build_object('ok', true, 'update', public.public_get_update_info());
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- Nettoyage / balayage manuel d'inactivité depuis l'admin
CREATE OR REPLACE FUNCTION public.admin_run_inactivity_sweep(p_session_token text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_res jsonb;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);
  v_res := public._apply_inactivity_enforcement();
  RETURN jsonb_build_object('ok', true, 'result', v_res);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- Comparaison numérique sûre de versions semver (ex: 1.10.0 > 1.2.0)
CREATE OR REPLACE FUNCTION public._semver_lt(p_current text, p_target text)
RETURNS boolean
LANGUAGE plpgsql
IMMUTABLE
SET search_path = public, extensions
AS $$
DECLARE
  v_cur text[] := string_to_array(regexp_replace(split_part(coalesce(p_current, '0'), '-', 1), '[^0-9.]', '', 'g'), '.');
  v_tgt text[] := string_to_array(regexp_replace(split_part(coalesce(p_target, '0'), '-', 1), '[^0-9.]', '', 'g'), '.');
  v_len integer := GREATEST(coalesce(array_length(v_cur, 1), 0), coalesce(array_length(v_tgt, 1), 0));
  v_i integer;
  v_a integer;
  v_b integer;
BEGIN
  FOR v_i IN 1..v_len LOOP
    v_a := CASE WHEN v_i <= coalesce(array_length(v_cur, 1), 0) AND v_cur[v_i] ~ '^[0-9]+$' THEN v_cur[v_i]::int ELSE 0 END;
    v_b := CASE WHEN v_i <= coalesce(array_length(v_tgt, 1), 0) AND v_tgt[v_i] ~ '^[0-9]+$' THEN v_tgt[v_i]::int ELSE 0 END;
    IF v_a <> v_b THEN
      RETURN v_a < v_b;
    END IF;
  END LOOP;
  RETURN false;
END;
$$;

-- Suppression massive intelligente par critère (full contrôle admin)
CREATE OR REPLACE FUNCTION public.admin_delete_bots_by_criteria(
  p_session_token text,
  p_criteria text,
  p_version_lt text DEFAULT '',
  p_release_codes boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_crit text := lower(trim(coalesce(p_criteria, '')));
  v_codes text[];
  v_count integer := 0;
  v_ver_target text := regexp_replace(trim(coalesce(p_version_lt, '')), '[^0-9.]', '', 'g');
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  IF v_crit = 'disabled' THEN
    SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE is_active = false AND is_permanently_banned = false;
    DELETE FROM public.bots WHERE is_active = false AND is_permanently_banned = false;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF v_crit = 'banned' THEN
    SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE (banned_until IS NOT NULL AND banned_until > now()) OR is_permanently_banned = true;
    DELETE FROM public.bots WHERE (banned_until IS NOT NULL AND banned_until > now()) OR is_permanently_banned = true;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF v_crit = 'perm_banned' THEN
    SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE is_permanently_banned = true;
    DELETE FROM public.bots WHERE is_permanently_banned = true;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF v_crit = 'inactive_2d' THEN
    SELECT array_agg(activation_code) INTO v_codes FROM public.bots WHERE COALESCE(last_active_at, last_seen_at, created_at) <= now() - interval '2 days';
    DELETE FROM public.bots WHERE COALESCE(last_active_at, last_seen_at, created_at) <= now() - interval '2 days';
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF v_crit = 'older_version' THEN
    IF v_ver_target = '' THEN
      RETURN jsonb_build_object('ok', false, 'message', 'Précise la version limite (ex: 1.0.5).');
    END IF;
    SELECT array_agg(activation_code) INTO v_codes
    FROM public.bots
    WHERE public._semver_lt(app_version, v_ver_target);
    DELETE FROM public.bots
    WHERE public._semver_lt(app_version, v_ver_target);
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSIF v_crit = 'all' THEN
    SELECT array_agg(activation_code) INTO v_codes FROM public.bots;
    DELETE FROM public.bots;
    GET DIAGNOSTICS v_count = ROW_COUNT;
  ELSE
    RETURN jsonb_build_object('ok', false, 'message', 'Critère de suppression invalide.');
  END IF;

  IF v_codes IS NOT NULL THEN
    IF COALESCE(p_release_codes, false) THEN
      UPDATE public.activation_codes SET used = false, used_by_bot_id = NULL, used_at = NULL WHERE code = ANY(v_codes);
    ELSE
      UPDATE public.activation_codes SET used_by_bot_id = NULL WHERE code = ANY(v_codes);
    END IF;
  END IF;

  PERFORM public._log_security('admin', v_crit, 'BULK_DELETE_CRITERIA', format('%s bot(s) supprimé(s) • codes libérés: %s', v_count, COALESCE(p_release_codes, false)));
  RETURN jsonb_build_object('ok', true, 'deleted_count', v_count, 'criteria', v_crit);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

GRANT EXECUTE ON FUNCTION public.public_get_update_info() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.public_get_available_codes_and_leaderboard() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_heartbeat(text, integer, integer, integer, numeric, text, numeric, numeric, numeric, integer, integer, integer, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_publish_update(text, boolean, text, integer, text, text, text, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_run_inactivity_sweep(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_bots_by_criteria(text, text, text, boolean) TO anon, authenticated;

