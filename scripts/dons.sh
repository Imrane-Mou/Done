#!/usr/bin/env bash
# Client en ligne de commande de la plateforme de dons : « scripts/dons.sh aide » pour l'usage.
#   DONS_URL             adresse du serveur (défaut http://localhost:8080/) ; l'option --url la remplace
#   DONS_JETON_FICHIER   fichier où est conservé le jeton (défaut ~/.dons/jeton)
# Utilise le jar construit par scripts/build.sh.
set -euo pipefail
racine="$(cd "$(dirname "$0")/.." && pwd)"
jar="$racine/target/plateforme-dons.jar"
if [[ ! -f "$jar" ]]; then
    echo "Jar introuvable : lancez d'abord ./scripts/build.sh" >&2
    exit 1
fi
exec java -cp "$jar" -Dloader.main=fr.isima.web.dons.client.ClientCli \
    org.springframework.boot.loader.launch.PropertiesLauncher "$@"
