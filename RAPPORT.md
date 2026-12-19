---
lang: fr
documentclass: article
papersize: a4
fontsize: 10pt
geometry: margin=2.2cm
mainfont: STIXGeneral
sansfont: Helvetica Neue
monofont: Menlo
monofontoptions: Scale=0.82
toc-title: Sommaire
colorlinks: true
linkcolor: black
urlcolor: blue
---

<!--
Production du PDF (TikZ à la place des schémas Mermaid, rendus tels quels par GitLab) :

  pandoc RAPPORT.md -o RAPPORT.pdf --toc --number-sections \
         -V geometry:margin=2.2cm -V lang=fr --pdf-engine=xelatex \
         -H docs/rapport/en-tete.tex -B docs/rapport/page-de-garde.tex \
         --lua-filter docs/rapport/filtre-pdf.lua
-->

# Architecture du système

La plateforme est une application **Spring Boot 3.5** (Java 21) livrée sous forme
d'un **jar exécutable unique** qui embarque Tomcat : `java -jar plateforme-dons.jar`
suffit, sans serveur d'application ni base de données à installer. Le même binaire
sert en développement et en production ; seul le profil (`dev`, `test`, `prod`) et
des variables d'environnement changent.

```mermaid
%% tikz: docs/rapport/diagrammes/architecture.tex | Architecture en couches et chemin d'une requête | 0.72
flowchart TB
  C["Clients : navigateur (HTML) · SPA, mobile, CLI (HAL, HAL-FORMS, JSON)"] --> P["Reverse proxy nginx : TLS, X-Forwarded-*, répartition sans affinité"]
  P --> F["Filtres : FiltreMandataire · FiltreVary · FiltreIfMatchFormulaire · _method<br/>Sécurité sans état : FiltreJeton (Bearer / cookie), CSRF par cookie"]
  F --> W["web/ : un contrôleur par ressource (HTML + HAL), assembleurs, Conditionnel, GestionnaireErreurs"]
  W --> S["service/ : règles métier, autorisations, transactions, événements, notifications (fil dédié)"]
  S --> D["depot/ : Spring Data JPA, SpecificationsAnnonce"]
  D --> M["domaine/ : entités, invariants"]
  M --> B[("H2 en mémoire (dev, tests) · PostgreSQL 17 (prod)")]
```

| Besoin | Choix | Justification |
|:---------------|:--------------------------|:----------------------------------------------|
| Application autonome | jar Spring Boot, Tomcat embarqué | un seul artefact, démarrage par `java -jar` |
| BDD en développement | H2 en mémoire, `MODE=PostgreSQL` | aucune installation, base neuve à chaque démarrage |
| BDD en production | PostgreSQL (`BDD_URL`, pool HikariCP) | même SQL Flyway, bascule par configuration seule |
| Schéma | Flyway, `ddl-auto: none` partout | schéma versionné, identique en dev et en prod |
| Interface HTML | Thymeleaf, aucun JavaScript requis | rendu serveur, formulaires standard |
| Clients programmatiques | Spring HATEOAS : HAL et HAL-FORMS | hypermédia normalisé sur les mêmes URL |
| Sécurité | Spring Security, jeton HMAC-SHA256 | sans session : répartition de charge triviale |
| Supervision | Actuator (`health`, `info`, `metrics` réservé au rôle `ADMIN`), journaux JSON (ECS) en production | sondes *liveness* / *readiness* pour le répartiteur ; métriques et journaux lisibles par un collecteur |

Le code est découpé en quatre couches à **dépendances strictement descendantes**
(paquetage racine `fr.isima.web.dons`) :

- `domaine/` : entités JPA, énumérations, invariants (cycle de vie d'une annonce,
  cohérence d'un lot, exclusivité annonce/lot d'une conversation) ;
- `depot/` : dépôts Spring Data, `SpecificationsAnnonce` (seule implémentation du
  filtrage), projections légères (`VersionAnnonce`, `VersionPhoto`) ;
- `service/` : transactions (`readOnly` par défaut), autorisations métier, événements
  (`AnnoncePubliee`, `MessageEnvoye`, `AnnonceReservee`) et notifications, produites après
  validation par un fil dédié (§5) ;
- `web/` : un sous-paquetage par ressource (`annonce`, `lot`, `moi`, `messagerie`,
  `utilisateur`, `jeton`, `reference`) et `support/` (validateurs HTTP, négociation,
  erreurs). S'y ajoutent `securite/` et `config/`.

Trois règles transverses : **aucune entité n'est sérialisée** (DTO `record` pour le
JSON, classes de formulaire pour Thymeleaf) ; `open-in-view: false`, donc tout est
chargé dans le service et la connexion est rendue au plus tôt ; **un seul contrôleur
par ressource** sert ses représentations HTML et HAL.

# Modèle de données

```mermaid
%% tikz: docs/rapport/diagrammes/donnees.tex | Modèle de données et cardinalités | 1
erDiagram
  UTILISATEUR ||--o{ ANNONCE : publie
  UTILISATEUR |o--o{ ANNONCE : "bénéficie de"
  UTILISATEUR ||--o{ LOT : constitue
  LOT |o--o{ ANNONCE : regroupe
  ANNONCE }o--o{ MOT_CLE : "0..10 mots-clés"
  ANNONCE ||--o{ PHOTO : "0..6 photos"
  UTILISATEUR ||--o{ FAVORI : marque
  ANNONCE ||--o{ FAVORI : "mise en favori"
  UTILISATEUR ||--o{ RECHERCHE_SAUVEGARDEE : enregistre
  RECHERCHE_SAUVEGARDEE |o--o{ NOTIFICATION : déclenche
  UTILISATEUR ||--o{ NOTIFICATION : reçoit
  ANNONCE |o--o{ CONVERSATION : "porte sur"
  LOT |o--o{ CONVERSATION : "porte sur"
  CONVERSATION ||--o{ MESSAGE : contient
```

| Entité | Contenu | Contraintes notables |
|:---------------|:------------------------------------------|:------------------------------------------|
| `Utilisateur` | pseudo, email, hash BCrypt, zone par défaut, `notificationsActivees`, `versionCompte` | pseudo et email uniques ; le hash n'est jamais exposé |
| `Annonce` | titre, description, état, statut, mode de remise, zone (`@Embeddable`), dates, donneur, lot, bénéficiaire d'une réservation | 0 à 10 mots-clés ; index sur statut/date, zone, état, donneur, bénéficiaire |
| `Lot` | titre, description, statut, donneur | toutes ses annonces ont le même donneur |
| `MotCle` | libellé normalisé (minuscules, sans accent, `-`) | unique ; `MotCle.normaliser` utilisée partout |
| `Photo` | format (JPEG, PNG, WebP), taille, date d'ajout ; octets dans `ContenuPhoto` (table `photo_contenu`) | 6 par annonce, 2 Mo ; immuable ; supprimée avec ses octets (`ON DELETE CASCADE`) |
| `Favori` | clé composite (utilisateur, annonce), date d'ajout | la clé primaire rend le `PUT` idempotent |
| `RechercheSauvegardee` | nom, `CritereRecherche` embarqué, `notificationsActivees` | unique par (propriétaire, nom) |
| `Notification` | destinataire, type, annonce / recherche / conversation, lue | unique (destinataire, recherche, annonce) |
| `Conversation` | annonce **ou** lot, initiateur, destinataire | `CHECK` : exactement un des deux ; unique par (sujet, initiateur) |
| `Message` | conversation, auteur, contenu, date, lu | contenu de 1 à 2000 caractères |

**Invariants métier**, tous testés :

- **Cycle de vie d'une annonce** : seules les transitions `BROUILLON→PUBLIEE`,
  `PUBLIEE→RESERVEE`, `RESERVEE→DONNEE|PUBLIEE` et `*→RETIREE` sont permises, sinon
  `409` (`TransitionInterditeException`). La première publication fixe
  `datePublication` et publie l'événement qui déclenche les notifications.
