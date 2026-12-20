---
lang: fr
documentclass: article
papersize: a4
fontsize: 9pt
geometry: margin=1.6cm
colorlinks: true
linkcolor: black
urlcolor: blue
pagestyle: empty
---

**ISIMA — TP Web Serveur (enseignant : Yannick Loiseau)**

# Plateforme de dons — résumé

**Binôme : Imrane MOUMAD et Ibrahim EL HAOURARI** · Dépôt : <https://github.com/Imrane-Mou/Done> · Version détaillée : `RAPPORT.pdf`

**Lancer** (JDK 21 seul requis, le wrapper `mvnw` télécharge Maven) : `./scripts/run.sh` (profil `dev`, base H2 et données de démonstration, puis <http://localhost:8080/>), `./scripts/test.sh` (tous les tests et la couverture, soit `./mvnw verify`), `./scripts/build.sh` (jar exécutable). Comptes de démonstration : `marie`, `paul`, `lucie`, `karim` (mot de passe `motdepasse`).

## 1. Architecture

Application **Spring Boot 3.5 / Java 21**, livrée en un jar unique (Tomcat embarqué), **sans état** : aucune session, l'authentification repose sur un jeton signé HMAC-SHA256 (en-tête `Bearer` ou cookie `HttpOnly`), si bien que plusieurs instances se répartissent derrière un reverse proxy (nginx, Docker Compose fournis) sans affinité. Quatre couches à dépendances descendantes : `web/` (un contrôleur par ressource, qui sert à la fois HTML et HAL), `service/` (règles métier, autorisations, transactions, événements et notifications), `depot/` (Spring Data JPA, une seule implémentation du filtrage), `domaine/` (entités et invariants). Une même URL sert plusieurs **représentations par négociation de contenu** : HTML (Thymeleaf, par défaut), `application/hal+json` (Spring HATEOAS), `application/prs.hal-forms+json` (affordances des écritures) et `application/problem+json` pour les erreurs (RFC 9457). Écritures **conditionnelles** (`ETag`, `If-Match` → `412`/`428`) et lectures cacheables (`If-None-Match` → `304`, `Cache-Control`). Base : H2 en développement et pour les tests, PostgreSQL 17 en production, schéma versionné par Flyway (V1 à V7). Interface en thème clair et sombre.

## 2. Modèle de données

Quinze entités JPA, dix-neuf tables. **Utilisateur** (pseudo, rôles `UTILISATEUR`/`ADMIN`, compte actif) publie des **Annonce**s (titre, description, état, mode de remise, zone, statut `BROUILLON`, `PUBLIEE`, `RESERVEE`, `DONNEE`, `RETIREE`, bénéficiaire de la réservation), classées dans une **Catégorie** hiérarchique, décrites par des **MotCle** et des **Photo** (octets en base, empreinte SHA-256), éventuellement regroupées en **Lot**. Un utilisateur a des **Favori**s, des **RechercheSauvegardee**s (critères persistés), des **Notification**s et des **Conversation**s (sur une annonce ou un lot) faites de **Message**s. S'y ajoutent les **Avis** sur un don effectué, les **Signalement**s traités par un administrateur et les **BlocageUtilisateur**. Les règles d'intégrité sont vérifiées par les services et, quand SQL le permet, par des contraintes de la base (V6, V7).

## 3. Ressources : URL, méthodes, représentations

Statuts, en-têtes et corps détaillés pour chaque ligne dans `RAPPORT.pdf`, § 3. **H** = HTML, **R** = HAL / HAL-FORMS (JSON).

| Ressource | Schéma d'URL | Méthodes | Repr. |
|:----------------|:----------------------------------------------|:-----------------------|:-------|
| Annonces | `/annonces`, `/annonces/{id}` | GET, POST ; GET, PUT, PATCH, DELETE | H, R |
| Mots-clés d'une annonce | `/annonces/{id}/mots-cles[/{libelle}]` | GET, PUT, DELETE | R |
| Photos | `/annonces/{id}/photos[/{photoId}]` | GET, POST ; GET, DELETE | R (liste), image |
| Lots | `/lots`, `/lots/{id}`, `/lots/{id}/annonces[/{annonceId}]` | GET, POST ; GET, PUT, PATCH, DELETE ; PUT, DELETE | H, R |
| Utilisateurs | `/utilisateurs` (inscription), `/utilisateurs/{pseudo}` | POST ; GET | H, R |
| Jetons (connexion) | `/jetons` | POST, DELETE | JSON |
| Profil et espace personnel | `/moi` | GET, PATCH | H, R |
| Favoris | `/moi/favoris[/{annonceId}]` | GET ; GET, PUT, DELETE | H, R |
| Recherches sauvegardées | `/moi/recherches[/{id}[/resultats]]` | GET, POST ; GET, PUT, PATCH, DELETE ; GET (303) | H, R |
| Notifications | `/moi/notifications[/{id}]` | GET, DELETE ; GET, PATCH, DELETE | H, R |
| Blocages | `/moi/blocages[/{pseudo}]` | GET ; GET, PUT, DELETE | H, R |
| Conversations, messages | `/conversations[/{id}[/messages]]` | GET, POST ; GET, PATCH ; GET, POST | H, R |
| Catégories | `/categories[/{id}]` | GET, POST (admin) ; GET, PUT (admin) | H, R |
| Avis | `/annonces/{id}/avis`, `/avis/{id}`, `/utilisateurs/{pseudo}/avis` | GET, POST ; GET ; GET | H, R |
| Signalements | `/annonces/{id}/signalements`, `/utilisateurs/{pseudo}/signalements`, `/signalements[/{id}]` | POST ; GET, PATCH (admin) | H, R |
| Référentiels et accueil | `/`, `/mots-cles`, `/zones`, `/documentation/{rel}` | GET | H, R |
| Supervision | `/actuator/health/**`, `/actuator/info`, `/actuator/metrics/**` (admin) | GET | JSON |

Dans un navigateur, les écritures sont des formulaires `POST` avec un champ `_method` (PUT, PATCH, DELETE) suivis d'une redirection `303` ; l'API accepte les mêmes écritures en JSON (`application/json`, `application/merge-patch+json`).

## 4. Démarche suivie

Développement **piloté par les tests** (rouge, puis vert) en 18 étapes : squelette, domaine et migrations, dépôts, sécurité, annonces HAL, requêtes conditionnelles, HTML, lots, favoris, recherches, notifications, messagerie, erreurs, hypermédia, tests fonctionnels, exploitation, documentation, rapport. Commits au format *conventional commits*, une branche par fonctionnalité fusionnée dans `main` (`merge --no-ff`), intégration continue GitHub Actions. Ajouts ensuite : photos, notifications par courriel, client en ligne de commande, limitation des tentatives de connexion, réservation pour un bénéficiaire, déploiement à deux instances derrière nginx et test de charge, nouvelle interface, puis un audit complet (sécurité, cache, intégrité des données), les catégories, la modération, les avis et les blocages. **735 tests** (unitaires, dépôts, tranches web, fonctionnels de bout en bout, et PostgreSQL 17 via Testcontainers lorsque Docker est présent), **94,6 % de couverture des lignes**, seuil de 80 % imposé par le build.

**Répartition.** *Imrane MOUMAD* : première ressource en TDD, intégration continue, notifications par courriel, client en ligne de commande, limitation des connexions, réservation, test de charge et réglage de nginx, refonte de l'interface. *Ibrahim EL HAOURARI* : architecture, domaine, migrations, sécurité sans état, API HAL / HAL-FORMS, cache et requêtes conditionnelles, interface HTML, photos, messagerie, tests fonctionnels, audit, catégories, modération, avis, blocages, tests PostgreSQL.
