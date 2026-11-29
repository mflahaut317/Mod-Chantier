"""Illustrations du guide (320 x 320) rendues avec les vraies textures de Minecraft.
Usage : python3 outils/guide_mc.py <dossier assets/minecraft/textures>"""
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import rendu_mc as mc
from rendu_mc import Scene, ciel, skin, joueur, objet, tex

SORTIE = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/pixelpotes/textures/gui/guide'
POLICE = str(Path(__file__).resolve().parent.parent / 'src/main/resources/assets/pixelpotes/font/montserrat_gras.ttf')
W = 960


def police(t):
    return ImageFont.truetype(POLICE, t)


def ile(sc, n=2, bas=-1):
    for x in range(-n, n + 1):
        for z in range(-n, n + 1):
            sc.bloc(x, bas, z, 'dirt', cote='grass_block_side', haut='grass_block_top')
            sc.bloc(x, bas - 1, z, 'dirt')


def arbre(sc, x, z, h=3, feuilles='oak_leaves', tronc='oak_log'):
    for y in range(h):
        sc.bloc(x, y, z, tronc, haut=tronc + '_top')
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            sc.bloc(x + dx, h, z + dz, feuilles)
            if abs(dx) + abs(dz) < 2:
                sc.bloc(x + dx, h + 1, z + dz, feuilles)