- **Lot** : rattacher l'annonce d'un autre donneur donne `422`. Le statut du lot se
  propage à ses annonces (un lot réservé réserve toutes ses annonces). Retirer un
  lot (`DELETE`, comme pour une annonce) libère ses annonces ; les conversations à
  son sujet sont conservées, et la base refuse de supprimer un lot qui en a.
- **Conversation** : la contrainte d'unicité rend `POST /conversations` idempotent
  (`303 See Other` vers la conversation existante).
- **Notifications** : la contrainte d'unicité empêche tout doublon, même si la
  tâche de rattrapage repasse sur une annonce déjà notifiée.
- **Photos** : la collection est *possédée* par l'annonce (association
  unidirectionnelle) ; ajouter ou retirer une photo incrémente donc `@Version` de
  l'annonce, et son ETag change. Une septième photo donne `422`. Les octets sont
  dans une table à part : lister les annonces ne lit jamais les images.
- **Jetons** : `versionCompte` est incrémentée au changement de mot de passe, ce
  qui révoque tous les jetons déjà émis sans aucune liste noire côté serveur.

Les entités héritent d'`EntiteBase`, qui porte l'identifiant généré et `@Version`, sauf
`Favori` (clé composite) et `ContenuPhoto` (clé de sa photo). Cette version sert au
verrouillage optimiste et à la dérivation des ETag (§4).

**Migrations.** Le schéma vient exclusivement de Flyway (`ddl-auto: none` dans tous
les profils) :

- `V1__schema.sql` : tout le schéma en SQL portable (`GENERATED BY DEFAULT AS
  IDENTITY`, `TIMESTAMP(6)`) avec contraintes et index nommés ;
- `V2__donnees_reference.sql` : 33 mots-clés ;
- `V3__photos.sql` : tables `photo` et `photo_contenu` (`BYTEA`, type natif de
  PostgreSQL, alias de `BINARY VARYING` pour H2) ;
- `V4__reservation.sql` : bénéficiaire d'une réservation (`reservataire_id`, remis à
  `NULL` si son compte disparaît) et type de notification `ANNONCE_RESERVEE` ;
- `V5__conversations_des_lots_conservees.sql` : la suppression en cascade des
  conversations d'un lot est remplacée par une clé étrangère simple ;
- `db/migration-dev/V900__…` : jeu de démonstration (4 utilisateurs, 28 annonces,
  2 lots, recherches, conversation), et `V901__…` : 27 photos libres de Wikimedia
  Commons (crédits dans `db/demo-photos/CREDITS.md`), lues par la fonction
  `FILE_READ` de H2. Ces deux migrations ne sont chargées qu'en profil `dev`.

H2 tourne en `MODE=PostgreSQL` pour que le même SQL passe des deux côtés.
`CorrespondanceSchemaTest` démarre Hibernate en `ddl-auto=validate` sur le schéma
Flyway, ce qui détecte toute divergence entre le mapping et le SQL. `PostgresqlTest`
vérifie l'autre côté sur un vrai PostgreSQL 17, l'image de production, démarré par
Testcontainers : les cinq migrations, le mapping (`ddl-auto=validate`), le parcours
complet et la recherche (casse et accents ignorés, `%` et `_` cherchés tels quels).
L'index plein texte GIN de PostgreSQL est prévu, commenté dans `V1`.

## Diagramme de classes (UML)

Les deux diagrammes suivants décrivent le paquetage `domaine/` tel qu'il est codé : sens de navigation des associations JPA (flèche du côté
de la classe désignée), composition des photos, dont le cycle de vie suit l'annonce
(`orphanRemoval`), et méthodes qui portent les invariants (soulignées si elles sont
statiques ; `(…)` abrège leurs paramètres). Seuls les attributs principaux figurent, et
les références qui croiseraient d'autres traits sont notées en attribut
(`auteur : Utilisateur`).

```mermaid
%% tikz: docs/rapport/diagrammes/classes.tex | Diagramme de classes du domaine (UML) | 1
classDiagram
  class EntiteBase {
    <<abstract>>
    id : Long
    version : Long
  }
  note for EntiteBase "Superclasse de toutes les entités, sauf Favori et ContenuPhoto"
  class Utilisateur {
    pseudo : String
    email : String
    motDePasseHash : String
    nomAffichage : String
    zoneDefaut : Zone
    notificationsActivees : boolean
    versionCompte : int
    roles : Set~Role~
    changerMotDePasse(String)
    modifierProfil(…)
    ajouterRole(Role)
    normaliserEmail(String)$
  }
  class Annonce {
    titre : String
    description : String
    etat : Etat
    statut : StatutAnnonce
    modeRemise : ModeRemise
    zone : Zone
    datePublication : Instant
    changerStatut(…) boolean
    reserverPour(…)
    remplacerMotsCles(…)
    ajouterPhoto(…) Photo
    retirerPhoto(Long)
    estConsultablePar(Long) boolean
  }
  class Lot {
    titre : String
    description : String
    statut : StatutLot
    rattacher(Annonce)
    detacher(Annonce)
    changerStatut(…)
    estConsultablePar(Long) boolean
  }
  class MotCle {
    libelle : String
    normaliser(String)$
  }
  class Photo {
    format : FormatPhoto
    taille : int
    dateAjout : Instant
  }
  class ContenuPhoto {
    photoId : Long
    octets : byte[]
  }
  class Favori {
    id : FavoriId
    dateAjout : Instant
  }
  class RechercheSauvegardee {
    nom : String
    criteres : CritereRecherche
    notificationsActivees : boolean
    derniereVerification : Instant
    activerNotifications(boolean)
    marquerVerifiee(Instant)
    peutNotifierPour(Long) boolean
  }
  class Notification {
    type : TypeNotification
    lue : boolean
    dateCreation : Instant
    annonce : Annonce [0..1]
    conversation : Conversation [0..1]
    nouvelleAnnonce(…)$
    nouveauMessage(…)$
    annonceReservee(…)$
    marquerLue()
  }
  class Conversation {
    initiateur : Utilisateur
    destinataire : Utilisateur
    dateCreation : Instant
    dernierMessageLe : Instant
    surAnnonce(…)$
    surLot(…)$
    aPourParticipant(Long) boolean
    noterMessage(Instant)
  }
  note for Conversation "annonce xor lot (contrainte CHECK en base)"
  class Message {
    auteur : Utilisateur
    contenu : String
    dateEnvoi : Instant
    lu : boolean
    marquerLu()
  }
  RechercheSauvegardee "*" --> "1" Utilisateur : proprietaire
  Notification "*" --> "1" Utilisateur : destinataire
  Notification "*" --> "0..1" RechercheSauvegardee : recherche
  Favori "*" --> "1" Utilisateur : utilisateur
  Favori "*" --> "1" Annonce : annonce
  Annonce "*" --> "1" Utilisateur : donneur
  Annonce "*" --> "0..1" Utilisateur : reservataire
  Lot "0..1" -- "*" Annonce : lot, annonces
  Lot "*" --> "1" Utilisateur : donneur
  Annonce "*" --> "0..10" MotCle : motsCles
  Annonce "1" *-- "0..6" Photo : photos
  ContenuPhoto ..> Photo : photoId = id
  Conversation "*" --> "0..1" Annonce : annonce
  Conversation "*" --> "0..1" Lot : lot
  Message "*" --> "1" Conversation : conversation
```

