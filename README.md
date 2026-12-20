# Plateforme de dons

TP Web Serveur — ISIMA — Yannick Loiseau.

**Binôme : Imrane MOUMAD et Ibrahim EL HAOURARI**

Application Web de dons d'objets entre particuliers : annonces (titre, description,
état, date, zone, remise en main propre ou par envoi, mots-clés, catégorie), recherche et
filtrage, recherches sauvegardées avec notification (désactivable), favoris, lots
d'objets d'un même donneur et messagerie interne avec accusé de lecture. S'y ajoutent
des catégories sur deux niveaux, le signalement d'une annonce ou d'un membre et sa
modération, l'avis laissé après un don et le blocage d'un membre.

Une seule application sert **deux représentations sur les mêmes URL**, choisies par
négociation de contenu (`Accept`) :

- une **interface HTML** rendue côté serveur (Thymeleaf, thème clair / sombre ; aucun JavaScript requis, un petit script facultatif mémorise le thème choisi) ;
- une **API hypermédia** (HAL, HAL-FORMS, `application/json`) pour d'autres clients
  (SPA/PWA, mobile, ligne de commande), avec des erreurs au format RFC 9457.

L'application est **sans état** (aucune session HTTP), **conditionnelle** (ETag,
`Last-Modified`, `If-None-Match`, `If-Match`), **cacheable** (politiques
`Cache-Control` et `Vary` explicites) et prête pour un **reverse proxy** avec
plusieurs instances.

---

## Versions

