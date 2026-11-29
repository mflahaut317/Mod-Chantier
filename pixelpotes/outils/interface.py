"""
Génère l'interface de base de Minecraft au style Pixel Potes (verre sombre, accent vert), en haute définition (x4).
Les images vont dans pixelpotes/src/main/resources/assets/minecraft/textures/gui/ : le mod les livre à tous les joueurs.

Usage : python3 outils/interface.py <dossier des textures vanilla gui>
(les textures vanilla servent seulement à retrouver la place des cases dans les conteneurs).
"""
import json
import os
import sys
from collections import deque
from pathlib import Path
from PIL import Image, ImageDraw

K = 4             # résolution finale : 4 pixels d'image par pixel d'interface
SS = 4            # suréchantillonnage pour des arrondis lisses
SORTIE = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/minecraft/textures/gui'
VANILLA = Path(sys.argv[1]) if len(sys.argv) > 1 else None

VERT = (91, 209, 107)
VERRE = (14, 17, 24)
BLANC = (255, 255, 255)


class Dessin:
    """Comme ImageDraw, mais chaque forme est fondue par-dessus (ImageDraw remplace les pixels, même translucides).
    d.brut sert à effacer (remplacement direct)."""

    def __init__(self, im):
        self.im = im
        self.brut = ImageDraw.Draw(im)

    def __getattr__(self, nom):
        def faire(*args, **kw):
            boite = None
            if nom in ('rounded_rectangle', 'rectangle', 'ellipse'):
                (x0, y0), (x1, y1) = (args[0][0], args[0][1]), (args[0][2], args[0][3])
                boite = (max(0, int(x0) - 2), max(0, int(y0) - 2), min(self.im.width, int(x1) + 3), min(self.im.height, int(y1) + 3))
            else:
                pts = args[0]
                xs = [q[0] for q in pts]; ys = [q[1] for q in pts]
                m = int(kw.get('width', 1)) + 2
                boite = (max(0, int(min(xs)) - m), max(0, int(min(ys)) - m),
                         min(self.im.width, int(max(xs)) + m + 1), min(self.im.height, int(max(ys)) + m + 1))
            ox, oy = boite[0], boite[1]
            couche = Image.new('RGBA', (boite[2] - ox, boite[3] - oy), (0, 0, 0, 0))
            dc = ImageDraw.Draw(couche)
            if nom in ('rounded_rectangle', 'rectangle', 'ellipse'):
                a = args[0]
                args = ([a[0] - ox, a[1] - oy, a[2] - ox, a[3] - oy],) + args[1:]
            else:
                args = ([(q[0] - ox, q[1] - oy) for q in args[0]],) + args[1:]
            getattr(dc, nom)(*args, **kw)
            self.im.alpha_composite(couche, (ox, oy))
        return faire


def toile(w, h):
    """Image de travail suréchantillonnée (w, h en pixels d'interface)."""
    im = Image.new('RGBA', (w * K * SS, h * K * SS), (0, 0, 0, 0))
    return im, Dessin(im)


def u(v):
    return v * K * SS