```mermaid
%% tikz: docs/rapport/diagrammes/types.tex | Types valeur (embarqués) et énumérations du domaine (UML) | 0.9
classDiagram
  class CritereRecherche {
    <<dataType>>
    texte : String
    codePostal : String
    departement : String
    etats : Set~Etat~
    modeRemise : ModeRemise
    motsCles : Set~String~
    uniquementEnLot : Boolean
    copie() CritereRecherche
    estVide() boolean
  }
  class Zone {
    <<dataType>>
    codePostal : String
    ville : String
    departement : String
    deriverDepartement(String)$
  }
  class FavoriId {
    <<dataType>>
    utilisateurId : Long
    annonceId : Long
  }
  class Etat {
    <<enumeration>>
    NEUF
    TRES_BON_ETAT
    BON_ETAT
    USAGE
    A_REPARER
  }
  class StatutAnnonce {
    <<enumeration>>
    BROUILLON
    PUBLIEE
    RESERVEE
    DONNEE
    RETIREE
  }
  class StatutLot {
    <<enumeration>>
    OUVERT
    RESERVE
    DONNE
    RETIRE
  }
  class FormatPhoto {
    <<enumeration>>
    JPEG
    PNG
    WEBP
  }
  class TypeNotification {
    <<enumeration>>
    NOUVELLE_ANNONCE_RECHERCHE
    NOUVEAU_MESSAGE
    ANNONCE_RESERVEE
  }
  class ModeRemise {
    <<enumeration>>
    MAIN_PROPRE
    ENVOI
    MAIN_PROPRE_OU_ENVOI
  }
  class Role {
    <<enumeration>>
    UTILISATEUR
    ADMIN
  }
```

# Conception REST

Une ressource a **une seule URL**, quelle que soit sa représentation. Les
identifiants sont numériques et opaques ; les utilisateurs sont adressés par leur
pseudo. Les erreurs sont en `application/problem+json`, ou en page HTML pour un
navigateur.

**Annonces**

| URL | Méthode | Repr. | Rôle | Statuts |
|:-----------------------------|:-------------|:-------------|:-----------------------|:-----------------|
| `/annonces` | GET | HTML, HAL | recherche, filtres, pagination, tri | 200, 304, 400 |
| `/annonces` | POST | HAL ← JSON / form | créer (brouillon ou publiée) | 201 + Location, 400, 401, 422 |
| `/annonces/{id}` | GET | HTML, HAL | détail | 200, 304, 404 |
| `/annonces/{id}` | PUT | HAL ← JSON | remplacer | 200, 400, 403, 404, 409, 412, 428 |
| `/annonces/{id}` | PATCH | HAL ← merge-patch | modifier partiellement, dont le statut | 200, 403, 409, 412, 428 |
| `/annonces/{id}` | DELETE | — | retirer | 204, 403, 404, 412, 428 |
| `/annonces/{id}/mots-cles` | GET | HAL | mots-clés de l'annonce | 200, 304 |
| `/annonces/{id}/mots-cles` | PUT | HAL | remplacer l'ensemble | 200, 403, 412, 422, 428 |
| `/annonces/{id}/mots-cles/{libelle}` | PUT, DELETE | — | ajouter (idempotent) ou retirer | 204, 403 |
| `/annonces/{id}/photos` | GET | HAL | métadonnées des photos | 200, 304, 404 |
| `/annonces/{id}/photos` | POST | HAL ← image / multipart | ajouter une photo | 201 + Location, 403, 412, 413, 415, 422 |
| `/annonces/{id}/photos/{photoId}` | GET | image | la photo elle-même | 200, 304, 404, 406 |
| `/annonces/{id}/photos/{photoId}` | DELETE | — | retirer (idempotent) | 204, 403 |
| `/annonces/nouvelle`, `/annonces/{id}/editer` | GET | HTML | formulaires (affordances HTML) | 200, 401, 403 |

Les paramètres de `GET /annonces` (`texte`, `codePostal`, `departement`, `etats`,
`modeRemise`, `motsCles`, `uniquementEnLot`, `donneur`, `page`, `size` au plus 100, `tri`)
sont liés sur `CritereRecherche`, le même objet que celui qu'une recherche
sauvegardée persiste. Seules les annonces `PUBLIEE` ou `RESERVEE` sont publiques.

