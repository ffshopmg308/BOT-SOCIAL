## PR BOT v0.1.4 — Release Officielle APK

Version officielle **v0.1.4** de l'application Android **PR BOT** (avertissement et badge **VERSION BÊTA** désactivés).

### Nouveautés & Fonctionnalités issues des Bêtas (`b1`–`b4` + `0.1.4`)
- **Mode Officiel sans avertissement Bêta** : l'écran et le badge `VERSION BÊTA` sont désactivés par défaut sur cette version stable `0.1.4`.
- **Instagram Lite & Web complets (Abonnements + J'aime)** :
  - Détection complète des boutons `S'abonner`, `Suivre`, `Follow` (y compris pleine largeur ou repositionnés après une longue bio) et confirmation sur `Abonné(e)`, `Suivi(e)`, `Followed`, `Following`.
  - Prise en charge des tâches **J'aime sur Instagram** : double-tap natif conservé sur Instagram Lite, et défilement + clic précis sur le cœur (rouge confirmé) dans la version Web.
- **Reprise automatique & Modales de tâches en cours** :
  - Priorité au bandeau `Tâche en cours → Continuer` en haut de `pr.social/tasks` (y compris lorsqu'une seule ligne OCR regroupe le texte), réinitialisation propre et réouverture du lien `www.instagram.com`.
  - Détection de la modale `Vous avez une autre tâche en cours → Ouvrir l'autre tâche` pour rouvrir la tâche active et vérifier/exécuter sur Instagram au lieu de cliquer ailleurs.
- **Filtrage strict Instagram uniquement (Abonnement & J'aime)** :
  - Ignore automatiquement les tâches non-Instagram ou non supportées (GitHub Follow / Étoile sur GitHub, TikTok, YouTube, commentaires Instagram, etc.), aussi bien dans la liste que dans les modales ouvertes.
- **Retour navigateur Web fluide (Brave / Chrome)** :
  - Fermeture directe de l'onglet enfant Instagram Web sans boucle « Retour sur le navigateur ↔ Stabilisation », tout en conservant intact le retour Récents/Back du mode Instagram Lite.
- **Puissance, Boost Détection & OSD temps réel** :
  - Réglage **Puissance (10 % – 100 %)**, option dédiée **Boost détection (+20 %)** et panneau flottant **OSD** temps réel (gains, vérifiées, boucle, taux, latence et journal).
- **Multi-Bot Web (Expérimental)** *(onglet séparé)* :
  - Nouvelle fenêtre dédiée **Multi-Bot** permettant de choisir le nombre de bots (`2` à `6`), définir/redimensionner pas-à-pas la zone écran de chaque bot et exécuter plusieurs fenêtres navigateur 100 % Web en parallèle sans altérer le mode normal de PR BOT.
