#!/usr/bin/env bash
# Lance tous les tests (unitaires, dépôts, tranches web, fonctionnels) et vérifie
# la couverture (JaCoCo, ≥ 80 % des lignes des paquetages service et web).
# Rapport de couverture : target/site/jacoco/index.html
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -B verify "$@"