def finir(im, chemin, mcmeta=None):
    w, h = im.size
    im = im.resize((w // SS, h // SS), Image.LANCZOS)
    p = SORTIE / chemin
    p.parent.mkdir(parents=True, exist_ok=True)
    im.save(p)
    if mcmeta is not None:
        (p.parent / (p.name + '.mcmeta')).write_text(json.dumps(mcmeta, indent=2))


def rect(d, x, y, w, h, r, fond=None, bord=None, ep=1.0):
    d.rounded_rectangle([u(x), u(y), u(x + w) - 1, u(y + h) - 1], radius=u(r), fill=fond,
                        outline=bord, width=max(1, int(u(ep))) if bord else 0)


def neuf(w, h, bordure):
    return {"gui": {"scaling": {"type": "nine_slice", "width": w, "height": h, "border": bordure}}}


# ---------------------------------------------------------------- HUD

def hud():
    # Barre d'objets : bandeau de verre, 9 cases douces (chaque case = 20 px, l'objet est dessiné à +3)
    im, d = toile(182, 22)
    rect(d, 0, 0, 182, 22, 5, VERRE + (215,), BLANC + (30,), 0.5)
    for i in range(9):
        rect(d, 2 + 20 * i, 2, 18, 18, 3.5, BLANC + (14,), BLANC + (22,), 0.5)
    finir(im, 'sprites/hud/hotbar.png')
    # Case choisie : contour vert lumineux
    im, d = toile(24, 23)
    for k, a in ((0.0, 50), (0.5, 90)):
        rect(d, k, k, 24 - 2 * k, 23 - 2 * k, 5, None, VERT + (a,), 0.5)
    rect(d, 1, 1, 22, 21, 4.5, VERT + (40,), VERT + (255,), 1.2)
    finir(im, 'sprites/hud/hotbar_selection.png')
    for cote in ('left', 'right'):
        im, d = toile(29, 24)
        x = 0 if cote == 'left' else 7
        rect(d, x, 1, 22, 22, 5, VERRE + (215,), BLANC + (30,), 0.5)
        rect(d, x + 2, 3, 18, 18, 3.5, BLANC + (14,), BLANC + (22,), 0.5)
        finir(im, f'sprites/hud/hotbar_offhand_{cote}.png')
    # Barre d'expérience
    im, d = toile(182, 5)
    rect(d, 0, 1.75, 182, 1.5, 0.75, (0, 0, 0, 150))
    finir(im, 'sprites/hud/experience_bar_background.png')
    im, d = toile(182, 5)
    rect(d, 0, 1.75, 182, 1.5, 0.75, VERT + (255,))
    finir(im, 'sprites/hud/experience_bar_progress.png')


def coeur_forme(d, ox, oy, s, fond, bord, moitie=False, ep=0.9):
    """Cœur arrondi dans un carré de 9 px (ox, oy en pixels d'interface)."""
    import math
    pts = []
    for i in range(200):
        t = math.pi * 2 * i / 200
        x = 16 * math.sin(t) ** 3
        y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((u(ox + 4.5 + x / 17 * 4.3 * s), u(oy + 4.7 + y / 17 * 4.3 * s)))
    if moitie:
        gauche = [p for p in pts if p[0] <= u(ox + 4.5)]
        d.polygon(gauche + [(u(ox + 4.5), u(oy + 8.6)), (u(ox + 4.5), u(oy + 2))], fill=fond)
    elif fond:
        d.polygon(pts, fill=fond)
    if bord:
        d.line(pts + [pts[0]], fill=bord, width=int(u(ep)))


COEURS = {
    '': ((232, 77, 77), (255, 150, 150)), 'poisoned': ((132, 184, 64), (190, 230, 120)),
    'withered': ((52, 52, 58), (120, 120, 130)), 'frozen': ((140, 205, 245), (220, 245, 255)),
    'absorbing': ((245, 197, 66), (255, 235, 150)), 'vehicle': ((255, 110, 140), (255, 180, 200)),
}


def coeurs():
    dossier = VANILLA / 'sprites/hud/heart' if VANILLA else None
    noms = sorted(p.stem for p in dossier.glob('*.png')) if dossier else []
    for nom in noms:
        parts = nom.split('_')
        clignote = 'blinking' in parts
        moitie = 'half' in parts
        conteneur = 'container' in parts
        sorte = next((p for p in parts if p in COEURS), '')
        coul, clair = COEURS[sorte]
        im, d = toile(9, 9)
        if conteneur:
            coeur_forme(d, 0, 0, 1.0, (0, 0, 0, 150), (255, 255, 255, 200 if clignote else 70), ep=0.7)
        else:
            c = clair if clignote else coul
            coeur_forme(d, 0, 0, 1.0, c + (255,), None, moitie)
            # reflet
            d.ellipse([u(2), u(2.2), u(3.6), u(3.6)], fill=(255, 255, 255, 110))
            if 'hardcore' in parts:
                coeur_forme(d, 0, 0, 1.0, None, (255, 255, 255, 120), ep=0.4)
        finir(im, f'sprites/hud/heart/{nom}.png')


def nourriture():
    """Cuisse de poulet classique, redessinée en haute définition."""
    for nom in ('food_empty', 'food_full', 'food_half', 'food_empty_hunger', 'food_full_hunger', 'food_half_hunger'):
        faim = nom.endswith('hunger')
        viande = ((120, 150, 60), (150, 180, 80), (95, 120, 45)) if faim else ((184, 132, 88), (157, 109, 67), (97, 60, 27))
        sauce = (150, 170, 70) if faim else (212, 42, 42)
        im, d = toile(9, 9)
        if nom.startswith('food_empty'):
            # contour seul, comme le fond vide du jeu
            d.ellipse([u(1), u(1), u(6.3), u(5.6)], outline=(0, 0, 0, 170), width=int(u(1.1)), fill=(0, 0, 0, 90))
            d.line([(u(5.2), u(5)), (u(7.6), u(7.6))], fill=(0, 0, 0, 170), width=int(u(1.3)))
        else:
            # os en bas à droite
            d.line([(u(5), u(5)), (u(7.4), u(7.4))], fill=(240, 232, 205, 255), width=int(u(1.2)))
            d.ellipse([u(6.6), u(6.6), u(8.4), u(8.4)], fill=(255, 247, 220, 255))
            # viande
            d.ellipse([u(1), u(1), u(6.3), u(5.6)], fill=viande[2] + (255,))
            d.ellipse([u(1.2), u(1.1), u(6.0), u(5.0)], fill=viande[1] + (255,))
            d.ellipse([u(1.6), u(1.3), u(5.0), u(3.9)], fill=viande[0] + (255,))
            d.ellipse([u(1.6), u(1.4), u(3.2), u(3.0)], fill=sauce + (255,))
            d.ellipse([u(2.0), u(1.7), u(2.6), u(2.3)], fill=(255, 220, 200, 200))
            if nom.startswith('food_half'):
                # moitié : la partie droite est retirée
                d.brut.rectangle([u(4.5), 0, u(9), u(9)], fill=(0, 0, 0, 0))
        finir(im, f'sprites/hud/{nom}.png')


def armure():
    for nom, plein in (('armor_full', 1), ('armor_half', 0.5), ('armor_empty', 0)):
        im, d = toile(9, 9)
        forme = [(1, 1.5), (3.2, 1), (4.5, 2), (5.8, 1), (8, 1.5), (8, 4), (6.8, 4), (6.8, 8), (2.2, 8), (2.2, 4), (1, 4)]
        pts = [(u(x), u(y)) for x, y in forme]
        if plein == 0:
            d.polygon(pts, fill=(0, 0, 0, 90), outline=(0, 0, 0, 170))
        else:
            d.polygon(pts, fill=(215, 222, 232, 255), outline=(120, 128, 140, 255))
            d.polygon([(u(2.2), u(2)), (u(4), u(2.4)), (u(4), u(7.3)), (u(2.8), u(7.3))], fill=(245, 248, 252, 255))
            if plein == 0.5:
                d.brut.rectangle([u(4.5), 0, u(9), u(9)], fill=(0, 0, 0, 0))
                d.polygon([(u(4.5), u(2)), (u(5.8), u(1)), (u(8), u(1.5)), (u(8), u(4)), (u(6.8), u(4)), (u(6.8), u(8)), (u(4.5), u(8))],
                          fill=(0, 0, 0, 90))
        finir(im, f'sprites/hud/{nom}.png')


# ---------------------------------------------------------------- widgets

def widgets():
    def bouton(nom, fond, bord, ep=0.6, lueur=None):
        im, d = toile(200, 20)
        if lueur:
            rect(d, 0, 0, 200, 20, 5, None, lueur, 0.8)
        rect(d, 0.5, 0.5, 199, 19, 4.5, fond, bord, ep)
        finir(im, f'sprites/widget/{nom}.png', neuf(200, 20, 5))
    bouton('button', BLANC + (16,), BLANC + (40,))
    bouton('button_highlighted', VERT + (48,), VERT + (255,), 0.8, VERT + (60,))
    bouton('button_disabled', BLANC + (6,), BLANC + (14,))
    for suffixe, fond in (('', (0, 0, 0, 120)), ('_highlighted', (0, 0, 0, 140))):
        im, d = toile(200, 20)
        rect(d, 0.5, 0.5, 199, 19, 4.5, fond, (VERT + (255,)) if suffixe else BLANC + (35,), 0.6)
        finir(im, f'sprites/widget/text_field{suffixe}.png', neuf(200, 20, 5))
        im, d = toile(200, 20)
        rect(d, 0.5, 0.5, 199, 19, 4.5, (0, 0, 0, 110), BLANC + (35,) if not suffixe else VERT + (160,), 0.6)
        rect(d, 6, 9, 188, 2, 1, BLANC + (40,))
        finir(im, f'sprites/widget/slider{suffixe}.png', neuf(200, 20, 5))
        im, d = toile(8, 20)
        rect(d, 0.5, 2, 7, 16, 3.5, (255, 255, 255, 255) if suffixe else (225, 230, 236, 255), VERT + (255,) if suffixe else None, 1)
        finir(im, f'sprites/widget/slider_handle{suffixe}.png', neuf(8, 20, 3))
    # Barres de défilement des listes
    im, d = toile(6, 32)
    rect(d, 1, 0, 4, 32, 2, BLANC + (110,))
    finir(im, 'sprites/widget/scroller.png', neuf(6, 32, 3))
    im, d = toile(6, 32)
    rect(d, 1, 0, 4, 32, 2, (0, 0, 0, 90))
    finir(im, 'sprites/widget/scroller_background.png', neuf(6, 32, 3))
    # Infobulles : fond sombre, liseré vert
    im, d = toile(100, 100)
    rect(d, 3, 3, 94, 94, 5, (10, 14, 20, 242))
    finir(im, 'sprites/tooltip/background.png', neuf(100, 100, 9))
    im, d = toile(100, 100)
    rect(d, 3, 3, 94, 94, 5, None, VERT + (220,), 0.6)
    m = json.loads(json.dumps(neuf(100, 100, 10)))
    m['gui']['scaling']['stretch_inner'] = True
    finir(im, 'sprites/tooltip/frame.png', m)


def fonds():
    """Fonds des listes d'options et des menus : sombres et unis (plus de terre)."""
    for nom, a in (('menu_background.png', 235), ('inworld_menu_background.png', 170),
                   ('menu_list_background.png', 200), ('inworld_menu_list_background.png', 120)):
        im = Image.new('RGBA', (16, 16), (12, 15, 21, a))
        im.save(SORTIE / nom)
    for nom in ('header_separator.png', 'footer_separator.png', 'inworld_header_separator.png', 'inworld_footer_separator.png'):
        im = Image.new('RGBA', (32, 2), (0, 0, 0, 0))
        dd = ImageDraw.Draw(im)
        dd.line([(0, 0 if 'header' in nom else 1), (31, 0 if 'header' in nom else 1)], fill=(255, 255, 255, 40))
        im.save(SORTIE / nom)


# ---------------------------------------------------------------- conteneurs

def cases(px, w, h):
    """Cases de 18 x 18 : bord haut-gauche 55, intérieur 139, bord bas-droite 255."""
    trouvees = []
    for y in range(h - 17):
        for x in range(w - 17):
            if px[x, y][:3] != (55, 55, 55) or px[x, y][3] == 0:
                continue
            if px[x + 1, y + 1][:3] != (139, 139, 139) or px[x + 16, y + 16][:3] != (139, 139, 139):
                continue
            if px[x + 17, y + 17][:3] != (255, 255, 255) or px[x + 17, y][:3] != (139, 139, 139):
                continue
            if px[x, y + 17][:3] != (139, 139, 139):
                continue
            trouvees.append((x, y))
    return trouvees


def conteneur(chemin):
    src = Image.open(VANILLA / chemin).convert('RGBA')
    w, h = src.size
    px = src.load()
    # La grande forme opaque = le panneau (les petits morceaux à part restent tels quels)
    vu = [[False] * h for _ in range(w)]
    formes = []
    for y in range(h):
        for x in range(w):
            if px[x, y][3] == 0 or vu[x][y]:
                continue
            q = deque([(x, y)]); vu[x][y] = True; pts = []
            while q:
                a, b = q.popleft(); pts.append((a, b))
                for c, e in ((a + 1, b), (a - 1, b), (a, b + 1), (a, b - 1)):
                    if 0 <= c < w and 0 <= e < h and not vu[c][e] and px[c, e][3] > 0:
                        vu[c][e] = True; q.append((c, e))
            formes.append(pts)
    formes.sort(key=len, reverse=True)
    panneau = set(formes[0]) if formes else set()
    xs = [p[0] for p in panneau]; ys = [p[1] for p in panneau]
    bx0, by0, bx1, by1 = min(xs), min(ys), max(xs) + 1, max(ys) + 1
    les_cases = cases(px, w, h)
    dans_case = set()
    for (x, y) in les_cases:
        for a in range(x, x + 18):
            for b in range(y, y + 18):
                dans_case.add((a, b))

    im, d = toile(w, h)
    # panneau de verre arrondi
    rect(d, bx0, by0, bx1 - bx0, by1 - by0, 6, (17, 20, 28, 238), BLANC + (34,), 0.5)
    # détails du dessin d'origine (flèches, cadres, zones noires…) recolorés, sans le fond gris ni les cases
    detail = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    dp = detail.load()
    recolore = {(198, 198, 198): None, (255, 255, 255): (255, 255, 255, 26), (85, 85, 85): (0, 0, 0, 90),
                (55, 55, 55): (0, 0, 0, 110), (139, 139, 139): (255, 255, 255, 18), (0, 0, 0): (6, 8, 12, 220)}
    for (x, y) in panneau:
        if (x, y) in dans_case:
            continue
        # contour d'origine du panneau (biseau) : remplacé par le liseré arrondi
        if x - bx0 < 4 or bx1 - x <= 4 or y - by0 < 4 or by1 - y <= 4:
            continue
        c = px[x, y]
        n = recolore.get(c[:3], c)
        if n is not None:
            dp[x, y] = n
    # pièces hors panneau (gardées pour l'interface du jeu)
    for forme in formes[1:]:
        for (x, y) in forme:
            dp[x, y] = px[x, y]
    detail = detail.resize((w * K * SS, h * K * SS), Image.NEAREST)
    im.alpha_composite(detail)
    d = Dessin(im)
    for (x, y) in les_cases:
        rect(d, x + 0.5, y + 0.5, 17, 17, 3.2, (255, 255, 255, 16), (255, 255, 255, 30), 0.5)
    finir(im, chemin)


# ---------------------------------------------------------------- livre de recettes

def coller(im, src, boite, x, y, garder=lambda c: True):
    """Colle les pixels d'origine (agrandis net) d'une zone du dessin vanilla."""
    z = src.crop(boite).convert('RGBA')
    pz = z.load()
    for a in range(z.width):
        for b in range(z.height):
            if not garder(pz[a, b]):
                pz[a, b] = (0, 0, 0, 0)
    z = z.resize((z.width * K * SS, z.height * K * SS), Image.NEAREST)
    im.alpha_composite(z, (int(u(x)), int(u(y))))


def gris(c):
    return c[3] == 0 or (abs(c[0] - c[1]) < 8 and abs(c[1] - c[2]) < 8)


def livre_recettes():
    rb = VANILLA / 'sprites/recipe_book'
    # Panneau : verre sombre arrondi, zone de liste plus sombre, loupe d'origine
    src = Image.open(VANILLA / 'recipe_book.png').convert('RGBA')
    im, d = toile(256, 256)
    rect(d, 1, 1, 147, 166, 6, (17, 20, 28, 238), BLANC + (34,), 0.5)
    rect(d, 7, 7, 135, 153, 4.5, (0, 0, 0, 70), BLANC + (14,), 0.5)
    coller(im, src, (8, 11, 26, 30), 8, 11, lambda c: not gris(c) or (c[3] > 0 and c[0] < 40))
    finir(im, 'recipe_book.png')
    # Onglets de catégories (dépassent à gauche du panneau)
    for nom, choisi in (('tab', False), ('tab_selected', True)):
        im, d = toile(35, 27)
        rect(d, 0.5, 0.5, 34 + (3 if choisi else 0), 26, 5,
             (24, 28, 38, 245) if choisi else (14, 17, 24, 225), VERT + (255,) if choisi else BLANC + (30,), 0.8 if choisi else 0.5)
        if choisi:
            rect(d, 0.5, 6, 1.6, 15, 0.8, VERT + (255,))
        finir(im, f'sprites/recipe_book/{nom}.png')
    # Filtre « seulement ce que je peux fabriquer » : pastille, coche verte ou croix grise + icône d'origine
    for prefixe in ('', 'furnace_'):
        for etat in ('enabled', 'disabled'):
            for survol in ('', '_highlighted'):
                nom = f'{prefixe}filter_{etat}{survol}'
                v = Image.open(rb / f'{nom}.png').convert('RGBA')
                im, d = toile(26, 16)
                on = etat == 'enabled'
                rect(d, 0.5, 0.5, 25, 15, 4, VERT + (60 if on else 0,) if on else (0, 0, 0, 120),
                     (VERT + (255,)) if (on or survol) else BLANC + (35,), 0.6)
                if on:
                    d.line([(u(3.2), u(8)), (u(5.4), u(10.4)), (u(9.6), u(5.4))], fill=VERT + (255,), width=int(u(1.3)), joint='curve')
                else:
                    for a, b in (((3.6, 5.6), (8.4, 10.4)), ((8.4, 5.6), (3.6, 10.4))):
                        d.line([(u(a[0]), u(a[1])), (u(b[0]), u(b[1]))], fill=(232, 77, 77, 230), width=int(u(1.2)))
                coller(im, v, (12, 1, 25, 15), 12, 1, lambda c: not gris(c) or c[0] < 60)
                finir(im, f'sprites/recipe_book/{nom}.png')
    # Cases de recettes
    for nom, fond, bord in (('slot_craftable', BLANC + (18,), BLANC + (40,)), ('slot_uncraftable', (232, 77, 77, 40), (232, 77, 77, 170)),
                            ('slot_many_craftable', BLANC + (18,), BLANC + (40,)), ('slot_many_uncraftable', (232, 77, 77, 40), (232, 77, 77, 170))):
        im, d = toile(25, 25)
        if 'many' in nom:
            rect(d, 2.5, 2.5, 22, 22, 4, fond, bord, 0.5)
            rect(d, 0.5, 0.5, 22, 22, 4, (17, 20, 28, 255), None)
            rect(d, 0.5, 0.5, 22, 22, 4, fond, bord, 0.5)
        else:
            rect(d, 0.5, 0.5, 24, 24, 4.5, fond, bord, 0.5)
        finir(im, f'sprites/recipe_book/{nom}.png')
    # Bouton du livre (dans l'inventaire) : verre + livre d'origine
    for survol in ('', '_highlighted'):
        v = Image.open(rb / f'button{survol}.png').convert('RGBA')
        im, d = toile(20, 18)
        rect(d, 0.5, 0.5, 19, 17, 4, (14, 17, 24, 225) if not survol else VERT + (50,), VERT + (255,) if survol else BLANC + (40,), 0.6)
        coller(im, v, (2, 2, 18, 16), 2, 2, lambda c: c[3] > 0 and (c[1] > c[0] + 12 or min(c[:3]) > 200 or max(c[:3]) < 50))
        finir(im, f'sprites/recipe_book/button{survol}.png')
    # Flèches de pages
    for sens in ('forward', 'backward'):
        for survol in ('', '_highlighted'):
            im, d = toile(12, 17)
            pts = [(3.5, 3.5), (8.5, 8.5), (3.5, 13.5)] if sens == 'forward' else [(8.5, 3.5), (3.5, 8.5), (8.5, 13.5)]
            d.line([(u(a), u(b)) for a, b in pts], fill=(VERT if survol else (220, 225, 232)) + (255,), width=int(u(1.6)), joint='curve')
            finir(im, f'sprites/recipe_book/page_{sens}{survol}.png')
    # Bulle des variantes de recette
    im, d = toile(32, 32)
    rect(d, 0.5, 0.5, 31, 31, 4, (10, 14, 20, 245), VERT + (200,), 0.6)
    finir(im, 'sprites/recipe_book/overlay_recipe.png', neuf(32, 32, 4))
    # Boutons « placer la recette » dans la bulle : verre + grille / flamme d'origine
    for prefixe in ('crafting', 'furnace'):
        for etat in ('', '_disabled'):
            for survol in ('', '_highlighted'):
                nom = f'{prefixe}_overlay{etat}{survol}'
                if not (rb / f'{nom}.png').exists():
                    continue
                v = Image.open(rb / f'{nom}.png').convert('RGBA')
                im, d = toile(24, 24)
                rect(d, 0.5, 0.5, 23, 23, 4.5, (VERT + (45,)) if survol else BLANC + (16,),
                     (VERT + (255,)) if survol else ((232, 77, 77, 170) if etat else BLANC + (40,)), 0.6)
                if prefixe == 'crafting':
                    for i in (1, 2):
                        d.line([(u(4 + 16 * i / 3), u(5)), (u(4 + 16 * i / 3), u(19))], fill=BLANC + (60,), width=int(u(0.5)))
                        d.line([(u(5), u(4 + 16 * i / 3)), (u(19), u(4 + 16 * i / 3))], fill=BLANC + (60,), width=int(u(0.5)))
                else:
                    coller(im, v, (3, 3, 21, 21), 3, 3, lambda c: not gris(c))
                finir(im, f'sprites/recipe_book/{nom}.png')


CONTENEURS = ['container/inventory.png', 'container/generic_54.png', 'container/crafting_table.png',
              'container/furnace.png', 'container/blast_furnace.png', 'container/smoker.png',
              'container/shulker_box.png', 'container/dispenser.png', 'container/hopper.png',
              'container/brewing_stand.png', 'container/crafter.png',
              'container/creative_inventory/tab_items.png', 'container/creative_inventory/tab_inventory.png',
              'container/creative_inventory/tab_item_search.png']


# ---------------------------------------------------------------- TrashSlot (case poubelle)
# Ses images sont aussi dans l'espace « minecraft » : elles passent par le pack intégré « interface »,
# chargé au-dessus des mods, sinon l'ordre des mods déciderait qui gagne.
PACK = Path(__file__).resolve().parent.parent / 'src/main/resources/resourcepacks/interface/assets/minecraft/textures'


def poubelle():
    global SORTIE
    garde, SORTIE = SORTIE, PACK
    PANNEAU = (17, 20, 28, 238)
    # nom : (largeur, hauteur, case x, case y, côté collé au panneau, coin aligné)
    formes = {'slot_default': (28, 28, 5, 5, None, None)}
    for cote, (w, h, cx, cy) in {'top': (32, 25, 7, 5), 'bottom': (32, 25, 7, 2),
                                  'left': (25, 31, 5, 6), 'right': (25, 31, 2, 6)}.items():
        coins = ('left', 'right') if cote in ('top', 'bottom') else ('top', 'bottom')
        formes[f'slot_attach_{cote}'] = (w, h, cx, cy, cote, None)
        for c in coins:
            formes[f'slot_attach_{cote}_{c}'] = (w, h, cx, cy, cote, c)
    for nom, (w, h, cx, cy, cote, coin) in formes.items():
        im, d = toile(w, h)
        # tuile de verre arrondie (posée contre le panneau, même style que lui)
        rect(d, 0, 0, w, h, 6, PANNEAU, BLANC + (34,), 0.5)
        rect(d, cx + 0.5, cy + 0.5, 17, 17, 3.2, (255, 255, 255, 16), (255, 255, 255, 30), 0.5)
        finir(im, f'trashslot_gui/{nom}.png')
    # Icône de la case : poubelle claire (rouge quand l'objet ne pourra pas être récupéré)
    for nom, coul in (('trashslot', (200, 208, 218, 170)), ('trashslot_danger', (232, 77, 77, 230))):
        im, d = toile(16, 16)
        rect(d, 3, 4, 10, 1.4, 0.7, coul)
        rect(d, 6.2, 2.6, 3.6, 1.6, 0.7, None, coul, 0.7)
        d.polygon([(u(4), u(6)), (u(12), u(6)), (u(11.2), u(14)), (u(4.8), u(14))], fill=coul)
        for x in (6.3, 8, 9.7):
            d.line([(u(x), u(7.5)), (u(x), u(12.5))], fill=(17, 20, 28, 200), width=int(u(0.7)))
        finir(im, f'gui/sprites/container/slot/{nom}.png')
    SORTIE = garde


def symbole_fermer():
    """Croix du bouton de fermeture du kit (blanche, teintée par le jeu)."""
    from PIL import Image, ImageDraw
    im = Image.new('RGBA', (256, 256), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for a, b in (((56, 56), (200, 200)), ((200, 56), (56, 200))):
        d.line([a, b], fill=(255, 255, 255, 255), width=30)
        for x, y in (a, b):
            d.ellipse([x - 15, y - 15, x + 15, y + 15], fill=(255, 255, 255, 255))
    p = SORTIE.parents[2] / 'pixelpotes/textures/gui/kit/symboles/fermer.png'
    im.resize((64, 64), Image.LANCZOS).save(p)


def onglets_creatif():
    """Onglets du mode créatif (26 x 32) : choisi = même verre que le panneau, collé à lui, liseré vert ;
    autres = verre plus sombre, un peu plus courts. Haut et bas (bas = retourné). Curseur de défilement 12 x 15."""
    PANNEAU = (17, 20, 28, 238)
    for choisi in (True, False):
        for i in range(1, 8):
            im, d = toile(26, 32)
            haut = 0 if choisi else 2
            fond = PANNEAU if choisi else (10, 12, 17, 225)
            # arrondi seulement en haut : on prolonge sous le bas
            rect(d, 0.5, haut, 25, 32 - haut + 8, 6, fond, BLANC + (34 if choisi else 22,), 0.5)
            if choisi:
                rect(d, 5, haut + 1.2, 16, 1.6, 0.8, VERT + (255,))
            dessus = im
            finir(dessus, f'sprites/container/creative_inventory/tab_top_{"selected" if choisi else "unselected"}_{i}.png')
            im, d = toile(26, 32)
            rect(d, 0.5, -8, 25, 32 - haut + 8, 6, fond, BLANC + (34 if choisi else 22,), 0.5)
            if choisi:
                rect(d, 5, 32 - haut - 2.8, 16, 1.6, 0.8, VERT + (255,))
            finir(im, f'sprites/container/creative_inventory/tab_bottom_{"selected" if choisi else "unselected"}_{i}.png')
    for nom, c in (('scroller', (225, 230, 236, 255)), ('scroller_disabled', (90, 96, 108, 255))):
        im, d = toile(12, 15)
        rect(d, 1, 0.5, 10, 14, 4, c)
        finir(im, f'sprites/container/creative_inventory/{nom}.png')


def scale2x(im):
    """Agrandissement x2 qui garde le dessin pixel art (EPX / Scale2x) : contours lissés, mêmes couleurs."""
    w, h = im.size
    src = im.load()
    out = Image.new('RGBA', (w * 2, h * 2))
    dst = out.load()

    def P(x, y):
        return src[min(max(x, 0), w - 1), min(max(y, 0), h - 1)]
    for y in range(h):
        for x in range(w):
            E, B, D, F, H = P(x, y), P(x, y - 1), P(x - 1, y), P(x + 1, y), P(x, y + 1)
            if B != H and D != F:
                e0, e1 = (D if D == B else E), (F if B == F else E)
                e2, e3 = (D if D == H else E), (F if H == F else E)
            else:
                e0 = e1 = e2 = e3 = E
            dst[2 * x, 2 * y], dst[2 * x + 1, 2 * y] = e0, e1
            dst[2 * x, 2 * y + 1], dst[2 * x + 1, 2 * y + 1] = e2, e3
    return out


def classiques_hd():
    """Cœurs, nourriture et armure : les dessins d'origine du jeu, agrandis x4 et lissés (« classique HD »)."""
    base = VANILLA / 'sprites/hud'
    fichiers = sorted(base.glob('heart/*.png')) + sorted(base.glob('food_*.png')) + sorted(base.glob('armor_*.png'))
    for f in fichiers:
        im = scale2x(scale2x(Image.open(f).convert('RGBA')))
        p = SORTIE / 'sprites/hud' / f.relative_to(base)
        p.parent.mkdir(parents=True, exist_ok=True)
        im.save(p)


if __name__ == '__main__':
    hud()
    widgets()
    fonds()
    poubelle()
    onglets_creatif()
    symbole_fermer()
    if VANILLA:
        classiques_hd()  # remplace coeurs(), nourriture() et armure()
        livre_recettes()
        for c in CONTENEURS:
            if (VANILLA / c).exists():
                conteneur(c)
                print('conteneur', c)
    print('ok')
