# Plateforme de dons

TP Web Serveur — ISIMA — Yannick Loiseau.

Binôme : _<À COMPLÉTER : Prénom NOM 1, Prénom NOM 2>_

Application Web de dons d'objets entre particuliers : annonces, recherche et
filtrage, recherches sauvegardées avec notifications, favoris, lots et
messagerie interne. Interface HTML rendue côté serveur et API hypermédia
(HAL / HAL-FORMS) sur les mêmes URL, par négociation de contenu.

## Versions

| Élément | Version |
|---|---|
| Spring Boot | **3.5.16** (dernière version stable de la branche 3.x) |
| Java (cible de compilation) | 21 (`maven.compiler.release=21`) |
| Maven (via le wrapper `mvnw`) | 3.9.16 |

> start.spring.io ne propose plus que Spring Boot 4.x : le squelette 3.x a donc été
> écrit à la main (parent `spring-boot-starter-parent:3.5.16`) et le wrapper généré
> avec `mvn wrapper:wrapper`.

## Prérequis

Un JDK 21 ou plus récent. **Ni Maven ni base de données à installer** : le wrapper
`mvnw` télécharge Maven, et la base H2 est embarquée en développement.

## Démarrage rapide

```bash
./mvnw verify                                             # compiler et tester
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev     # lancer en développement
```

L'application écoute sur <http://localhost:8080/>.

_Documentation complète (scripts, comptes de démonstration, exemples `curl`,
bascule PostgreSQL) : à venir._
