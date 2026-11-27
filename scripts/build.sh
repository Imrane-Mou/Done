#!/usr/bin/env bash
# Construit le jar exécutable target/plateforme-dons.jar (tests compris).
# Seul prérequis : un JDK 21 ou plus récent (Maven est téléchargé par le wrapper).
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -B clean package "$@"
echo "Jar exécutable : $(pwd)/target/plateforme-dons.jar"
