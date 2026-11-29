#!/usr/bin/env python3
"""Remet une zone du monde (des chunks) telle qu'elle était dans une sauvegarde, sans toucher au reste.

  python3 restaurer-zone.py <sauvegarde.tar.gz> <x1> <z1> <x2> <z2> [marge_en_chunks] [--entites]

x1 z1 x2 z2 : deux coins de la zone en coordonnées de blocs (F3). Par défaut seulement les blocs ;
avec --entites, seulement les animaux, montures et objets au sol de la zone (dossier entities/),
remis comme dans la sauvegarde (ceux présents maintenant dans la zone sont remplacés, pas doublés).
LE SERVEUR DOIT ÊTRE ARRÊTÉ. Les fichiers remplacés sont gardés à côté en « .avant-restauration ».
"""
import os
import shutil
import struct
import sys
import tarfile
import time

MONDE = os.environ.get('MONDE', os.path.expanduser('~/survie/world'))
# Dossier des blocs du monde principal : nouveau rangement (Minecraft 26) puis l'ancien
DOSSIERS = ['dimensions/minecraft/overworld/region', 'region']


def dossier_region():
    if ENTITES:
        return dossier_entites()
    for d in DOSSIERS:
        if os.path.isdir(os.path.join(MONDE, d)):
            return d
    sys.exit(f'Dossier des régions introuvable dans {MONDE} (cherché : {", ".join(DOSSIERS)}).')


def lire_chunks(octets):
    """Renvoie {index: octets bruts (longueur + compression + données)} d'un fichier .mca."""
    chunks = {}
    if len(octets) < 8192:
        return chunks
    for i in range(1024):
        loc = struct.unpack('>I', octets[i * 4:i * 4 + 4])[0]
        decalage, secteurs = (loc >> 8) * 4096, loc & 0xFF
        if decalage == 0 or secteurs == 0 or decalage + 5 > len(octets):
            continue
        longueur = struct.unpack('>I', octets[decalage:decalage + 4])[0]
        chunks[i] = octets[decalage:decalage + 4 + longueur]
    return chunks


ENTITES = '--entites' in sys.argv


def dossier_entites():
    for d in ('dimensions/minecraft/overworld/entities', 'entities'):
        if os.path.isdir(os.path.join(MONDE, d)):
            return d
    sys.exit(f'Dossier des entités introuvable dans {MONDE}.')


def horodatages_de(octets, chunks):
    if len(octets) < 8192:
        return {}
    return {i: struct.unpack('>I', octets[4096 + i * 4:4100 + i * 4])[0] for i in chunks}


def ecrire(chemin, chunks, horodatages):
    entete = bytearray(8192)
    corps = bytearray()
    secteur = 2
    for i in range(1024):
        if i not in chunks:
            continue
        brut = chunks[i]
        n = (len(brut) + 4095) // 4096
        entete[i * 4:i * 4 + 4] = struct.pack('>I', (secteur << 8) | n)
        entete[4096 + i * 4:4096 + i * 4 + 4] = struct.pack('>I', horodatages.get(i, int(time.time())))
        corps += brut + bytes(n * 4096 - len(brut))
        secteur += n
    temporaire = chemin + '.tmp'
    with open(temporaire, 'wb') as f:
        f.write(entete + corps)
    os.replace(temporaire, chemin)


def main():
    args = [a for a in sys.argv[1:] if a != '--entites']
    if len(args) < 5:
        print(__doc__)
        sys.exit(1)
    archive = args[0]
    x1, z1, x2, z2 = (int(float(v)) for v in args[1:5])
    marge = int(args[5]) if len(args) > 5 else 1
    cx1, cx2 = min(x1, x2) // 16 - marge, max(x1, x2) // 16 + marge
    cz1, cz2 = min(z1, z2) // 16 - marge, max(z1, z2) // 16 + marge
    print(f'Zone remise : blocs X {cx1 * 16} à {cx2 * 16 + 15}, Z {cz1 * 16} à {cz2 * 16 + 15}')
    par_region = {}
    for cx in range(cx1, cx2 + 1):
        for cz in range(cz1, cz2 + 1):
            par_region.setdefault((cx >> 5, cz >> 5), []).append((cx & 31) + (cz & 31) * 32)
    relatif = dossier_region()
    print(('Entités' if ENTITES else 'Régions') + ' du monde :', os.path.join(MONDE, relatif))
    with tarfile.open(archive) as tar:
        membres = tar.getmembers()
        for (rx, rz), index in par_region.items():
            nom = f'r.{rx}.{rz}.mca'
            # monde principal uniquement : <monde>/<dossier des régions>/r.x.z.mca (pas le Nether, l'End ni les événements)
            membre = next((m for m in membres
                           if m.name.lstrip('./').split('/', 1)[-1] == relatif + '/' + nom), None)
            if membre is None:
                print(f'{nom} : absent de la sauvegarde, ignoré.')
                continue
            ancien = lire_chunks(tar.extractfile(membre).read())
            chemin = os.path.join(MONDE, relatif, nom)
            actuel_octets = open(chemin, 'rb').read() if os.path.exists(chemin) else b''
            actuel = lire_chunks(actuel_octets)
            horodatages = horodatages_de(actuel_octets, actuel)
            remis = 0
            for i in index:
                if i not in ancien:
                    continue
                if ancien[i][4] & 0x80:
                    print(f'  un chunk trop gros (fichier .mcc) est laissé tel quel.')
                    continue
                actuel[i] = ancien[i]
                horodatages[i] = int(time.time())
                remis += 1
            if os.path.exists(chemin):
                shutil.copy2(chemin, chemin + '.avant-restauration')
            ecrire(chemin, actuel, horodatages)
            print(f'{nom} : {remis} chunk(s) remis comme dans la sauvegarde.')
    print('Terminé. Tu peux redémarrer le serveur.')


if __name__ == '__main__':
    main()
