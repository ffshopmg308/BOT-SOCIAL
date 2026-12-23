-- =====================================================================
-- PR-Turbo — Schéma Supabase sécurisé (Licences + Panel Admin)
-- À exécuter intégralement dans Supabase -> SQL Editor -> New Query
-- =====================================================================

-- 1. Extension cryptographique (Supabase place pgcrypto dans "extensions")
CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;

-- 2. Tables (verrouillées par RLS : aucun accès direct public)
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

-- Index utiles pour la rapidité du dashboard
CREATE INDEX IF NOT EXISTS idx_activation_codes_used_created ON public.activation_codes(used, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_bots_last_seen ON public.bots(last_seen_at DESC);
CREATE INDEX IF NOT EXISTS idx_admin_sessions_expires ON public.admin_sessions(expires_at);

-- 3. Sécurité maximale : RLS activé sans aucune politique publique
ALTER TABLE public.admin_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.activation_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.bots ENABLE ROW LEVEL SECURITY;

REVOKE ALL ON public.admin_users FROM anon, authenticated;
REVOKE ALL ON public.admin_sessions FROM anon, authenticated;
REVOKE ALL ON public.activation_codes FROM anon, authenticated;
REVOKE ALL ON public.bots FROM anon, authenticated;

-- 4. Compte administrateur initial (mot de passe haché bcrypt côté serveur)
INSERT INTO public.admin_users (username, password_hash)
VALUES ('Lucifer308', extensions.crypt('NowUSeeUs644.', extensions.gen_salt('bf', 10)))
ON CONFLICT (username)
DO UPDATE SET password_hash = EXCLUDED.password_hash;

-- 5. Fonctions utilitaires internes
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

-- 6. RPC Application Android : Activation d'un code à usage unique + pseudo unique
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

  SELECT * INTO v_code_row
  FROM public.activation_codes
  WHERE code = v_code
  FOR UPDATE;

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

  RETURN jsonb_build_object(
    'ok', true,
    'bot_token', v_bot_token,
    'pseudo', v_pseudo,
    'is_active', true
  );
END;
$$;

-- 7. RPC Application Android : Heartbeat léger (tâches, gains, statut actif/désactivé)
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

  UPDATE public.bots
  SET
    follows_done = GREATEST(follows_done, GREATEST(coalesce(p_follows, 0), 0)),
    likes_done = GREATEST(likes_done, GREATEST(coalesce(p_likes, 0), 0)),
    total_tasks = GREATEST(total_tasks, GREATEST(coalesce(p_total_tasks, 0), 0)),
    earnings_usd = GREATEST(earnings_usd, GREATEST(coalesce(p_earnings_usd, 0), 0)),
    app_version = CASE WHEN length(trim(coalesce(p_app_version, ''))) > 0 THEN left(trim(p_app_version), 40) ELSE app_version END,
    last_seen_at = now()
  WHERE id = v_bot.id;

  RETURN jsonb_build_object(
    'ok', true,
    'pseudo', v_bot.pseudo,
    'is_active', v_bot.is_active,
    'message', CASE WHEN v_bot.is_active THEN '' ELSE 'Ce bot a été désactivé par l''administrateur.' END
  );
END;
$$;

-- 8. RPC Panel Admin : Connexion sécurisée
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
BEGIN
  SELECT * INTO v_admin
  FROM public.admin_users
  WHERE lower(username) = lower(trim(coalesce(p_username, '')));

  IF NOT FOUND OR v_admin.password_hash <> extensions.crypt(coalesce(p_password, ''), v_admin.password_hash) THEN
    PERFORM pg_sleep(0.35);
    RETURN jsonb_build_object('ok', false, 'message', 'Identifiants incorrects.');
  END IF;

  DELETE FROM public.admin_sessions WHERE expires_at < now();

  v_token := encode(extensions.gen_random_bytes(32), 'hex');
  INSERT INTO public.admin_sessions (token, admin_id, expires_at)
  VALUES (v_token, v_admin.id, v_expires);

  RETURN jsonb_build_object(
    'ok', true,
    'session_token', v_token,
    'username', v_admin.username,
    'expires_at', v_expires
  );
END;
$$;

-- 9. RPC Panel Admin : Déconnexion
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

-- 10. RPC Panel Admin : Tableau de bord complet (bots + codes + totaux)
CREATE OR REPLACE FUNCTION public.admin_get_dashboard(
  p_session_token text,
  p_code_filter text DEFAULT 'all',
  p_code_search text DEFAULT '',
  p_code_limit integer DEFAULT 500
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, extensions
AS $$
DECLARE
  v_admin_id uuid;
  v_limit integer := LEAST(GREATEST(coalesce(p_code_limit, 500), 1), 2000);
  v_search text := upper(regexp_replace(coalesce(p_code_search, ''), '[^A-Za-z0-9]', '', 'g'));
  v_stats jsonb;
  v_bots jsonb;
  v_codes jsonb;
BEGIN
  v_admin_id := public._require_admin_session(p_session_token);

  SELECT jsonb_build_object(
    'total_bots', count(*)::int,
    'active_bots', count(*) FILTER (WHERE is_active)::int,
    'online_bots', count(*) FILTER (WHERE is_active AND last_seen_at >= now() - interval '5 minutes')::int,
    'disabled_bots', count(*) FILTER (WHERE NOT is_active)::int,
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
      id,
      pseudo,
      activation_code,
      is_active,
      follows_done,
      likes_done,
      total_tasks,
      earnings_usd,
      app_version,
      last_seen_at,
      created_at,
      (is_active AND last_seen_at >= now() - interval '5 minutes') AS is_online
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
    )
    AND (v_search = '' OR ac.code LIKE '%' || v_search || '%')
    ORDER BY ac.created_at DESC
    LIMIT v_limit
  ) c;

  RETURN jsonb_build_object(
    'ok', true,
    'stats', v_stats,
    'bots', v_bots,
    'codes', v_codes
  );
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée. Reconnecte-toi.');
END;
$$;

-- 11. RPC Panel Admin : Génération illimitée de codes (appelée en lots côté site web)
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

  -- Pour éviter un timeout HTTP sur un lot géant, le site envoie des lots de 2000 (sans limite totale !)
  IF v_target > 5000 THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Lot unitaire max : 5000 (le panel découpe automatiquement les demandes illimitées).');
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

  RETURN jsonb_build_object(
    'ok', true,
    'generated_count', v_inserted,
    'codes', to_jsonb(v_created)
  );
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session expirée ou erreur génération.');
END;
$$;

-- 12. RPC Panel Admin : Création d'un code personnalisé unique de 12 caractères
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

-- 13. RPC Panel Admin : Activer / Désactiver / Réactiver un bot à distance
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
  SET is_active = coalesce(p_is_active, false)
  WHERE id = p_bot_id
  RETURNING pseudo INTO v_pseudo;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Bot introuvable.');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'pseudo', v_pseudo,
    'is_active', coalesce(p_is_active, false)
  );
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- 14. RPC Panel Admin : Supprimer un code inutilisé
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

  DELETE FROM public.activation_codes
  WHERE code = v_code AND used = false;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'message', 'Code introuvable ou déjà utilisé.');
  END IF;

  RETURN jsonb_build_object('ok', true, 'code', v_code);
EXCEPTION WHEN OTHERS THEN
  RETURN jsonb_build_object('ok', false, 'code', 'SESSION_EXPIRED', 'message', 'Session admin expirée.');
END;
$$;

-- 15. Permissions d'exécution explicites sur les RPC uniquement
GRANT EXECUTE ON FUNCTION public.activate_bot_code(text, text, text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.bot_heartbeat(text, integer, integer, integer, numeric, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_login(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_logout(text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_get_dashboard(text, text, text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_generate_codes(text, integer) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_create_custom_code(text, text) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_toggle_bot(text, uuid, boolean) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_delete_unused_code(text, text) TO anon, authenticated;
