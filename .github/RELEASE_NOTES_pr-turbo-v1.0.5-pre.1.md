### Nouveautés de cette pré-release

- **Mise à jour obligatoire in-app** : blocage automatique des anciennes versions jusqu'au téléchargement/installation HTTPS depuis l'application.
- **Multi-Compte isolé (N1–N4)** : identités de navigateurs distinctes (Chrome / Brave / Firefox / Edge), en-têtes de confidentialité (`Sec-GPC` / `DNT`), processus dédiés et empreinte de partition affichée.
- **Temps d'attente PR Social dynamique** : détection exacte des durées variables (ex. `20 min`, `1 h 20 min`, `HH:MM:SS`) même séparées du bandeau de limite horaire.
- **Inspection automatique « Mes tâches »** : relevé des compteurs (`En vérification`, `Payées`, `Rejetée`) et des gains **`DEPUIS LE DÉBUT`** pendant les pauses.
- **Likes Instagram automatiques** : détection du cœur + défilement automatique jusqu'au bouton et protection anti-unlike.
- **Thème « Noir et Blanc » & Veilleuse d'état** : nouveaux modes monochrome sombre/clair et indicateur lumineux vert/jaune/rouge en haut de l'écran.
- **Panel Admin & Portail Public** : publication de MAJ obligatoire, règle d'inactivité (2 j désactivé → 4 j ban définitif), nettoyage massif par critère, classement des gains réels et second site public exposant uniquement les codes disponibles (`used = false`).

### Déploiement rapide
1. Exécuter la section 17 de `supabase_schema.sql` dans Supabase (SQL Editor).
2. Copier `config.example.js` vers `config.js` dans `admin-panel/` et `public-portal/` avec l'URL Supabase et la clé publique `anon`.
3. Déployer les deux dossiers sur Netlify puis renseigner le lien HTTPS de l'APK dans le panel admin.
