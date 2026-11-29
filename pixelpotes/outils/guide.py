"""Illustrations carrées (320 x 320) des 7 pages du guide du serveur. Utilise les dessins des nouveautés du site.
Usage : python3 outils/guide.py /chemin/vers/pixel-potes/scripts"""
import sys
from pathlib import Path
sys.path.insert(0, sys.argv[1] if len(sys.argv) > 1 else '/home/claude/pixel-potes/scripts')
from illustrations import nouvelle, perso, arbre, bloc, carte_ui, etiquette, police
from PIL import ImageDraw

SORTIE = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/pixelpotes/textures/gui/guide'


def garder(im, nom, x=160):
    im.crop((x, 0, x + 320, 320)).save(SORTIE / f'{nom}.png')


def bienvenue():
    im, d = nouvelle()
    for k, c in enumerate([(91, 209, 107), (255, 138, 61), (255, 92, 138)]):
        perso(d, 180 + k * 95, c)
    etiquette(d, 172, 20, 'SURVIE ENTRE POTES', fond=(91, 209, 107), couleur=(11, 26, 14))
    garder(im, 'bienvenue')


def chantier():
    im, d = nouvelle()
    for y in range(4):
        for x in range(5):
            bloc(d, 330 + x * 20, 160 + y * 20, (143, 143, 143) if y > 1 else None, fantome=y <= 1)
    d = carte_ui(im, (172, 40, 310, 160))
    d.text((186, 52), 'À RÉCOLTER', font=police(14), fill=(255, 138, 61))
    for k, (c, n) in enumerate([((143, 143, 143), '412'), ((74, 47, 24), '30'), ((190, 220, 240), '12')]):
        bloc(d, 186, 78 + k * 26, c, 18)
        d.rounded_rectangle([212, 84 + k * 26, 260, 90 + k * 26], 3, fill=(120, 130, 145))
        d.text((270, 79 + k * 26), n, font=police(14), fill=(255, 138, 61))
    garder(im, 'chantier')


def plans():
    im, d = nouvelle()
    d = carte_ui(im, (176, 70, 470, 230), fond=(14, 17, 24))
    for k in range(3):
        x = 196 + k * 90
        d.rounded_rectangle([x, 92, x + 74, 160], 8, fill=(36, 40, 50), outline=(255, 138, 61) if k == 0 else None, width=3)
        for j in range(3):
            bloc(d, x + 14 + j * 16, 120 - j * 8, (143, 143, 143), 16)
        d.rounded_rectangle([x, 168, x + 60 - k * 8, 176], 4, fill=(120, 130, 145))
    # fichier glissé dans la fenêtre
    d.polygon([(330, 18), (372, 18), (386, 32), (386, 78), (330, 78)], fill=(245, 245, 250))
    d.polygon([(372, 18), (372, 32), (386, 32)], fill=(200, 205, 215))
    d.rectangle([338, 50, 378, 60], fill=(255, 138, 61))
    etiquette(d, 172, 20, 'GALERIE', fond=(255, 138, 61), couleur=(42, 20, 4))
    garder(im, 'plans')


def evenements():
    im, d = nouvelle(nuit=True)
    for k, c in enumerate([(91, 209, 107), (245, 197, 66)]):
        perso(d, 190 + k * 170, c, nuit=True)
    bloc(d, 290, 200, (180, 120, 60), 40)
    etiquette(d, 172, 20, 'CE SOIR 21 H', fond=(91, 209, 107), couleur=(11, 26, 14))
    garder(im, 'evenements')


def camera():
    im, d = nouvelle()
    perso(d, 280, (60, 110, 210))
    d.rectangle([276, 76, 363, 123], outline=(255, 92, 138), width=4)
    d.rectangle([280, 80, 359, 119], fill=(201, 154, 130))
    d.ellipse([288, 86, 298, 96], fill=(255, 64, 96))
    etiquette(d, 172, 20, 'EN DIRECT', fond=(255, 92, 138), couleur=(42, 6, 20))
    garder(im, 'camera')


def journal():
    im, d = nouvelle()
    arbre(d, 400)
    d = carte_ui(im, (180, 40, 400, 220), fond=(22, 25, 34))
    d.rounded_rectangle([196, 56, 384, 140], 8, fill=(126, 178, 232))
    d.rectangle([196, 120, 384, 140], fill=(96, 170, 66))
    for k in range(3):
        d.rounded_rectangle([196, 152 + k * 20, 384 - k * 50, 162 + k * 20], 4, fill=(245, 197, 66) if k == 0 else (90, 96, 108))
    garder(im, 'journal')


def durabilite():
    im, d = nouvelle()
    perso(d, 390, (91, 209, 107))
    d = carte_ui(im, (176, 50, 360, 190))
    for k, (part, c) in enumerate([(0.9, (91, 209, 107)), (0.55, (245, 197, 66)), (0.15, (232, 77, 77))]):
        y = 70 + k * 40
        bloc(d, 192, y, (124, 196, 255), 22)
        d.rounded_rectangle([226, y + 8, 340, y + 14], 3, fill=(50, 56, 68))
        d.rounded_rectangle([226, y + 8, 226 + int(114 * part), y + 14], 3, fill=c)
    garder(im, 'durabilite')


def petits_plus():
    im, d = nouvelle()
    arbre(d, 360)
    d = carte_ui(im, (176, 30, 300, 150), fond=(14, 17, 24))
    d.rectangle([190, 44, 286, 136], fill=(96, 150, 70))
    d.rectangle([230, 60, 250, 120], fill=(126, 178, 232))
    d.polygon([(238, 86), (244, 98), (232, 98)], fill=(255, 255, 255))
    # tombe
    d.rectangle([420, 190, 450, 239], fill=(130, 130, 135))
    d.rectangle([414, 200, 456, 208], fill=(130, 130, 135))
    garder(im, 'petits_plus')


for f in (bienvenue, chantier, plans, evenements, camera, journal, durabilite, petits_plus):
    f()
print('ok')