def carte(im, box, rayon=22, fond=(14, 17, 24, 225), bord=(255, 255, 255, 40)):
    calque = Image.new('RGBA', im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(calque)
    x0, y0, x1, y1 = box
    ombre = Image.new('RGBA', im.size, (0, 0, 0, 0))
    ImageDraw.Draw(ombre).rounded_rectangle([x0 + 6, y0 + 12, x1 + 6, y1 + 12], rayon, fill=(0, 0, 0, 120))
    im.alpha_composite(ombre.filter(ImageFilter.GaussianBlur(14)))
    d.rounded_rectangle(box, rayon, fill=fond, outline=bord, width=3)
    im.alpha_composite(calque)
    return ImageDraw.Draw(im)


def pastille(d, x, y, texte, fond, couleur=(11, 26, 14), t=30):
    f = police(t)
    l = d.textlength(texte, font=f)
    d.rounded_rectangle([x, y, x + l + 36, y + t + 24], 14, fill=fond)
    d.text((x + 18, y + 10), texte, font=f, fill=couleur)


def finir(im, nom):
    # léger vignettage, puis réduction
    v = Image.new('L', im.size, 0)
    ImageDraw.Draw(v).ellipse([-W * 0.25, -W * 0.25, W * 1.25, W * 1.25], fill=255)
    v = v.filter(ImageFilter.GaussianBlur(120))
    noir = Image.new('RGBA', im.size, (0, 0, 0, 90))
    noir.putalpha(Image.eval(v, lambda a: 90 - a * 90 // 255))
    im.alpha_composite(noir)
    im.convert('RGB').resize((320, 320), Image.LANCZOS).save(SORTIE / f'{nom}.png')


def bienvenue():
    sc = Scene(W, W, s=100, oy=W * 0.5)
    ile(sc)
    for x in range(-2, 0):
        for y in range(0, 2):
            sc.bloc(x, y, -2, 'oak_planks')
    sc.bloc(-2, 0, -1, 'crafting_table', cote='crafting_table_front', haut='crafting_table_top', face='crafting_table_side')
    arbre(sc, 2, -2)
    joueur(sc, -1, 0, 1, skin('steve'))
    joueur(sc, 0.3, 0, 0.2, skin('alex'))
    joueur(sc, 1.4, 0, 1.2, skin('kai'))
    im = sc.rendre(ciel(W, W))
    d = ImageDraw.Draw(im)
    pastille(d, 40, 40, 'SURVIE ENTRE POTES', (91, 209, 107))
    finir(im, 'bienvenue')


def chantier():
    sc = Scene(W, W, s=100, oy=W * 0.52)
    ile(sc)
    # mur en pierre taillée à moitié construit, le reste en fantôme bleu
    for x in range(-2, 3):
        for y in range(0, 3):
            pose = y < 1 or (y == 1 and x < 1)
            if pose:
                sc.bloc(x, y, -2, 'stone_bricks')
            else:
                sc.bloc(x, y, -2, 'light_blue_stained_glass', opacite=0.55)
    for z in range(-1, 2):
        sc.bloc(-2, 0, z, 'stone_bricks')
        for y in (1, 2):
            sc.bloc(-2, y, z, 'light_blue_stained_glass', opacite=0.55)
    joueur(sc, 0.8, 0, 0.8, skin('steve'))
    im = sc.rendre(ciel(W, W))
    d = carte(im, (40, 40, 400, 330))
    d.text((70, 66), 'À RÉCOLTER', font=police(30), fill=(255, 138, 61))
    for k, (nom, n) in enumerate((('stone_bricks', '412'), ('oak_planks', '30'), ('glass', '12'))):
        y = 120 + k * 66
        im.alpha_composite(tex(nom).resize((44, 44), Image.NEAREST), (70, y))
        d.text((130, y + 4), {'stone_bricks': 'Pierre', 'oak_planks': 'Planches', 'glass': 'Verre'}[nom], font=police(30), fill=(220, 226, 232))
        d.text((300, y + 4), n, font=police(30), fill=(255, 138, 61))
    finir(im, 'chantier')


def mini_build(nom_bloc, toit):
    sc = Scene(220, 220, s=26, oy=120)
    for x in range(-1, 2):
        for z in range(-1, 2):
            sc.bloc(x, -1, z, 'dirt', cote='grass_block_side', haut='grass_block_top')
    for x in range(-1, 2):
        for y in range(0, 2):
            sc.bloc(x, y, -1, nom_bloc)
    for z in range(0, 2):
        for y in range(0, 2):
            sc.bloc(-1, y, z, nom_bloc)
    for x in range(-1, 2):
        for z in range(-1, 2):
            sc.bloc(x, 2, z, toit)
    return sc.rendre(Image.new('RGBA', (220, 220), (40, 46, 58, 255)))


def plans():
    sc = Scene(W, W, s=92, oy=W * 0.66)
    ile(sc)
    for x in range(-2, 2):
        for y in range(0, 2):
            sc.bloc(x, y, -2, 'bricks')
    for z in range(-1, 2):
        for y in range(0, 2):
            sc.bloc(-2, y, z, 'bricks')
    joueur(sc, 0.8, 0, 0.8, skin('alex'))
    im = sc.rendre(ciel(W, W))
    d = carte(im, (40, 40, 920, 360))
    d.text((70, 62), 'GALERIE DU SERVEUR', font=police(30), fill=(255, 138, 61))
    for k, (b, t) in enumerate((('oak_planks', 'spruce_planks'), ('stone_bricks', 'deepslate_tiles'), ('bricks', 'spruce_planks'))):
        x = 70 + k * 285
        vign = mini_build(b, t).resize((250, 220), Image.LANCZOS)
        m = Image.new('L', vign.size, 0)
        ImageDraw.Draw(m).rounded_rectangle([0, 0, 249, 219], 16, fill=255)
        im.paste(vign, (x, 110), m)
        if k == 0:
            ImageDraw.Draw(im).rounded_rectangle([x - 4, 106, x + 253, 333], 18, outline=(255, 138, 61), width=6)
    finir(im, 'plans')


def evenements():
    sc = Scene(W, W, s=100, oy=W * 0.52)
    ile(sc)
    for x, z in ((-2, -2), (2, -2), (-2, 2)):
        sc.bloc(x, 0, z, 'spruce_planks')
    sc.bloc(-1, 0, -1, 'hay_block_side', haut='hay_block_top')   # joueur déguisé en bloc
    joueur(sc, 0.8, 0, 0, skin('steve'))
    joueur(sc, -0.6, 0, 1.2, skin('zuri'))
    nuit = ciel(W, W, (14, 18, 46), (44, 52, 98))
    dn = ImageDraw.Draw(nuit)
    import random
    r = random.Random(3)
    for _ in range(90):
        x, y = r.randrange(W), r.randrange(int(W * 0.55))
        dn.rectangle([x, y, x + 3, y + 3], fill=(235, 235, 255, 255))
    im = sc.rendre(nuit)
    # ambiance nocturne sur la scène
    ImageDraw.Draw(im)
    voile = Image.new('RGBA', im.size, (20, 24, 70, 70))
    im.alpha_composite(voile)
    d = ImageDraw.Draw(im)
    pastille(d, 40, 40, 'CE SOIR · CACHE-CACHE', (91, 209, 107))
    finir(im, 'evenements')


def camera():
    sc = Scene(W, W, s=170, oy=W * 0.7, ox=W * 0.33)
    for x in range(-1, 1):
        for z in range(-1, 1):
            sc.bloc(x, -1, z, 'dirt', cote='grass_block_side', haut='grass_block_top')
    # tête webcam : visage dessiné en photo floutée (dégradé chair, liseré rose)
    cam = Image.new('RGBA', (64, 64), (201, 154, 130, 255))
    dc = ImageDraw.Draw(cam)
    dc.ellipse([14, 6, 50, 50], fill=(226, 186, 160, 255))
    dc.rectangle([12, 2, 52, 16], fill=(70, 48, 36, 255))
    dc.ellipse([22, 24, 28, 30], fill=(40, 30, 30, 255))
    dc.ellipse([36, 24, 42, 30], fill=(40, 30, 30, 255))
    dc.arc([24, 32, 40, 44], 20, 160, fill=(150, 70, 70, 255), width=3)
    dc.rectangle([0, 0, 63, 63], outline=(255, 92, 138, 255), width=4)
    joueur(sc, -0.5, 0, -0.5, skin('steve'), tete=cam)
    im = sc.rendre(ciel(W, W))
    # aperçu de la webcam (comme l'écran « Ma caméra »)
    d = carte(im, (560, 120, 920, 470))
    apercu = Image.new('RGBA', (300, 260), (70, 80, 96, 255))
    da = ImageDraw.Draw(apercu)
    da.rectangle([0, 170, 300, 260], fill=(52, 60, 74, 255))
    da.ellipse([95, 40, 205, 160], fill=(226, 186, 160, 255))
    da.chord([85, 20, 215, 120], 180, 360, fill=(70, 48, 36, 255))
    da.ellipse([60, 170, 240, 330], fill=(60, 110, 200, 255))
    da.ellipse([122, 92, 134, 104], fill=(40, 30, 30, 255))
    da.ellipse([166, 92, 178, 104], fill=(40, 30, 30, 255))
    da.arc([130, 110, 170, 140], 20, 160, fill=(150, 70, 70, 255), width=4)
    m = Image.new('L', apercu.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, 299, 259], 16, fill=255)
    im.paste(apercu, (590, 150), m)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([606, 166, 760, 206], 10, fill=(0, 0, 0, 160))
    d.ellipse([620, 180, 634, 194], fill=(255, 64, 96))
    d.text((644, 172), 'EN DIRECT', font=police(24), fill=(255, 255, 255))
    d.rounded_rectangle([590, 150, 889, 409], 16, outline=(255, 92, 138), width=5)
    pastille(d, 40, 40, 'TA CAMÉRA', (255, 92, 138), (42, 6, 20))
    finir(im, 'camera')


def journal():
    sc = Scene(W, W, s=78, oy=W * 0.5)
    ile(sc)
    arbre(sc, -1, -1, 3)
    joueur(sc, 1, 0, 1, skin('noor'))
    im = sc.rendre(ciel(W, W, (255, 170, 120), (255, 220, 170)))
    # souvenir façon polaroïd
    vign = sc.rendre(ciel(W, W, (255, 170, 120), (255, 220, 170))).resize((300, 300), Image.LANCZOS).crop((0, 30, 300, 230))
    d = carte(im, (520, 500, 920, 840), fond=(250, 248, 240, 255), bord=(255, 255, 255, 255))
    im.paste(vign.convert('RGB'), (570, 530))
    d = ImageDraw.Draw(im)
    d.text((570, 752), 'Jour 12 · notre arbre', font=police(28), fill=(60, 50, 30))
    pastille(d, 40, 40, 'JOURNAL', (245, 197, 66), (40, 28, 0))
    finir(im, 'journal')


def durabilite():
    sc = Scene(W, W, s=100, oy=W * 0.56)
    ile(sc)
    for x in range(-2, 3):
        sc.bloc(x, 0, -2, 'stone')
        sc.bloc(x, 1, -2, 'stone')
    joueur(sc, 0, 0, 1, skin('steve'))
    im = sc.rendre(ciel(W, W))
    d = carte(im, (500, 560, 920, 860))
    for k, (o, part, c) in enumerate((('diamond_pickaxe', 0.9, (91, 209, 107)), ('iron_axe', 0.5, (245, 197, 66)), ('diamond_sword', 0.14, (232, 77, 77)))):
        y = 590 + k * 86
        im.alpha_composite(objet(o, 64), (530, y))
        d.rounded_rectangle([616, y + 24, 890, y + 40], 8, fill=(50, 56, 68))
        d.rounded_rectangle([616, y + 24, 616 + int(274 * part), y + 40], 8, fill=c)
    finir(im, 'durabilite')


def petits_plus():
    sc = Scene(W, W, s=100, oy=W * 0.54)
    ile(sc)
    arbre(sc, 2, -2)
    sc.bloc(-2, 0, 0, 'barrel_side', haut='barrel_top')
    sc.bloc(-1, 0, 2, 'cobblestone')
    sc.bloc(-1, 1, 2, 'cobblestone')
    joueur(sc, 0.6, 0, 0.6, skin('sunny'))
    im = sc.rendre(ciel(W, W))
    # minimap ronde en haut à gauche
    carte_ronde = sc.rendre(Image.new('RGBA', (W, W), (96, 150, 70, 255))).resize((200, 200), Image.LANCZOS)
    m = Image.new('L', (200, 200), 0)
    ImageDraw.Draw(m).ellipse([0, 0, 199, 199], fill=255)
    d = ImageDraw.Draw(im)
    d.ellipse([34, 34, 246, 246], fill=(14, 17, 24, 255))
    im.paste(carte_ronde, (40, 40), m)
    d.polygon([(140, 122), (154, 156), (126, 156)], fill=(255, 255, 255))
    finir(im, 'petits_plus')


if __name__ == '__main__':
    for f in (bienvenue, chantier, plans, evenements, camera, journal, durabilite, petits_plus):
        f()
        print(f.__name__)