| Élément | Version |
|---|---|
| Spring Boot | **3.5.16** (dernière version stable de la branche 3.x) |
| Java (cible de compilation) | 21 (`maven.compiler.release=21`) — testé sur JDK 25 |
| Maven (via le wrapper `mvnw`) | 3.9.16 |
| Base de développement / tests | H2 2.3 en mémoire, `MODE=PostgreSQL` |
| Base de production | PostgreSQL 17 (pilote et Flyway fournis ; testé sur un vrai PostgreSQL, cf. [Tests](#tests)) |

> start.spring.io ne propose plus que Spring Boot 4.x : le squelette 3.x a été écrit
> à la main (parent `spring-boot-starter-parent:3.5.16`), le wrapper généré par
> `mvn wrapper:wrapper`.

## Prérequis

**Un JDK 21 ou plus récent, et rien d'autre** : le wrapper `mvnw` télécharge Maven,
la base H2 est embarquée, le serveur web (Tomcat) est inclus dans le jar. Docker est
facultatif : il sert aux tests sur un vrai PostgreSQL (ignorés sans lui) et à la
démonstration à deux instances derrière nginx.

## Démarrage

```bash
./scripts/run.sh          # profil dev : H2 en mémoire + jeu de démonstration
```

Puis <http://localhost:8080/>. (Variable `PORT` pour changer de port.)

| Script | Rôle |
|---|---|
| `scripts/build.sh` | construit le jar exécutable `target/plateforme-dons.jar` (tests compris) |
| `scripts/run.sh` | lance l'application en profil `dev` (utilise le jar s'il existe) |
| `scripts/test.sh` | lance tous les tests et vérifie la couverture (JaCoCo) |

Le jar est autonome : `java -jar target/plateforme-dons.jar --spring.profiles.active=dev`.

### Comptes de démonstration (profil `dev`)

Tous ont le mot de passe **`motdepasse`**.

| Pseudo | Rôle dans le jeu de données |
|---|---|
| `marie` | donneuse (vélo, lot « Équipement de cuisine »…) ; a reçu un message de Lucie |
| `paul` | donneur (lot « Tout pour bébé », informatique…) |
| `lucie` | recherche sauvegardée « Vélos dans le Puy-de-Dôme », conversation avec Marie |
| `karim` | recherche sauvegardée « Informatique par envoi » |

Aucun de ces comptes n'est administrateur : pour essayer la modération et la gestion des
catégories, attribuez-vous le rôle `ADMIN` (voir [Supervision](#supervision)).

### URL utiles

| URL | Contenu |
|---|---|
| `/` | accueil (HTML) / point d'entrée hypermédia (HAL) |
| `/annonces`, `/lots` | annonces et lots |
| `/categories` | catégories principales et leurs sous-catégories (une catégorie mène à ses annonces) |
| `/utilisateurs/{pseudo}/avis` | avis reçus par un membre |
| `/moi/blocages` | membres que vous avez bloqués |
| `/signalements` | file de modération (rôle `ADMIN`) |
| `/documentation` | documentation des relations (`curies`) et des types d'erreur |
| `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | sondes du répartiteur |
| `/actuator/info` | nom et version de l'application |
| `/actuator/metrics` | métriques (mémoire, requêtes HTTP, pool de connexions…), rôle `ADMIN` seulement |
| `/h2-console` | console H2 (profil `dev` seulement ; JDBC URL `jdbc:h2:mem:dons`, utilisateur `sa`) |

---

## Utiliser l'API

Un client ne connaît **que** `/` : toutes les autres URL se découvrent par les liens
(`_links`) et, en HAL-FORMS, par les écritures possibles (`_templates`), calculées
selon les droits de l'appelant.

```bash
# HTML (représentation par défaut, comme un navigateur)
curl -i http://localhost:8080/annonces

# HAL : point d'entrée, puis une annonce
curl -s -H 'Accept: application/hal+json' http://localhost:8080/
curl -i -H 'Accept: application/hal+json' http://localhost:8080/annonces/1

# HAL-FORMS : découverte des écritures possibles (_templates)
curl -s -H 'Accept: application/prs.hal-forms+json' http://localhost:8080/

# Recherche filtrée (mêmes paramètres que le formulaire HTML)
curl -s -H 'Accept: application/json' \
  'http://localhost:8080/annonces?departement=63&motsCles=velo&etats=A_REPARER&tri=recent&size=5'

# Représentation indisponible → 406 (application/problem+json)
curl -i -H 'Accept: application/xml' http://localhost:8080/annonces/1
```

### Requêtes conditionnelles et cache

```bash
# ETag de l'annonce, puis requête conditionnelle → 304 Not Modified, sans corps
ETAG=$(curl -s -D- -o/dev/null -H 'Accept: application/json' http://localhost:8080/annonces/1 \
       | tr -d '\r' | awk '/^ETag:/{print $2}')
curl -i -H 'Accept: application/json' -H "If-None-Match: $ETAG" http://localhost:8080/annonces/1

# Les validateurs et la politique de cache sont visibles dans les en-têtes
curl -sI -H 'Accept: application/json' http://localhost:8080/annonces/1   # ETag, Last-Modified, Cache-Control, Vary
```

### Authentification (sans session)

```bash
# POST /jetons : jeton signé (corps JSON) + cookie HttpOnly
JETON=$(curl -s -X POST -H 'Content-Type: application/json' \
        -d '{"pseudo":"marie","motDePasse":"motdepasse"}' \
        http://localhost:8080/jetons | python3 -c 'import sys,json;print(json.load(sys.stdin)["jeton"])')

curl -s -H "Authorization: Bearer $JETON" -H 'Accept: application/json' http://localhost:8080/moi
```

### Écritures conditionnelles (`If-Match`)

```bash
# Sans If-Match → 428 Precondition Required
curl -i -X PATCH -H "Authorization: Bearer $JETON" -H 'Content-Type: application/json' \
     -d '{"statut":"RESERVEE"}' http://localhost:8080/annonces/1

# Avec l'ETag courant → 200 et nouvel ETag ; avec un ETag périmé → 412 Precondition Failed
ETAG=$(curl -s -D- -o/dev/null -H "Authorization: Bearer $JETON" -H 'Accept: application/json' \
       http://localhost:8080/annonces/1 | tr -d '\r' | awk '/^ETag:/{print $2}')
curl -i -X PATCH -H "Authorization: Bearer $JETON" -H "If-Match: $ETAG" \
     -H 'Content-Type: application/merge-patch+json' -d '{"statut":"RESERVEE"}' \
     http://localhost:8080/annonces/1

# Remplacement complet (PUT) d'une annonce
curl -i -X PUT -H "Authorization: Bearer $JETON" -H 'If-Match: *' -H 'Content-Type: application/json' \
     -d '{"titre":"Vélo de ville révisé","description":"Freins changés, prêt à rouler","etat":"BON_ETAT",
          "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE","motsCles":["velo"]}' \
     http://localhost:8080/annonces/1
```

### Autres exemples

```bash
# Créer une annonce publiée (201 + Location) ; les recherches sauvegardées correspondantes sont notifiées
curl -i -X POST -H "Authorization: Bearer $JETON" -H 'Content-Type: application/json' \
     -d '{"titre":"Lampe de chevet","description":"Lampe en laiton, abat-jour en lin","etat":"BON_ETAT",
          "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE",
          "motsCles":["luminaire"],"statut":"PUBLIEE"}' \
     http://localhost:8080/annonces

# Favori (idempotent), recherche sauvegardée, notifications
curl -i -X PUT -H "Authorization: Bearer $JETON" http://localhost:8080/moi/favoris/14
curl -i -X POST -H "Authorization: Bearer $JETON" -H 'Content-Type: application/json' \
     -d '{"nom":"Vélos 63","departement":"63","motsCles":["velo"]}' http://localhost:8080/moi/recherches
curl -s -H "Authorization: Bearer $JETON" -H 'Accept: application/json' 'http://localhost:8080/moi/notifications?lue=false'

# Ouvrir une conversation (201 ; 303 si elle existe déjà) puis écrire
curl -i -X POST -H "Authorization: Bearer $JETON" -H 'Content-Type: application/json' \
     -d '{"annonceId":14}' http://localhost:8080/conversations

# Marquer lus les messages reçus d'une conversation, sans répondre (204)
curl -i -X PATCH -H "Authorization: Bearer $JETON" -H 'Content-Type: application/merge-patch+json' \
     -d '{"lu":true}' http://localhost:8080/conversations/1

# Catégories (arbre à deux niveaux) ; GET /annonces?categorie={id} filtre les annonces
curl -s -H 'Accept: application/hal+json' http://localhost:8080/categories

# Signaler une annonce (201 ; 409 si votre signalement précédent est encore en attente)
curl -i -X POST -H "Authorization: Bearer $JETON" -H 'Content-Type: application/json' \
     -d '{"motif":"SPAM","description":"Annonce publiée deux fois"}' http://localhost:8080/annonces/14/signalements

# Bloquer un membre (idempotent, 204) : plus de nouvelle conversation ni de message entre vous
curl -i -X PUT -H "Authorization: Bearer $JETON" http://localhost:8080/moi/blocages/karim
```

Quand une annonce réservée pour un membre lui a été donnée (`DONNEE`), le donneur et ce
bénéficiaire peuvent chacun laisser un avis sur l'autre, une seule fois
(`POST /annonces/{id}/avis` : note de 1 à 5, commentaire facultatif).

### Photos des annonces

Chaque annonce porte jusqu'à **6 photos** (JPEG, PNG ou WebP, **2 Mo** au plus), la
première étant la photo principale. Le format est vérifié sur les octets eux-mêmes
(signature, puis en-tête : dimensions lisibles, 25 millions de pixels au plus), pas sur le
type déclaré ; la même image ajoutée deux fois à une annonce est refusée (`409`). Dans
l'interface HTML, le donneur les ajoute et les retire depuis la page de l'annonce.

```bash
# Ajouter une photo : le corps est l'image (201 + Location de l'image)
curl -i -X POST -H "Authorization: Bearer $JETON" -H 'Content-Type: image/jpeg' \
     --data-binary @velo.jpg http://localhost:8080/annonces/1/photos

# Liens « photo » (un par image, avec son type) et « photos » dans la représentation HAL
curl -s -H 'Accept: application/hal+json' http://localhost:8080/annonces/1

# L'image : immuable, donc cache long (public, max-age=86400, immutable) et 304 sur If-None-Match
curl -sI http://localhost:8080/annonces/1/photos/1

# Retrait (idempotent, 204)
curl -i -X DELETE -H "Authorization: Bearer $JETON" http://localhost:8080/annonces/1/photos/1
```

Les octets sont stockés **en base** (table `photo_contenu`), jamais sur le disque
d'une instance : toutes les instances servent les mêmes photos, sans stockage
partagé. Les photos du jeu de démonstration viennent de Wikimedia Commons, sous
licence libre ; leurs crédits sont dans
[`src/main/resources/db/demo-photos/CREDITS.md`](src/main/resources/db/demo-photos/CREDITS.md).

---

## Client en ligne de commande

Un second client, en Java, utilise la même API que l'interface HTML : il ne connaît que
l'adresse racine du serveur et **découvre le reste par les liens** (`recherche`, `jetons`,
`annonces`) et par le modèle HAL-FORMS qui décrit la création d'une annonce (adresse, champs
obligatoires, valeurs permises). Il fonctionne sans modification si le serveur change ses URL.

```bash
./scripts/build.sh                       # construit le jar (une fois)
./scripts/dons.sh aide                   # liste des commandes
./scripts/dons.sh annonces --departement 63 --mots-cles velo
./scripts/dons.sh connexion marie        # mot de passe demandé au clavier (jeton conservé)
./scripts/dons.sh publier --titre "Lampe de chevet" --description "Lampe en laiton, abat-jour en lin"     --etat BON_ETAT --code-postal 63000 --ville Clermont-Ferrand --mode-remise MAIN_PROPRE     --mots-cles luminaire,deco           # --brouillon pour ne pas publier
./scripts/dons.sh deconnexion
```

| Réglage | Rôle |
|---|---|
| `--url ADRESSE` (avant la commande) ou `DONS_URL` | serveur visé (défaut `http://localhost:8080/`) |
| `DONS_JETON_FICHIER` | fichier du jeton (défaut `~/.dons/jeton`, lecture réservée au propriétaire sous Linux et macOS) |

Codes de sortie : `0` succès, `1` erreur (serveur, réseau, annonce incomplète), `2` mauvais usage.
Le mot de passe et le jeton ne sont jamais affichés. Code : paquetage
`fr.isima.web.dons.client` ; tests : `ClientDonsTest`, `ClientDonsConnexionTest`,
`ClientDonsPublicationTest`, `CliTest`, `ClientCliTest` (serveur factice aux chemins inhabituels, pour
prouver qu'aucune URL n'est écrite en dur) et `ClientCliBoutEnBoutTest` (contre la vraie application).

## Passage en production (PostgreSQL)

Le schéma est versionné par **Flyway** et écrit en **SQL portable** : les mêmes
migrations s'appliquent à H2 (développement) et à PostgreSQL (production). Basculer ne
demande **aucune modification de code**, seulement le profil `prod` et des variables
d'environnement :

| Variable | Rôle |
|---|---|
| `SPRING_PROFILES_ACTIVE=prod` | active le profil de production |
| `BDD_URL` | `jdbc:postgresql://hote:5432/dons` |
| `BDD_UTILISATEUR`, `BDD_MOTDEPASSE` | identifiants de la base |
| `BDD_POOL` | taille du pool HikariCP (défaut 10) |
| `CLE_SECRETE` | clé de signature des jetons (≥ 32 octets, **identique sur toutes les instances**) — obligatoire : l'application refuse de démarrer avec la clé de développement |
| `PORT`, `CONTEXTE` | port d'écoute (défaut 8080), préfixe de contexte éventuel |
| `APP_NOTIFICATIONS_RATTRAPAGE_ACTIF=true` | rattrapage des notifications — sur **une seule** instance |
| `APP_NOTIFICATIONS_EMAIL_ACTIF=true` | envoie aussi chaque notification **par courriel** (désactivé par défaut : journal seulement) |
| `APP_NOTIFICATIONS_EMAIL_EXPEDITEUR`, `APP_NOTIFICATIONS_EMAIL_URL_BASE` | adresse d'expédition et adresse publique de l'application (liens du courriel) — obligatoires si le courriel est actif |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | serveur SMTP (propriétés standard `spring.mail.*`) |
| `APP_SECURITE_CONNEXIONS_MAX_ECHECS`, `..._FENETRE`, `..._BLOCAGE` | limitation des connexions : échecs tolérés (5), fenêtre de comptage (`PT10M`), durée de verrouillage (`PT5M`) |
| `APP_PROXY_ADRESSES_DE_CONFIANCE` | mandataires (adresses ou réseaux CIDR) dont les en-têtes `X-Forwarded-*` sont appliqués ; ceux de tout autre client sont retirés (défaut : boucle locale et réseaux privés) |
| `APP_CORS_ORIGINES_AUTORISEES` | origines d'un client web servi ailleurs (`https://app.exemple.fr`), jeton `Bearer` seulement ; vide par défaut : CORS désactivé |
| `APP_NOTIFICATIONS_ASYNCHRONES` | `true` par défaut : notifications et courriels hors du fil de la requête ; `false` : dans le fil |

Exemple, avec un PostgreSQL local :

```bash
createdb dons
export SPRING_PROFILES_ACTIVE=prod BDD_URL=jdbc:postgresql://localhost:5432/dons \
       BDD_UTILISATEUR=dons BDD_MOTDEPASSE=secret CLE_SECRETE="$(openssl rand -base64 48)"
java -jar target/plateforme-dons.jar
```

### Réserver une annonce pour quelqu'un

Le donneur réserve son annonce publiée pour un utilisateur précis :

```http
PATCH /annonces/42
If-Match: "…"
Content-Type: application/merge-patch+json

{"statut": "RESERVEE", "reservePour": "lucie"}
```

La réponse porte `statut: RESERVEE` et `reservePour: "lucie"`. Le bénéficiaire n'est
montré qu'au donneur et à Lucie : pour tout autre lecteur, anonyme ou connecté,
l'annonce est seulement `RESERVEE`, sans `reservePour`. Lucie reçoit une
notification `ANNONCE_RESERVEE` (et un courriel si l'envoi est actif) une fois la
transaction validée. Repasser l'annonce à `PUBLIEE` efface le bénéficiaire ; `DONNEE` le
conserve. Erreurs : `422` si le bénéficiaire est le donneur, si l'annonce est déjà
réservée, ou si `reservePour` est donné sans `"statut": "RESERVEE"` ; `404` si le pseudo
n'existe pas ; `409` si l'annonce n'est pas publiée. Depuis le navigateur, la page de
l'annonce propose un champ « Réserver pour… » à côté du bouton de réservation (sans
pseudo, l'annonce est réservée sans bénéficiaire, comme avant).

### Limitation des tentatives de connexion

Les échecs d'authentification sont comptés **par pseudo + adresse** : au bout de 5 échecs en
10 minutes, cette combinaison est refusée pendant 5 minutes, même avec le bon mot de passe.
La règle s'applique à `POST /jetons` **et** à HTTP Basic (tous deux vérifient un mot de passe).

- API : `429 Too Many Requests`, en-tête `Retry-After` (secondes), `application/problem+json`
  de type `/documentation/erreurs/trop-de-tentatives` ;
- navigateur : retour au formulaire de connexion avec un message ;
- un succès remet le compteur à zéro ; les pseudos inconnus sont comptés comme les autres
  (la réponse ne révèle donc pas si un compte existe).

Derrière le reverse proxy, l'adresse comptée est celle du client, lue dans `X-Forwarded-For`,
mais seulement si la requête vient d'un mandataire de confiance (`APP_PROXY_ADRESSES_DE_CONFIANCE`) ;
nginx remplace l'en-tête envoyé par le client au lieu de le compléter. Un client ne peut donc
pas changer d'adresse à chaque essai : sur la pile à deux instances, 12 essais portant 12
`X-Forwarded-For` différents donnent `429` dès le 11e (5 échecs comptés par instance).

Limites assumées : les compteurs sont **en mémoire et propres à chaque instance** (avec N instances
derrière le répartiteur, un attaquant dispose de N fois plus d'essais ; un compteur partagé,
par exemple dans Redis, serait la suite logique) ; un attaquant qui dispose réellement de
nombreuses adresses n'est pas arrêté par cette seule protection.

### Supervision

| Point d'accès | Accès | Contenu |
|---|---|---|
| `/actuator/health`, `.../liveness`, `.../readiness` | public | sondes du répartiteur, sans détail |
| `/actuator/info` | public | nom et version |
| `/actuator/metrics`, `/actuator/metrics/{nom}` | rôle `ADMIN` | mémoire, requêtes HTTP (`http.server.requests`), pool HikariCP… |

Aucun autre point d'accès n'est exposé (`env`, `beans`, `heapdump`… donnent `404`). Derrière
nginx, `/dons/actuator/` n'est en outre accessible que depuis le réseau interne. Le rôle
`ADMIN` ne s'attribue qu'en base (en profil `dev`, depuis la console H2) ; il vaut dès la
requête suivante, sans reconnexion :

```sql
INSERT INTO utilisateur_role (utilisateur_id, role) SELECT id, 'ADMIN' FROM utilisateur WHERE pseudo = 'marie';
```

Le même rôle donne accès à la modération et à la gestion des catégories (`POST /categories`,
`PUT /categories/{id}`). Retenir un signalement (`PATCH /signalements/{id}`) retire l'annonce
visée ou suspend le membre visé : son compte n'est plus accepté et ses jetons sont invalidés.
Un compte suspendu se réactive en base seulement (`UPDATE utilisateur SET actif = TRUE …`).

En profil `prod`, les journaux sont écrits en JSON, une ligne par événement, au format ECS
(Elastic Common Schema) : un collecteur (Elasticsearch, Loki, Graylog…) les lit sans
expression régulière.

### Vérification de la répartition de charge et test de charge

Mesuré avec `docker-compose.prod.yml` (PostgreSQL + 2 instances + nginx), sur un seul poste
où le générateur de charge, nginx, les instances et la base se partagent les mêmes cœurs.
nginx ajoute l'en-tête `X-Instance` (instance qui a répondu) et `X-Cache-Statut`.

```bash
./scripts/build.sh && export CLE_SECRETE="$(openssl rand -base64 48)"
docker compose -f docker-compose.prod.yml up -d
java scripts/charge/Charge.java --utilisateurs 50 --duree 30     # JDK 21, sans dépendance
```

Le scénario de chaque utilisateur virtuel : liste, détail, recherche (anonymes, donc cacheables)
puis `/moi` avec un jeton (jamais mis en cache). Il rapporte débit, p50/p95/p99, codes HTTP,
répartition par instance et statuts du cache.

| Constat | Résultat |
|---|---|
| Répartition (200 requêtes non cacheables) | 100 / 100 entre les deux instances |
| Même jeton sur les deux instances (20 requêtes `/moi`) | 20 × 200 : aucune session à répliquer |
| Une instance arrêtée | toutes les requêtes restent en 200 (rejouées sur l'autre instance) |
| 50 utilisateurs, 30 s, 2 instances (JVM chaudes) | 1 981 req/s, p50 7 ms, p95 106 ms, p99 172 ms, 0 erreur ; 7 454 / 7 454 requêtes par instance |
| Part servie par le cache nginx | ≈ 75 % des requêtes (`HIT`) ; `/moi` toujours transmis (`BYPASS`) |
| 50 utilisateurs, 30 s, 1 instance | 2 275 req/s, p50 6 ms, p95 80 ms, 0 erreur |

À lire avec prudence :

- **Pas de gain avec 2 instances ici** : tout tourne sur la même machine, les deux instances se
  disputent les mêmes cœurs. Le test prouve la répartition, l'absence d'état et la tolérance à
  la panne, pas le gain de débit d'une vraie montée en charge (qui demande des machines distinctes).
- **Premier lancement à froid** : avec `max_fails=3, fail_timeout=10s` et un délai de connexion de 2 s,
  un pic de 50 connexions simultanées sur des JVM non chauffées a fait écarter les deux instances
  (4 réponses 502 sur 50 168). `deploiement/nginx.conf` est maintenant plus tolérant
  (`max_fails=6, fail_timeout=5s`, délai de connexion 5 s) : même test depuis une base neuve,
  1 490 req/s, 0 erreur. Le débit à froid est plus bas qu'à chaud (1 981 req/s).
- Le goulot est `/moi` (non cacheable, accès base) : p50 66 ms contre 5 ms pour les pages en cache.

### Notifications par courriel

Chaque notification (nouvelle annonce correspondant à une recherche sauvegardée, nouveau
message, réservation) est **toujours enregistrée** et consultable sur `/moi/notifications`. Avec
`APP_NOTIFICATIONS_EMAIL_ACTIF=true`, un courriel en texte brut est en plus envoyé au
destinataire, avec un lien vers l'annonce ou la conversation. L'interrupteur de
notifications du compte et celui de la recherche restent respectés.

Notifications et courriels sont produits **hors du fil de la requête**, une fois sa
transaction validée, par un fil dédié : la requête n'attend ni l'enregistrement des
notifications ni l'envoi des courriels, et un serveur SMTP lent ne la retarde plus
(connexion, lecture et écriture bornées à 5 s). Les notifications sont traitées une à une,
dans l'ordre des validations ; à l'arrêt d'une instance, celles qui attendent encore sont
enregistrées avant la fermeture de la base (30 s au plus).

Une panne du serveur SMTP est journalisée mais n'annule ni la publication ni la
notification. L'application refuse de démarrer si le courriel est actif sans adresse
d'expédition, sans adresse publique ou sans serveur SMTP.

### Démonstration : 2 instances derrière nginx

```bash
./scripts/build.sh
export CLE_SECRETE="$(openssl rand -base64 48)"
docker compose -f docker-compose.prod.yml up
# → http://localhost:8080/dons/
```

`docker-compose.prod.yml` démarre PostgreSQL, **deux instances** de l'application et
**nginx** (`deploiement/nginx.conf`, commenté) : répartition sans affinité de session,
en-têtes `X-Forwarded-*` (hôte, schéma, préfixe `/dons`), cache partagé qui respecte
les en-têtes de l'application et n'est jamais utilisé pour une requête authentifiée.
nginx pose lui-même tous les en-têtes `X-Forwarded-*` (il remplace ceux du client) et ferme
sans réponse la connexion d'un hôte inconnu ; les instances n'appliquent ces en-têtes que
pour un mandataire de confiance. Le rapport détaille les vérifications faites sur cette pile.

---

## Tests

```bash
./scripts/test.sh      # 735 tests ; rapport de couverture : target/site/jacoco/index.html
```

Sans Docker, les 24 tests des sept classes `…PostgresqlTest` sont signalés comme ignorés
(*skipped*), pas en échec (Testcontainers journalise alors `Could not find a valid Docker
environment`, ce qui est attendu) ; la CI GitHub, qui dispose de Docker, les exécute.

| Niveau | Paquetage | Exemples |
|---|---|---|
| Unitaires (sans Spring) | `unitaire/` | jeton HMAC, ETag, normalisation des mots-clés, zones, services (Mockito) |
| Dépôts (`@DataJpaTest`) | `depot/` | un test par critère de recherche, contraintes SQL (catégories, signalements, avis, blocages, notifications), schéma validé contre Flyway, migration V7 sur une base déjà remplie |
| Tranches web (`@WebMvcTest`) | `web/` | représentations HAL/HTML, affordances selon les droits, négociation, erreurs |
| Fonctionnels (`@SpringBootTest`) | `fonctionnel/` | parcours complet, requêtes et écritures conditionnelles (dont 409 concurrent), cache, autorisations, absence de session, reverse proxy, en-têtes de sécurité, CORS, hypermédia, notifications asynchrones et arrêt, supervision, catégories, modération, avis, blocages, créations simultanées sans doublon |
| Sur un vrai PostgreSQL (Testcontainers) | `…PostgresqlTest` (`depot/`, `fonctionnel/`) | parcours complet, migrations et recherche (casse, accents, jokers), contraintes du modèle, reprise de V7, signalements, notifications et hiérarchie des catégories en concurrence, sur PostgreSQL 17, l'image de `docker-compose.prod.yml` |

Couverture : **94,6 %** des lignes et 80,7 % des branches ; le seuil de **80 %** des lignes
est vérifié par `verify` sur chaque paquetage `service` et `web`.

---

## Organisation du code

```
src/main/java/fr/isima/web/dons/
├── config/      sécurité sans état, négociation de contenu, cache, JPA, propriétés
├── domaine/     entités, énumérations, invariants (cycle de vie, lot, conversation,
│                catégories, signalements, avis, blocages)
├── depot/       Spring Data JPA ; SpecificationsAnnonce = l'unique implémentation du filtrage
├── service/     règles métier, autorisations, transactions, événements, notifications
├── securite/    jeton signé HMAC-SHA256, filtre, point d'entrée et refus négociés
└── web/         un contrôleur par ressource (HTML + HAL), assembleurs, erreurs RFC 9457
src/main/resources/
├── db/migration/          V1 schéma, V2 mots-clés, V3 photos, V4 réservation,
│                          V5 conversations des lots conservées, V6 catégories,
│                          suspension, lecture des messages, empreinte des photos,
│                          signalements, avis, blocages, V7 contraintes d'intégrité
│                          (tous profils)
├── db/migration-dev/      V900 jeu de démonstration, V901 ses photos, V902 ses
│                          catégories, V903 sa reprise V7 (profil dev)
├── db/demo-photos/        photos du jeu de démonstration et leurs crédits
└── templates/, static/    vues Thymeleaf, une feuille de style
```

La conception détaillée (schéma d'URL, représentations, codes de statut, cache,
passage à l'échelle) est décrite dans le rapport (`RAPPORT.pdf`, source `RAPPORT.md`).
Ses schémas sont écrits en Mermaid (affichés par GitLab) et remplacés par leur
version TikZ (`docs/rapport/`) lors de la production du PDF :

```bash
pandoc RAPPORT.md -o RAPPORT.pdf --toc --number-sections \
       -V geometry:margin=2.2cm -V lang=fr --pdf-engine=xelatex \
       -H docs/rapport/en-tete.tex -B docs/rapport/page-de-garde.tex \
       --lua-filter docs/rapport/filtre-pdf.lua
```
