#!/bin/bash
# Installe une carte téléchargée (zip d'un monde Minecraft) comme carte d'événement, en une commande :
#
#   ~/installer-carte.sh <lien du zip (MediaFire ou direct)> <monde> <nom de la carte> <jeu>
#   ex. : ~/installer-carte.sh https://www.mediafire.com/file/xxx/MCWolf.zip/file loupgarou village loupgarou
#
# <monde> doit exister dans le mod Événements (data/evenements/dimension/<monde>.json) : arene, hideseek, loupgarou.
# <jeu> : cachecache ou loupgarou.
# Le monde (dimension principale du zip) est copié dans world/dimensions/evenements/<monde>/.
# Au démarrage suivant, le mod ajoute la carte tout seul (point de départ = point d'apparition du monde d'origine,
# à corriger en jeu avec /event carte ajouter <nom> si besoin). Termine par ~/maj-serveur.sh --forcer.
set -euo pipefail

LIEN=${1:?lien du zip manquant}
MONDE=${2:?monde manquant (ex. loupgarou)}
NOM=${3:?nom de la carte manquant (ex. village)}
JEU=${4:-cachecache}
SERVEUR=~/survie
NIVEAU=$(grep -E '^level-name=' "$SERVEUR/server.properties" 2>/dev/null | cut -d= -f2- || true)
NIVEAU=${NIVEAU:-world}
DEST="$SERVEUR/$NIVEAU/dimensions/evenements/$MONDE"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

if [ -d "$DEST/region" ]; then
    echo "Le monde « $MONDE » a déjà une carte ($DEST). Rien n'a été changé."
    exit 1
fi

# 1. Téléchargement (MediaFire : on récupère le vrai lien sur la page)
if [[ "$LIEN" == *mediafire.com* ]]; then
    DIRECT=$(curl -fsSL -A "Mozilla/5.0" "$LIEN" | grep -oE 'https://download[0-9]*\.mediafire\.com/[^"]+' | head -1 || true)
    [ -n "$DIRECT" ] || { echo "Lien MediaFire introuvable sur la page."; exit 1; }
    LIEN=$DIRECT
fi
echo "Téléchargement…"
curl -fL -A "Mozilla/5.0" --progress-bar "$LIEN" -o "$TMP/carte.zip"
command -v unzip >/dev/null || sudo apt-get install -y unzip >/dev/null
unzip -q "$TMP/carte.zip" -d "$TMP/x"

# 2. Le monde : le dossier qui contient level.dat et region/
SOURCE=$(find "$TMP/x" -name level.dat -printf '%h\n' | while read -r d; do [ -d "$d/region" ] && echo "$d"; done | head -1)
[ -n "$SOURCE" ] || { echo "Aucun monde (level.dat + region/) dans le zip."; exit 1; }
echo "Monde trouvé : ${SOURCE#$TMP/x/}"

# 3. Point d'apparition du monde d'origine (level.dat)
SPAWN=$(python3 - "$SOURCE/level.dat" <<'EOF'
import gzip, re, struct, sys
d = gzip.open(sys.argv[1]).read()
def entier(nom):
    m = re.search(b'\x03' + struct.pack('>H', len(nom)) + nom, d)
    return struct.unpack('>i', d[m.end():m.end() + 4])[0] if m else None
x, y, z = entier(b'SpawnX'), entier(b'SpawnY'), entier(b'SpawnZ')
if x is None:  # format récent : spawn { pos: [I; x, y, z] }
    m = re.search(b'\x0b\x00\x03pos\x00\x00\x00\x03', d)
    x, y, z = struct.unpack('>iii', d[m.end():m.end() + 12]) if m else (0, 64, 0)
print(f"{x + 0.5},{y},{z + 0.5},0")
EOF
)
echo "Point de départ : $SPAWN"

# 4. Copie (le monde n'est pas encore chargé par le serveur : pas besoin de l'arrêter pour ça)
mkdir -p "$DEST"
for D in region entities poi; do
    [ -d "$SOURCE/$D" ] && cp -r "$SOURCE/$D" "$DEST/"
done
cat > "$DEST/carte.properties" <<EOF
nom=$NOM
jeu=$JEU
depart=$SPAWN
EOF
chmod -R u+rwX "$DEST"
echo "Carte « $NOM » copiée dans le monde « $MONDE » ($(du -sh "$DEST" | cut -f1))."

# 5. Mods à jour + redémarrage : la carte apparaît dans l'écran des événements
~/maj-serveur.sh --forcer
