# Guide complet : Supabase + Netlify + Application PR-Turbo

Ce guide explique pas à pas comment activer :
- Les **codes d'activation à usage unique** (12 lettres et chiffres).
- Le **pseudo unique** choisi par chaque utilisateur lors de l'activation.
- Le **panel admin en ligne** (hébergé sur Netlify, hors de l'application).
- La **génération illimitée** de codes (1 000, 5 000 ou n'importe quelle quantité) + la création de **codes personnalisés**.
- Le suivi en direct des **bots actifs, tâches faites, gains** et la **désactivation / réactivation à distance**.

---

## Étape 1 — Configurer la base de données Supabase

1. Crée un projet gratuit sur [https://supabase.com](https://supabase.com).
2. Une fois le projet prêt, ouvre **SQL Editor** dans le menu de gauche, puis clique sur **New Query**.
3. Ouvre le fichier `admin-panel/supabase_schema.sql`, copie **tout** son contenu et colle-le dans l'éditeur SQL.
4. Clique sur **Run**. Tu dois voir un message `Success`.
   - Toutes les tables (`admin_users`, `admin_sessions`, `activation_codes`, `bots`) sont créées et **verrouillées** contre les accès directs publics.
   - Ton compte admin est initialisé avec le mot de passe **haché** côté serveur (jamais en clair dans le code).
5. Va dans **Project Settings → API** et note deux valeurs :
   - **Project URL** (ex. `https://abcdefghijkl.supabase.co`)
   - **anon public key** (clé publique commençant par `eyJ...`)
   - ⚠️ **Ne partage jamais et n'utilise jamais la clé `service_role`.**

---

## Étape 2 — Déployer le panel admin sur Netlify

1. Ouvre le fichier `admin-panel/config.js`.
2. Remplace `TON-PROJET` et `TA_CLE_ANON_PUBLIQUE_SUPABASE` par tes vraies valeurs Supabase (`Project URL` et clé `anon public`).
3. Va sur [https://app.netlify.com](https://app.netlify.com).
4. **Option la plus simple (Glisser-déposer)** :
   - Clique sur **Add new site → Deploy manually**.
   - Glisse uniquement le dossier `admin-panel` dans la zone prévue.
   - Ton site est en ligne en quelques secondes avec HTTPS automatique.
5. **Option GitHub (recommandée pour les mises à jour)** :
   - Pousse ton projet sur GitHub.
   - Dans Netlify : **Add new site → Import an existing project → GitHub**.
   - Règle **Base directory** sur `admin-panel` et **Publish directory** sur `.` (un point).
   - Clique sur **Deploy site**.

---

## Étape 3 — Connecter l'application Android PR-Turbo

1. Ouvre le panneau **Secrets** dans AI Studio (ou crée un fichier `.env` à la racine du projet si tu compiles en local).
2. Ajoute exactement ces deux variables :
   - `SUPABASE_URL` = ton `Project URL` Supabase
   - `SUPABASE_ANON_KEY` = ta clé `anon public` Supabase
3. Pousse ton projet sur GitHub pour générer le nouvel APK (les anciennes versions sans ces variables restent en mode aperçu local).
4. Une fois l'APK installé avec ces deux variables, l'application exige automatiquement :
   - Un **code d'activation à 12 caractères** non utilisé.
   - Un **pseudo unique** choisi par l'utilisateur.
   - Une **connexion Internet** pour vérifier le statut du bot (les heartbeats sont très légers : quelques centaines d'octets).

---

## Étape 4 — Utiliser le panel admin (et mettre à jour la base)

- **Mise à jour sans perte de données** : si ta base Supabase existait déjà, colle à nouveau tout le contenu de `admin-panel/supabase_schema.sql` dans **Supabase → SQL Editor → Run** pour activer les banns temporaires, la suppression de bots, les notes privées et les nouveaux filtres sans effacer tes bots ni tes codes existants.
- Connecte-toi avec les identifiants administrateur définis dans `supabase_schema.sql`.
- **Génération illimitée** : choisis `10`, `100`, `500`, `1 000`, `5 000` ou tape **n'importe quel nombre**. Le site découpe automatiquement en lots de 2 000 et permet de copier ou exporter en **TXT / CSV**.
- **Filtres avancés** : filtre les bots par statut (`En cours de travail`, `Actif hors ligne`, `Désactivé`, `Banni temporairement`), version, gains/activité, recherche (pseudo, code, appareil, note) et tri ; filtre les codes par état (`Disponibles`, `Utilisés`, `Personnalisés`, `Auto-générés`) ou recherche par pseudo/code.
- **Contrôle global, groupé et individuel** :
  - **Tout désactiver / Tout réactiver / Tout débannir & réactiver** en un clic, ou sélectionne plusieurs bots via les cases à cocher pour agir en lot.
  - **Bannissement temporaire** (15 min à 30 jours ou durée personnalisée + motif) avec retour automatique à la normale à expiration, ou bouton **Normal** pour rétablir immédiatement.
  - **Suppression définitive** d'un bot avec choix de **libérer** ou non son code d'activation.

---

## Changer le mot de passe admin plus tard

Dans **Supabase → SQL Editor**, exécute simplement :

```sql
UPDATE public.admin_users
SET password_hash = extensions.crypt('NOUVEAU_MOT_DE_PASSE_FORT', extensions.gen_salt('bf', 10))
WHERE username = 'Lucifer308';
```

Toutes les sessions précédentes expirent automatiquement sous 24h (ou immédiatement avec `DELETE FROM public.admin_sessions;`).
