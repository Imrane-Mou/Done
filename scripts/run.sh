#!/usr/bin/env bash
# Lance l'application en profil « dev » : base H2 en mémoire + jeu de démonstration.
#   http://localhost:8080/        (variable PORT pour changer de port)
# Si le jar a déjà été construit (scripts/build.sh), il est utilisé directement.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f target/plateforme-dons.jar ]]; then
    exec java -jar target/plateforme-dons.jar --spring.profiles.active=dev "$@"
fi
exec ./mvnw -B spring-boot:run -Dspring-boot.run.profiles=dev "$@"