Une photo est une **ressource à part entière**, dont la seule représentation est
l'image. L'API l'envoie en corps brut (`Content-Type: image/jpeg`), le formulaire
HTML en `multipart/form-data`, vers la même URL. Le format est reconnu à la
signature des octets, pas au type déclaré : un texte renommé en `.jpg` donne `415`.
Ajouter une photo ne peut écraser aucune donnée, `If-Match` y est donc facultatif
(vérifié s'il est présent). Une photo est immuable : la remplacer, c'est en retirer
une et en ajouter une autre, sous une nouvelle URL.

**Lots**

| URL | Méthode | Repr. | Rôle | Statuts |
|:-----------------------------|:-------------|:-------------|:-----------------------|:-----------------|
| `/lots` | GET | HTML, HAL | lister (`?donneur=`) | 200, 304 |
| `/lots` | POST | HAL ← JSON / form | créer | 201, 401, 422 |
| `/lots/{id}` | GET | HTML, HAL | détail et annonces incluses | 200, 304, 404 |
| `/lots/{id}` | PUT, PATCH | HAL | modifier | 200, 403, 412, 428 |
| `/lots/{id}` | DELETE | — | retirer (annonces libérées, conversations conservées) | 204, 403, 412, 428 |
| `/lots/{id}/annonces` | GET | HAL | sous-collection | 200, 304 |
| `/lots/{id}/annonces/{annonceId}` | PUT, DELETE | — | rattacher (idempotent), détacher | 204, 403, 422 |
| `/lots/nouveau`, `/lots/{id}/editer` | GET | HTML | formulaires | 200 |

**Espace personnel** (`/moi/**`, toujours `private`)

| URL | Méthode | Repr. | Rôle | Statuts |
|:-----------------------------|:-------------|:-------------|:-----------------------|:-----------------|
| `/moi` | GET, PATCH | HTML, HAL | profil complet, préférences | 200, 304, 401, 412, 428 |
| `/moi/favoris` | GET | HTML, HAL | favoris paginés | 200, 304 |
| `/moi/favoris/{annonceId}` | GET, PUT, DELETE | HAL | présence, ajout idempotent, retrait | 200/404, 204 |
| `/moi/recherches` | GET, POST | HTML, HAL | lister, sauvegarder | 200, 201, 409 |
| `/moi/recherches/{id}` | GET, PUT, PATCH, DELETE | HTML, HAL | critères, notifications on/off | 200, 204, 412, 428 |
| `/moi/recherches/{id}/resultats` | GET | — | exécuter la recherche | 303 → `/annonces?…` |
| `/moi/notifications` | GET, DELETE | HTML, HAL | lister (`?lue=false`), vider | 200, 204 |
| `/moi/notifications/{id}` | GET, PATCH, DELETE | HAL | détail, marquer lue, supprimer | 200, 204, 304, 412, 428 |

`/moi` est un alias de l'utilisateur courant, avec un lien `canonical` vers
`/utilisateurs/{pseudo}` : un client n'a pas besoin de connaître son pseudo.

**Utilisateurs, jetons, messagerie et référentiels**

| URL | Méthode | Repr. | Rôle | Statuts |
|:-----------------------------|:-------------|:-------------|:-----------------------|:-----------------|
| `/utilisateurs` | POST | HAL ← JSON / form | inscription | 201 + Location, 400, 409 |
| `/utilisateurs/{pseudo}` | GET | HTML, HAL | profil public et annonces | 200, 304, 404 |
| `/jetons` | POST | JSON ← JSON / form | authentification : jeton et cookie | 201, 401 |
| `/jetons` | DELETE | — | déconnexion (cookie purgé) | 204 |
| `/inscription`, `/connexion` | GET | HTML | formulaires | 200 |
| `/conversations` | GET | HTML, HAL | mes conversations (`?annonce=`, `?lot=`) | 200, 401 |
| `/conversations` | POST | HAL | ouvrir sur une annonce ou un lot | 201, 303, 403, 422 |
| `/conversations/{id}` | GET | HTML, HAL | fil et messages | 200, 304, 404 |
| `/conversations/{id}` | PATCH | — ← merge-patch | marquer lus les messages reçus (`{"lu": true}`), sans répondre | 204, 404, 412 |
| `/conversations/{id}/messages` | GET, POST | HAL | lire, envoyer (notifie le destinataire) | 200, 201, 404, 422 |
| `/` | GET | HTML, HAL | accueil, point d'entrée hypermédia | 200, 304 |
| `/mots-cles`, `/zones` | GET | HAL | autocomplétion, zones utilisées | 200, 304 |
| `/documentation/{rel}` | GET | HTML | documentation des relations (CURIE) | 200, 404 |
| `/actuator/health/**`, `/actuator/info` | GET | JSON | sondes du répartiteur, version | 200, 503 |
| `/actuator/metrics/**` | GET | JSON | métriques, rôle `ADMIN` | 200, 401, 403 |

Côté navigateur, les écritures passent par des formulaires `POST` portant un champ
`_method` (PUT, PATCH, DELETE) et se terminent par un `303 See Other`
(*Post/Redirect/Get*). Le message de confirmation voyage dans l'URL
(`?message=annonce-creee`) plutôt que dans un attribut *flash*, qui exigerait une
session. Les actions irréversibles (retirer une annonce ou un lot, supprimer une photo ou
une recherche, vider les notifications) demandent une confirmation sans script : le
bouton ouvre un élément `<details>` qui contient le vrai formulaire. Enfin, `OPTIONS` est
public : `200` et l'en-tête `Allow`, qui liste les méthodes de la ressource.

## Négociation de contenu

Pourquoi une seule URL par ressource : le lien `self` d'une représentation HAL est
aussi l'adresse de la page HTML. Les caches, les favoris du navigateur et les liens
échangés désignent donc la ressource, pas un format. Il n'y a ni extension `.json`
ni paramètre `?format=`.

- Le choix se fait par l'en-tête `Accept` : chaque contrôleur déclare une méthode
  `produces = text/html` et une méthode `produces = {hal+json, prs.hal-forms+json,
  json}`. `application/json` est un alias de HAL : un client naïf reçoit du JSON
  lisible et peut ignorer `_links`.
- Sans préférence exprimée (`Accept: */*`), l'application répond en HTML, sauf si
  la requête porte elle-même un corps JSON (un `curl` d'API reçoit alors du JSON)
  et sauf sous `/actuator`.
- Un type inacceptable donne `406` avec la liste des représentations disponibles.
- Toutes les réponses négociées portent `Vary: Accept, Authorization, Cookie` (§4).

## Hypermédia

Le client ne connaît **qu'une URL**, `/`. Elle donne `annonces`, `lots`, `mots-cles`,
`zones`, `inscription`, `jetons` et `recherche`, ce dernier en gabarit
`/annonces{?texte,departement,…}`. Un appelant authentifié y trouve aussi `moi`,
`mes-favoris`, `mes-recherches`, `mes-notifications` et `mes-conversations`.
Chaque représentation déclare la CURIE `dons` → `/documentation/{rel}`, qui documente
les relations en HTML. Toutes les URL sont construites par `linkTo(methodOn(…))`, ce
qui les garde exactes derrière un reverse proxy.

**Les liens et les affordances HAL-FORMS sont calculés selon les droits de
l'appelant** (`AssembleurAnnonce`). Exemple réel, `GET /annonces/8` avec
`Accept: application/prs.hal-forms+json` :

| Appelant | Liens | `_templates` |
|:----------------|:---------------------------------|:------------------------------------------------|
| anonyme | `self`, `donneur`, `mots-cles`, `photo` (une par image, avec `type`), `photos`, `collection` | aucun |
| autre utilisateur | + `favori`, `conversations` | `default` : ajout du favori (`PUT /moi/favoris/8`) ; `ouvrir` : `POST /conversations` |
| donneur | + `favori`, `conversations` | `default` : `PUT /annonces/8` ; `modifierPartiellement` : `PATCH` ; `supprimer` : `DELETE` ; `ajouter` : favori |

Représentation reçue par le donneur, abrégée :

```json
{
  "id": 8, "titre": "Machine à coudre", "etat": "TRES_BON_ETAT",
  "etatLibelle": "Très bon état", "statut": "PUBLIEE",
  "zone": { "codePostal": "03200", "ville": "Vichy", "departement": "03" },
  "motsCles": ["loisirs-creatifs"], "donneurPseudo": "marie", "enFavori": false,
  "_links": {
    "self":          { "href": "http://localhost:8080/annonces/8" },
    "donneur":       { "href": "http://localhost:8080/utilisateurs/marie" },
    "favori":        { "href": "http://localhost:8080/moi/favoris/8" },
    "conversations": { "href": "http://localhost:8080/conversations?annonce=8" },
    "curies": [{ "name": "dons", "href": "http://localhost:8080/documentation/{rel}",
                 "templated": true }]
  },
  "_templates": {
    "default": { "method": "PUT", "contentType": "application/json",
      "properties": [
        { "name": "titre", "required": true, "minLength": 5, "maxLength": 120 },
        { "name": "etat", "required": true,
          "options": { "inline": ["NEUF", "TRES_BON_ETAT", "BON_ETAT", "USAGE", "A_REPARER"] } },
        "…" ] },
    "modifierPartiellement": { "method": "PATCH", "contentType": "application/merge-patch+json" },
    "supprimer": { "method": "DELETE" }
  }
}
```

Points à noter :

- Les contraintes des propriétés (`required`, `minLength`, `options`) sont déduites
  des annotations Bean Validation du DTO d'entrée. La validation côté client ne
  peut donc pas diverger de celle du serveur.
- Le premier gabarit s'appelle `default`, comme l'exige la spécification HAL-FORMS.
- `enFavori` n'apparaît que pour un appelant authentifié.
- Pour un anonyme, `_templates` est absent : rien n'indique qu'une écriture est
  possible, et rien n'est à cacher.

`HypermediaTest` joue un client qui part de `/`, suit uniquement les relations et
les gabarits, et réalise un parcours complet sans aucune URL écrite en dur.

## Erreurs normalisées (RFC 9457)

`GestionnaireErreurs` traduit chaque exception en `ProblemDetail`
(`application/problem+json`, `no-store`). Chacun porte `type` (une page de
`/documentation/erreurs/…`), `title`, `detail` en français, `instance` et, au
besoin, des champs propres (`erreurs[]` pour la validation, `depuis`/`vers` pour
une transition) :

| Situation | Statut | `type` |
|:-------------------------------------------|:------|:-----------------------------|
| ressource absente ou non consultable | 404 | `introuvable` |
| données invalides (liste champ / message) | 400 | `validation` |
| règle métier (lot d'un autre donneur…) | 422 | `regle-metier` |
| transition de statut interdite | 409 | `transition-interdite` |
| conflit au *flush* (`@Version`) | 409 | `conflit-concurrent` |
| `If-Match` absent / périmé | 428 / 412 | `precondition-requise` / `precondition-echouee` |
| pseudo, email ou nom déjà pris | 409 | `doublon` |
| non authentifié / non autorisé | 401 / 403 | `authentification-requise` / `acces-refuse` |
| représentation indisponible | 406 | `representation-indisponible` |
| photo de plus de 2 Mo | 413 | `trop-volumineux` |
| contenu qui n'est pas une image JPEG, PNG ou WebP | 415 | `photo-invalide` |

Une valeur inconvertible (`?etats=FOO`, `/annonces/abc`) donne `400` avec un message en
français (pour `etats` : le champ et ses valeurs possibles), sans nom de type Java ni
annotation JPA. Un `If-Match` dont le numéro dépasse 18 chiffres ne désigne aucune
version : `412`, et non une erreur `500`.

Un navigateur reçoit le même diagnostic sous forme de page HTML
(`GestionnaireErreursHtml`) : une seule logique, deux représentations. Un `401` HTML
devient un `303` vers `/connexion`. Un `401` d'API porte `WWW-Authenticate: Bearer`,
jamais `Basic`, pour que le navigateur n'ouvre pas sa boîte de dialogue. Une URL
qu'aucun contrôleur ne traite donne `404` à tous, connectés ou non : l'anonyme n'est
pas invité à se connecter pour une page qui n'existe pas. Le refus par défaut ne
change pas, seule la réponse au refus est choisie.

## Sécurité

| Risque | Protection | Preuve |
|:----------------------|:-----------------------------------------------|:-------------------------|
| vol du jeton par un script | cookie `jeton` `HttpOnly`, `SameSite=Strict`, `Secure` en production ; CSP `default-src 'self'` : aucun script en ligne ni d'un autre site | `AuthentificationTest`, `EnTetesSecuriteTest` |
| requête forgée (CSRF) | jeton du cookie `XSRF-TOKEN` (`SameSite=Lax`) répété dans chaque formulaire ; les requêtes d'API (jeton `Bearer`, corps JSON) en sont exemptées | `AuthentificationTest`, `EnTetesSecuriteTest`, `PhotoTest` |
| page dans un cadre, fuite d'URL | `frame-ancestors 'none'`, `X-Frame-Options: DENY`, `Referrer-Policy: same-origin`, `nosniff` | `EnTetesSecuriteTest` |
| en-têtes `X-Forwarded-*` falsifiés | appliqués pour un mandataire de confiance seulement (`FiltreMandataire`), retirés sinon ; nginx les pose tous lui-même | `FiltreMandataireTest`, `ReverseProxyTest` |
| appel depuis un autre site | CORS désactivé par défaut ; ouvert aux seules origines configurées, jeton `Bearer` seulement, sans cookie | `CorsTest` |
| ressource d'autrui | `404`, et non `403`, pour un brouillon, une recherche ou une conversation d'autrui : son existence n'est pas révélée | `AutorisationsTest`, `MessagerieTest` |
| donnée personnelle | bénéficiaire d'une réservation montré au seul donneur et au bénéficiaire | `ReservationTest` |
| exploitation | `health` et `info` publics ; `metrics` réservé au rôle `ADMIN`, rien d'autre d'exposé | `SupervisionTest` |
| mots de passe | BCrypt (coût 12) ; 72 octets UTF-8 au plus, limite de BCrypt (`400` au-delà) ; essais limités | `InscriptionTest`, `LimitationConnexionsTest` |

# Requêtes conditionnelles, cache et concurrence

**ETag fort d'une ressource.** Il est construit à partir de `@Version`, incrémentée
par Hibernate à chaque écriture : `"annonce-8-0-hal-forms-p-f99e6b4c"` = type, id,
version, variante, perspective, empreinte de déploiement.

- La **variante** (`html`, `hal`, `hal-forms`) est incluse parce que deux
  représentations d'une même URL n'ont pas les mêmes octets.
- La **perspective** l'est parce que les liens et les gabarits dépendent de
  l'appelant : `-p` pour le propriétaire, `-u{id}` pour un autre utilisateur, `f`
  si l'annonce est dans ses favoris.
- Une **page HTML d'un utilisateur connecté** contient son jeton CSRF (formulaires),
  renouvelé à la connexion : son ETag porte aussi l'empreinte de ce jeton (suffixe
  `-c…`), et la page n'a pas de `Last-Modified`. Sans cela, un `304` après une
  reconnexion réaffichait des formulaires refusés à l'envoi (`403`).
- L'**empreinte de déploiement** (MD5 des classes, gabarits et ressources statiques,
  identique sur toutes les instances d'un même build) l'est parce qu'un déploiement
  peut changer la représentation sans changer les données. Sans elle, un navigateur
  obtenait `304` après une mise à jour et gardait sa page périmée, qui pointait vers
  l'ancienne feuille de style. `If-Match` l'ignore : seule la version compte, une
  écriture préparée avant un déploiement reste acceptée. Les photos, dont les octets
  ne dépendent pas de l'application, n'en ont pas (`"photo-12-0-jpg"`).
- Les ressources composites (lot avec ses annonces, conversation avec ses messages)
  ajoutent une empreinte des couples `id:version` des enfants. Rattacher une annonce
  modifie l'annonce, côté propriétaire de la relation, et non le lot. De même, l'ETag
  et le `Last-Modified` d'un favori suivent l'annonce qu'il intègre.

`Last-Modified` est la date de modification **tronquée à la seconde**, la précision
d'une date HTTP ; sans cela, `If-Modified-Since` ne concorderait jamais.
`Conditionnel` lit d'abord une projection (`id`, `version`, `dateModification`) puis
appelle `checkNotModified` : un **`304` est rendu sans charger l'entité** ni ses
associations.

**ETag faible d'une collection.** C'est `W/` + l'empreinte MD5 des couples
`id:version` de la page, du nombre total d'éléments, du type de média et des filtres
normalisés. Il est faible parce qu'il atteste une équivalence de contenu, pas une
identité octet par octet. C'est suffisant pour `If-None-Match` (comparaison faible),
et une collection n'est jamais la cible d'un `If-Match`.

| Politique | `Cache-Control` | Appliquée à |
|:----------------|:---------------------------------|:---------------------------------------------|
| `PUBLIC_COURT` | `public, max-age=30, must-revalidate` | annonces, lots, profils, `/` lus par un anonyme |
| `PRIVE` | `private, no-cache, must-revalidate` | `/moi/**`, `/conversations/**`, toute lecture authentifiée, photos d'un brouillon |
| `PUBLIC_LONG` | `public, max-age=3600` | `/mots-cles`, `/zones` |
| `PUBLIC_TRES_LONG` | `public, max-age=86400, immutable` | `/documentation/**`, photos d'une annonce publique |
| statique | `public, max-age=31536000` | `/css/**`, URL versionnées par empreinte |
| `AUCUN` | `no-store` | `/jetons`, `/actuator/**`, erreurs |

Une lecture authentifiée d'une ressource publique est `private`. Sa représentation
contient des affordances et `enFavori` : elle ne doit jamais entrer dans un cache
partagé. Les octets d'une photo, eux, sont les mêmes pour tous : une photo
d'annonce publique reste `public` et `immutable` même pour un appelant connecté
(son ETag, `"photo-12-0-jpg"`, ne change jamais). `FiltreVary` ajoute
`Vary: Accept, Authorization, Cookie` à toute réponse négociée. Sans cet en-tête, un cache servirait du HTML à un client JSON, ou la page
d'un utilisateur à un autre.

**Écritures conditionnelles.** `PUT`, `PATCH` et `DELETE` sur une ressource unique
exigent `If-Match` :

1. en-tête absent → **`428 Precondition Required`**, avec un `detail` qui explique
   comment obtenir l'ETag ;
2. version périmée → **`412 Precondition Failed`**. La version attendue est comparée
   dans la transaction du service, sur l'entité chargée (`VersionAttendue`) ;
3. deux écritures concurrentes qui ont passé l'étape 2 avec la même version : la
   seconde échoue au *flush* sur `@Version` → **`409 Conflict`**.
   `EcrituresConditionnellesTest` reproduit ce cas de façon déterministe avec deux
   transactions entrelacées.

Les formulaires HTML embarquent l'ETag dans un champ caché `_etag`, que
`FiltreIfMatchFormulaire` recopie dans `If-Match` : **le navigateur bénéficie de la
même protection contre la mise à jour perdue que l'API, sans état serveur**. Les
horodatages techniques (`derniereVerification` d'une recherche, `dernierMessageLe`
d'une conversation) sont exclus du verrouillage optimiste
(`@OptimisticLock(excluded = true)`). Sans cette exclusion, la tâche de notification
rendrait périmé l'ETag que l'utilisateur vient de lire.

**Pourquoi pas `ShallowEtagHeaderFilter`.** Ce filtre met toute la réponse en
mémoire et calcule l'ETag *après* l'avoir produite. Les requêtes en base, le rendu
Thymeleaf et la sérialisation ont déjà eu lieu ; seule la bande passante est
économisée. Il ne sait pas non plus traiter `If-Match`, puisque l'ETag dépend de
toute la représentation. Les ETag explicites dérivés de `@Version` permettent au
contraire de répondre `304` après une seule requête légère, et servent aussi de
jeton de concurrence pour les écritures.

# Passage à l'échelle et déploiement

| Exigence | Décision | Preuve |
|:----------------|:-----------------------------------------------|:-------------------------|
| Aucun état serveur | `STATELESS`, `NullRequestCache`, pas de *flash*, jeton signé, CSRF par cookie | `AbsenceEtatSessionTest` |
| Aucun état disque | photos en base (`photo_contenu`), envois *multipart* gardés en mémoire (`file-size-threshold` au-dessus de la taille maximale), journaux sur `stdout` | `PhotoTest` |
| Reverse proxy | `X-Forwarded-*` appliqués pour un mandataire de confiance seulement (`FiltreMandataire`), liens par `linkTo`, `context-path` et port configurables | `ReverseProxyTest`, `FiltreMandataireTest` |
| Cache en amont | §4 : `304`, `public`/`private`, `Vary` ; aucun cache local à invalider | `EnTetesCacheTest` |
| Base de données | pool dimensionné par `BDD_POOL`, `open-in-view: false`, aucun verrou pessimiste ; testée sur PostgreSQL 17 | `EcrituresConditionnellesTest`, `PostgresqlTest` |
| Travail hors requête | notifications et courriels produits après validation par un fil dédié ; file vidée à l'arrêt avant la fermeture de la base ; SMTP borné à 5 s | `NotificationsAsynchronesTest`, `ArretNotificationsTest` |
| Réponses bornées | pagination obligatoire, `max-page-size: 100` | `PaginationTest` |
| Exploitation | sondes `liveness`/`readiness`, arrêt `graceful`, compression, horloge UTC, métriques (rôle `ADMIN`), journaux JSON (ECS) | `ProfilProductionTest`, `SupervisionTest`, `JournauxProductionTest` |
| Secrets | tout par variables d'environnement ; démarrage refusé en `prod` avec la clé de développement | `ProprietesApplicationTest` |

**Notifications hors de la requête.** Publier, réserver ou écrire un message déclenche
des notifications, et parfois des courriels. Ils sont produits après la validation de la
transaction (`@TransactionalEventListener(AFTER_COMMIT)`), par un fil dédié : la réponse
n'attend ni leur enregistrement ni le serveur SMTP. Ce fil est **unique** : la règle « au
plus une notification non lue par conversation » n'est vérifiée qu'avant l'insertion,
sans contrainte en base, et deux fils pourraient la violer ; il conserve aussi l'ordre des
validations. À l'arrêt, la file est vidée avant la fermeture de la base (30 s au plus).

```mermaid
%% tikz: docs/rapport/diagrammes/deploiement.tex | Déploiement : deux instances sans affinité derrière nginx | 0.56
flowchart TB
  C["Navigateur / client d'API (jeton : cookie ou Bearer)"] --> N["nginx : https://exemple.fr/dons/, X-Forwarded-*, proxy_cache"]
  N -- "round-robin, aucune affinité" --> I1["instance 1 (sans état)"]
  N --> I2["instance 2 (sans état) + rattrapage des notifications"]
  I1 --> PG[("PostgreSQL : schéma Flyway, verrou optimiste")]
  I2 --> PG
```

Un jeton émis par une instance est vérifié par l'autre : elles partagent la base et
`CLE_SECRETE`, rien d'autre. **Aucune affinité de session n'est requise.** Extrait
commenté de `deploiement/nginx.conf` :

```nginx
upstream plateforme {                # ni ip_hash ni cookie « sticky »
    server instance-1:8080 max_fails=6 fail_timeout=5s;
    server instance-2:8080 max_fails=6 fail_timeout=5s;
}
server {                             # hôte inconnu : connexion fermée sans réponse
    listen 80 default_server;
    return 444;
}
server {
    server_name localhost 127.0.0.1; # noms publics du service
    # Tous les X-Forwarded-* sont posés par nginx : ceux du client sont remplacés.
    proxy_set_header X-Forwarded-Host   $http_host;    # hôte public : liens et Location justes
    proxy_set_header X-Forwarded-Proto  $scheme;       # https derrière le terminateur TLS
    proxy_set_header X-Forwarded-Prefix /dons;         # préfixe retiré par proxy_pass…
    proxy_set_header X-Forwarded-For    $remote_addr;  # remplacé, et non complété
    location /dons/ {
        proxy_pass http://plateforme/;   # …et réintroduit par l'application
        client_max_body_size 3m;         # photos de 2 Mo (1 Mo par défaut)
        proxy_cache dons;
        proxy_cache_key $scheme$http_host$request_uri;  # les liens dépendent de l'hôte
        proxy_cache_revalidate on;       # entrée expirée → GET conditionnel → 304 sans corps
        proxy_cache_bypass $http_authorization $cookie_jeton;  # jamais de réponse
        proxy_no_cache     $http_authorization $cookie_jeton;  # personnalisée en cache
        proxy_next_upstream error timeout http_502 http_503;   # idempotentes rejouées
    }
}
```

`docker-compose.prod.yml` assemble PostgreSQL, deux instances du même jar en profil
`prod` et nginx. Flyway applique les migrations une seule fois, sous le verrou de la
base. La tâche de rattrapage des notifications n'est activée que sur une instance
(`APP_NOTIFICATIONS_RATTRAPAGE_ACTIF`). Si elle tournait sur les deux, la contrainte
d'unicité des notifications empêcherait tout doublon.

## Vérification expérimentale

La pile a été lancée avec Docker (PostgreSQL, deux instances, nginx) sur un seul poste.
nginx ajoute `X-Instance` (instance qui a répondu) et `X-Cache-Statut`. Le script
`scripts/charge/Charge.java` (JDK seul) simule 50 utilisateurs : liste, détail et
recherche anonymes, puis `/moi` avec un jeton.

| Constat | Résultat |
|:----------------------------------------|:------------------------------------------------|
| 200 requêtes non cacheables | 100 / 100 entre les deux instances |
| même jeton sur les deux instances | 20 × `200`, aucune session à répliquer |
| une instance arrêtée | toutes les requêtes en `200`, rejouées sur l'autre |
| 2 instances, 30 s, JVM chaudes | 1 981 req/s, p50 7 ms, p95 106 ms, p99 172 ms, 0 erreur |
| 2 instances, démarrage à froid, base neuve | 1 490 req/s, p95 158 ms, 0 erreur |
| 1 instance, 30 s | 2 275 req/s, p50 6 ms, p95 80 ms, 0 erreur |
| part servie par le cache nginx | environ 75 % ; `/moi` toujours transmis (`BYPASS`) |

Deux enseignements. **Le test ne montre pas de gain de débit avec deux instances** :
sur une machine unique, elles se disputent les mêmes cœurs que nginx, la base et le
générateur de charge. Il prouve la répartition, l'absence d'état et la tolérance à la
panne, pas la montée en charge réelle. Ensuite, le premier essai à froid a produit 4
réponses `502` sur 50 168 : un pic de connexions sur des JVM non chauffées a dépassé le
délai de connexion (2 s) et, avec `max_fails=3`, nginx a écarté **les deux** instances
pendant 10 s. Le réglage actuel (`max_fails=6`, `fail_timeout=5s`, délai de 5 s) supprime
le défaut. Le goulot est `/moi` (non cacheable, accès à la base) : p50 de 66 ms contre
5 ms pour les pages servies par le cache.

**Après l'audit (§6)**, la même pile a été relancée pour vérifier les corrections de bout
en bout, à travers nginx :

| Constat | Résultat |
|:----------------------------------------|:------------------------------------------------|
| hôte inconnu (`Host: evil.example`) | connexion fermée sans réponse |
| liens HAL | hôte et préfixe publics : `http://localhost:8080/dons/annonces` |
| 12 connexions échouées, 12 `X-Forwarded-For` différents | `401` × 10 puis `429` × 2 : 5 échecs comptés par instance |
| en-têtes d'une page | CSP, `Referrer-Policy: same-origin`, `nosniff`, `X-Frame-Options: DENY` ; cookie `XSRF-TOKEN` en `SameSite=Lax` |
| pré-vol CORS depuis une autre origine | `403`, sans `Access-Control-Allow-Origin` |
| `OPTIONS /dons/annonces` ; URL inconnue | `200`, `Allow: GET,HEAD,POST,OPTIONS` ; `404` |
| `/actuator/metrics` | anonyme `401`, utilisateur `403`, `ADMIN` `200` sur les deux instances |
| réservation pour une bénéficiaire | `200` en 0,046 s ; elle reçoit `ANNONCE_RESERVEE`, produite par le fil `notification-1` ; même `If-Match` rejoué : `412` ; `reservePour` absent pour un anonyme |
| journaux des instances | 34 lignes sur 34 en JSON (ECS) |
| arrêt d'une instance (`docker stop`) | arrêt gracieux, base fermée sans erreur |

# Démarche suivie

**Travail en binôme.** Le dépôt compte deux auteurs (`git shortlog`).

| | Imrane MOUMAD | Ibrahim EL HAOURARI |
|:--|:--------------------------------------|:--------------------------------------|
| Socle | première ressource `/annonces` en TDD, historique `git`, fusion des deux branches dans `main` | architecture, domaine et migrations, sécurité sans état, API HAL / HAL-FORMS, requêtes conditionnelles et cache, interface HTML, photos, messagerie, tests fonctionnels, scripts, `docker-compose.prod.yml` et `nginx.conf`, première version de ce rapport |
| Ajouts | intégration continue (GitHub Actions), notifications par courriel, client en ligne de commande, limitation des tentatives de connexion, réservation d'une annonce pour un bénéficiaire, vérification à deux instances, test de charge et réglage de nginx | audit de fin de projet et correction des vingt défauts relevés |

Chaque ajout a été développé sur une branche dédiée, en commençant par les tests
(rouge, puis vert), puis fusionné dans `main` avec un commit de fusion.

**Déroulé incrémental.** Le projet suit les 18 étapes du plan de conception, une
étape par commit au format *conventional commits* : squelette, domaine et
migrations, dépôts, sécurité, annonces HAL, requêtes conditionnelles, HTML, lots,
favoris, recherches, notifications, messagerie, erreurs, hypermédia, tests
fonctionnels, exploitation, documentation, rapport. Chaque commit a été précédé
d'un `./mvnw verify` vert. Les tests sont écrits avec le code de chaque étape. Un
commit corrige ensuite un défaut trouvé en rédigeant ce rapport (`detail` du
`428`) et ajoute le test qui l'aurait détecté. Les photos des annonces ont été
ajoutées après ces étapes.

**Audit final.** Une relecture complète du code, des tests et de la pile de
démonstration a relevé vingt défauts :

- des erreurs `500` au lieu de `400` ou `412` (`If-Match` démesuré, mot de passe de
  plus de 72 octets) ;
- des failles : en-têtes `X-Forwarded-*` crus de tout client, ce qui contournait la
  limitation des connexions et permettait d'empoisonner le cache de nginx ; aucune CSP ;
- des fuites d'information : existence d'une conversation d'autrui, bénéficiaire d'une
  réservation, détails techniques d'une erreur de conversion ;
- des notifications produites avant la réponse ;
- une supervision minimale, aucun test sur PostgreSQL, une documentation en retard.

Les corrections ont été faites sur la branche `feature/audit-qualite`, en commits séparés
qui contiennent chacun leurs tests (hormis le nettoyage du code et la documentation) ;
chaque commit compile et passe ses tests.

**Difficultés et arbitrages.**

- **Où stocker les photos.** Le disque de l'instance aurait cassé l'absence d'état
  et la répartition de charge : c'est pourquoi la conception initiale les écartait.
  Un stockage objet (S3) aurait demandé un service et une dépendance de plus. Elles
  sont donc en base, dans une table séparée des métadonnées : toutes les instances
  les servent, et leur immuabilité rend le cache long sans risque.
- **Jeton CSRF renouvelé à chaque requête.** En vérifiant l'envoi de photos dans un
  vrai navigateur : chaque requête authentifiée par le cookie de jeton était vue
  comme une connexion, et Spring Security renouvelait alors le jeton CSRF. Les
  images d'une page, chargées après le HTML, effaçaient donc le jeton de ses
  formulaires (`403`). Le renouvellement n'a plus lieu qu'à la connexion et à la
  déconnexion ; un test rejoue la séquence page, images, formulaire.
- **Suppression orpheline bloquée.** Tant que les octets d'une photo étaient liés
  à elle par une association JPA, Hibernate renonçait sans erreur à supprimer la
  photo retirée. Le lien n'est plus porté que par la clé étrangère
  (`ON DELETE CASCADE`).
- **ETag par appelant.** Le donneur et un tiers recevaient le même ETag pour des
  représentations différentes (gabarits, `enFavori`), d'où des `304` erronés. La
  perspective entre désormais dans l'ETag.
- **Côté inverse d'une relation.** Rattacher une annonce à un lot ne change pas
  `@Version` du lot : l'ETag d'un lot est donc composite.
- **HAL-FORMS.** Les `record` étaient décrits `readOnly` et `@Size` produisait un
  champ `range`. Les DTO d'entrée sont devenus des classes avec *setters*, et les
  chaînes utilisent `@Length`.
- **Tests et sessions.** `csrf()` de spring-security-test remplace le dépôt CSRF par
  un dépôt en session, ce qui aurait masqué toute dépendance à la session. Un
  utilitaire `Csrf` envoie à la place le cookie et le paramètre, comme un vrai
  navigateur.
- **`GET` sûr.** Consulter une conversation ne marque pas ses messages comme lus :
  c'est fait par la réponse (`POST`) ou par un `PATCH` explicite.
- **Version de Spring Boot.** start.spring.io proposait Spring Boot 4 alors que le
  sujet impose la branche 3. Le `pom.xml` a été écrit à la main sur la 3.5.16.
- **Deux chemins pour deviner un mot de passe.** HTTP Basic vérifie les mots de passe
  comme `POST /jetons`. Limiter seulement le second aurait laissé le premier ouvert :
  la limitation entoure donc le gestionnaire d'authentification partagé, et la chaîne
  de sécurité est configurée pour l'utiliser explicitement.
- **Chargement paresseux du bénéficiaire.** Le test fonctionnel de la réservation a
  révélé que le bénéficiaire, chargé à la demande, n'était pas initialisé avant la
  fermeture de la session (`open-in-view: false`) : il l'est avec les autres associations.
- **Ordre d'arrêt.** Une notification encore en file à l'arrêt doit être enregistrée
  avant la fermeture de la base : l'exécuteur dépend donc explicitement de
  l'`EntityManagerFactory` (`@DependsOn`), ce qui le fait arrêter en premier.
  `ArretNotificationsTest` (cinq notifications en attente, toutes enregistrées) passe
  aussi sans cette annotation, grâce à l'ordre actuel de création des beans :
  l'annotation garantit l'ordre, le test ne suffit pas à le prouver.
- **Un test vert pour une mauvaise raison.** Les propriétés passées à
  `SpringApplicationBuilder.properties()` sont des valeurs par défaut, qu'écrasait
  `application-test.yml` : le test d'arrêt s'exécutait en mode synchrone (54 s, sur le
  port 8080) et ne prouvait rien. Elles sont désormais des arguments, et le test vérifie
  d'abord qu'aucune notification n'existe avant l'arrêt.
- **Journalisation configurée une fois par JVM.** Le test du format ECS passait seul et
  échouait dans la suite complète : Logback, déjà initialisé par les contextes
  précédents, n'était pas reconfiguré. Le test réinitialise la journalisation avant de
  démarrer.
- **ETag d'un favori.** En vérifiant les ETag pour l'audit, celui d'un favori s'est
  révélé ne dépendre que du favori : modifier l'annonce intégrée (titre, statut)
  laissait répondre `304` avec une représentation périmée.

# Tests

| Niveau | Outils | Classes | Tests |
|:--------------------------------------|:-----------------------------------|------:|------:|
| unitaires (`unitaire/`) | JUnit 5, Mockito, sans Spring | 25 | 252 |
| dépôts (`depot/`) | `@DataJpaTest`, H2 + Flyway | 6 | 37 |
| tranches web (`web/`) | `@WebMvcTest`, `@MockitoBean` | 4 | 52 |
| fonctionnels (`fonctionnel/`) | `@SpringBootTest`, MockMvc, profil `test` ; Testcontainers (PostgreSQL 17) | 37 | 268 |
| **total** (`./mvnw verify`) | | **72** | **609** |

Sans Docker, les 3 tests de `PostgresqlTest` sont ignorés (`Skipped: 3`) et le build
reste vert ; la CI GitHub, où Docker est disponible, les exécute.

Traçabilité condensée :

| Exigence du sujet | Preuve |
|:------------------------------------------------|:------------------------------------------------|
| annonce complète, recherche et filtrage | `SpecificationsAnnonceTest` (un test par critère), `ParcoursCompletTest` |
| recherche sauvegardée, notification désactivable | `ServiceNotificationTest`, `AutorisationsTest`, `ParcoursCompletTest` |
| favoris, lots, messagerie | `DepotFavoriTest`, `ServiceLotTest`, `LotTest`, `ParcoursCompletTest` |
| requêtes conditionnelles | `RequetesConditionnellesTest`, `EcrituresConditionnellesTest` |
| en-têtes de cache | `EnTetesCacheTest` |
| répartition de charge, reverse proxy | `AbsenceEtatSessionTest`, `ReverseProxyTest` |
| HTML serveur, clients variés, hypermédia | `ControleurAnnonceHtmlTest`, `NegociationContenuTest`, `HypermediaTest` |
| BDD embarquée, profil production | `JeuDeDonneesDevTest`, `CorrespondanceSchemaTest`, `ProfilProductionTest` |
| photos (droits, formats, tailles, cache, formulaire) | `PhotoTest`, `FormatPhotoTest`, `ServiceAnnonceTest` |
| limitation des connexions | `LimiteurConnexionsTest`, `LimitationConnexionsTest` |
| réservation pour un bénéficiaire | `ReservationAnnonceTest`, `ReservationTest`, `ServiceNotificationTest` |
| client en ligne de commande | `ClientDonsTest`, `CliTest`, `ClientCliBoutEnBoutTest` |
| notifications hors de la requête, arrêt propre | `NotificationsAsynchronesTest`, `ArretNotificationsTest`, `ConfigurationNotificationsTest` |
| supervision (métriques, journaux) | `SupervisionTest`, `JournauxProductionTest` |
| PostgreSQL de production | `PostgresqlTest` |
| mandataire de confiance, en-têtes de sécurité, CORS | `FiltreMandataireTest`, `EnTetesSecuriteTest`, `CorsTest` |
| confirmation des actions irréversibles | `ConfirmationsTest` |

**Couverture** (JaCoCo, rapport dans `target/site/jacoco`) : 93,8 % des lignes et
79,5 % des branches. `./mvnw verify` échoue si un paquetage `service*` ou `web*`
descend sous 80 % des lignes ; le plus bas est `web.lot`, à 83,1 %.

# Limites et évolutions

- **Photos** : en base, elles alourdissent les sauvegardes et chaque image passe par
  l'application. À plus grande échelle, les octets iraient dans un stockage objet
  (type S3, URL pré-signées), les métadonnées et l'URL `/annonces/{id}/photos/{id}`
  restant inchangées. Il manque aussi des vignettes : les listes affichent l'image
  d'origine, réduite par le navigateur, et l'ordre des photos ne se modifie pas.
- **Limitation des connexions** : 5 échecs en 10 minutes verrouillent un couple pseudo +
  adresse pendant 5 minutes (`429` et `Retry-After`). Les compteurs sont en mémoire et
  propres à chaque instance : avec N instances, un attaquant dispose de N fois plus
  d'essais (un compteur partagé, par exemple dans Redis, serait la suite logique) :
  sur la pile de démonstration, 10 échecs passent avant le premier `429`. Derrière
  nginx, l'adresse comptée est bien celle du client (§3.4). Une attaque répartie sur de
  nombreuses adresses n'est pas arrêtée par cette seule protection.
- **Réservation** : `PATCH /annonces/{id}` avec `{"statut":"RESERVEE","reservePour":"pseudo"}`
  réserve l'annonce pour un bénéficiaire, qui reçoit une notification (et un courriel si
  l'envoi est actif). Le pseudo du bénéficiaire n'est montré qu'au donneur et au
  bénéficiaire. Il n'y a ni acceptation par le bénéficiaire, ni expiration de la
  réservation, ni file d'attente.
- **Client en ligne de commande** : il couvre la recherche, la connexion et la
  publication ; les favoris, les messages et les notifications restent à ajouter.
- **Courriels** : `ExpediteurEmail` (Spring Mail, texte brut, lien absolu vers la ressource)
  est activé par `app.notifications.email.actif` ; par défaut, `ExpediteurJournal` se
  contente de journaliser. Notifications et courriels partent d'un fil dédié, après la
  réponse (§5) ; une panne SMTP est journalisée sans rien annuler. Restent trois limites.
  La file est en mémoire : une notification en attente est perdue si l'instance s'arrête
  brutalement (le rattrapage ne rejoue que les recherches sauvegardées). Un courriel en
  échec n'est pas renvoyé. Le fil étant unique, un serveur SMTP qui ne répond plus
  retarde d'autant les notifications suivantes. Une table *outbox*, lue par une tâche
  planifiée avec reprises, réglerait les trois.
- **Jeton CSRF dans une URL** : le formulaire d'envoi de photo porte son jeton CSRF dans
  l'URL, pour qu'un fichier trop gros reçoive `413` et non `403` (le corps n'est pas lu).
  Le jeton peut donc figurer dans les journaux d'accès. Le risque est faible :
  `Referrer-Policy: same-origin` l'empêche de partir vers un autre site, le cookie de
  jeton (`SameSite=Strict`) n'accompagne aucune requête venue d'ailleurs, et le jeton
  CSRF change à chaque connexion.
- **Supervision** : les métriques se lisent en JSON sur l'actuator, sans export
  Prometheus ni tableau de bord ; le rôle `ADMIN` ne s'attribue qu'en base.
- **Temps réel** : flux SSE sur `/moi/notifications/flux`.
- **Modération** : signalement, modération, évaluation des donneurs.
- **Recherche plein texte** : index GIN `to_tsvector` sous PostgreSQL (déjà rédigé,
  commenté dans `V1`) à la place des `LIKE`.
- **Rattrapage multi-instance** : verrou distribué (ShedLock) au lieu d'une seule
  instance désignée.
- **Changement de mot de passe** : il n'est pas encore exposé. Le mécanisme de
  révocation des jetons (`versionCompte`) est prêt et testé.
- **Montée en charge réelle** : la pile de production (PostgreSQL, deux instances, nginx)
  a été exécutée et mesurée, mais sur une seule machine : le gain de débit d'une
  répartition sur plusieurs machines n'est pas mesuré.
